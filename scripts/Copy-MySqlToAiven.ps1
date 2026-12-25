#requires -Version 7.0
<#
Copy the local restaurant schema to an existing, empty Aiven MySQL database.
Pause writes on the source and do this before starting the Render service.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$DbHost,
    [Parameter(Mandatory)][ValidateRange(1,65535)][int]$DbPort,
    [Parameter(Mandatory)][ValidatePattern('^[a-zA-Z0-9_]+$')][string]$Database,
    [Parameter(Mandatory)][string]$CaFile,
    [string]$Username = 'avnadmin',
    [SecureString]$Password
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$ca = (Resolve-Path -LiteralPath $CaFile).Path
$local = @{}
foreach ($line in Get-Content -LiteralPath (Join-Path $root '.env')) {
    if ($line -match '^(DB_[A-Z_]+)=(.*)$') { $local[$Matches[1]] = $Matches[2] }
}
if (!$local.DB_PASSWORD) { throw 'Missing DB_PASSWORD in the local .env' }
if (!$Password) { $Password = Read-Host 'Aiven MySQL password' -AsSecureString }
$sourceName = $local.DB_NAME ?? 'restaurant_management'
$source = @("--host=$($local.DB_HOST ?? '127.0.0.1')", "--port=$($local.DB_PORT ?? '3306')", "--user=$($local.DB_USERNAME ?? 'root')")
$target = @("--host=$DbHost", "--port=$DbPort", "--user=$Username", '--ssl-mode=VERIFY_IDENTITY', "--ssl-ca=$ca")
$dump = Join-Path ([IO.Path]::GetTempPath()) ("restaurant-" + [guid]::NewGuid().ToString('N') + '.sql')

function Invoke-DatabaseClient {
    param([string]$Query, [switch]$Remote, [switch]$Export, [switch]$ImportDump)
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = if ($Export) { 'mysqldump.exe' } else { 'mysql.exe' }
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $start.StandardOutputEncoding = [Text.Encoding]::UTF8
    $start.Environment['MYSQL_PWD'] = if ($Remote) {
        [Net.NetworkCredential]::new('', $Password).Password
    } else { $local.DB_PASSWORD }
    $options = @('--no-defaults','--default-character-set=utf8mb4','--protocol=TCP')
    if ($Remote) { $options += $target } else { $options += $source }
    if ($Export) {
        $options += @('--single-transaction','--no-tablespaces','--set-gtid-purged=OFF','--hex-blob',
            '--skip-add-drop-table','--skip-add-locks','--skip-disable-keys','--skip-triggers',
            "--result-file=$dump", $sourceName)
    } else {
        $options += @('--batch','--skip-column-names','--raw','--binary-mode','--connect-timeout=15')
        if ($Query) { $options += "--execute=$Query" }
        $options += if ($Remote) { $Database } else { $sourceName }
    }
    foreach ($option in $options) { $start.ArgumentList.Add($option) }
    $process = [Diagnostics.Process]::Start($start)
    try {
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        if ($ImportDump) {
            $stream = [IO.File]::OpenRead($dump)
            try { $stream.CopyTo($process.StandardInput.BaseStream) } finally { $stream.Dispose() }
        }
        $process.StandardInput.Close()
        $process.WaitForExit()
        if ($process.ExitCode) {
            # Avoid emitting SQL data from a failed import.
            $errorCode = [regex]::Match($stderr.Result, 'ERROR \d+(?: \(\w+\))?(?: at line \d+)?').Value
            throw "$($start.FileName) $errorCode failed (target=$Remote, export=$Export, import=$ImportDump). Check database name, TLS, permissions and connectivity."
        }
        $stdout.Result.TrimEnd()
    } finally { $process.Dispose() }
}

$tablesQuery = 'SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY table_name'
if (Invoke-DatabaseClient -Remote -Query $tablesQuery) {
    throw 'Target already contains tables. Use a new, empty database. Nothing copied.'
}
$tables = (Invoke-DatabaseClient -Query $tablesQuery) -split '\r?\n'
if ('flyway_schema_history' -notin $tables -or 'menu_items' -notin $tables -or ($tables -notmatch '^\w+$')) {
    throw 'Unexpected local schema.'
}
if ((Invoke-DatabaseClient -Query "SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema=DATABASE()") -ne '0') {
    throw 'Unexpected triggers in the local schema. Review them before copying.'
}
$counts = ($tables | ForEach-Object { "SELECT '$_', COUNT(*) FROM $_" }) -join ' UNION ALL '
$before = Invoke-DatabaseClient -Query $counts
$files = Invoke-DatabaseClient -Query "SELECT DISTINCT SUBSTRING(image_url,14) FROM menu_items WHERE image_url LIKE '/api/uploads/%'"
$images = @{}
if ($files) {
    foreach ($name in ($files -split '\r?\n')) {
        if ($name -cnotmatch '^[a-f0-9-]{36}\.(png|jpg|jpeg|gif|webp)$') { throw 'Unexpected image filename' }
        $file = Join-Path $root "backend/uploads/$name"
        if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing local image $name" }
        $images[$name] = (Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash
    }
}
try {
    Invoke-DatabaseClient -Export | Out-Null
    if ($before -ne (Invoke-DatabaseClient -Query $counts)) { throw 'Source changed. Pause writes and retry.' }
    if (Invoke-DatabaseClient -Remote -Query $tablesQuery) { throw 'Target is no longer empty.' }
    Invoke-DatabaseClient -Remote -ImportDump | Out-Null
    if ($before -ne (Invoke-DatabaseClient -Remote -Query $counts)) { throw 'Row counts differ. Do not start Render.' }
    Write-Output "Verified row counts for $($tables.Count) tables."
    # V11 is idempotent. Flyway records it on the first application startup.
    $schema = Get-Content -Raw -LiteralPath (Join-Path $root 'backend/src/main/resources/db/migration/V11__uploaded_images.sql')
    Invoke-DatabaseClient -Remote -Query $schema | Out-Null
    $writer = [IO.StreamWriter]::new($dump, $false, [Text.UTF8Encoding]::new($false))
    try {
        foreach ($name in $images.Keys) {
            $bytes = [IO.File]::ReadAllBytes((Join-Path $root "backend/uploads/$name"))
            $hex = [BitConverter]::ToString($bytes).Replace('-', '')
            $writer.WriteLine("INSERT INTO uploaded_images(filename,content) SELECT '$name',0x$hex WHERE NOT EXISTS (SELECT 1 FROM uploaded_images WHERE filename='$name');")
        }
    } finally { $writer.Dispose() }
    if ($images.Count) { Invoke-DatabaseClient -Remote -ImportDump | Out-Null }
    foreach ($name in $images.Keys) {
        $digest = Invoke-DatabaseClient -Remote -Query "SELECT SHA2(content,256) FROM uploaded_images WHERE filename='$name'"
        if ($images[$name] -ne $digest) { throw "Image verification failed for $name" }
    }
    Write-Output "Verified $($images.Count) referenced images. Copy complete."
} finally {
    if (Test-Path -LiteralPath $dump) { Remove-Item -LiteralPath $dump -Force }
}
