#!/bin/sh
set -eu

if [ "${SPRING_PROFILES_ACTIVE:-}" = "render" ]; then
    # Only the public Aiven CA goes in this temporary JDBC trust store.
    store="$(mktemp -d)/aiven.p12"
    printf '%s\n' "${AIVEN_CA_CERT:?Set AIVEN_CA_CERT to the contents of ca.pem}" |
        keytool -importcert -noprompt -alias aiven -storetype PKCS12 \
            -keystore "$store" -storepass changeit
    export AIVEN_TRUSTSTORE_URL="file:$store"
    unset AIVEN_CA_CERT
fi

exec java -jar /app/app.jar "$@"
