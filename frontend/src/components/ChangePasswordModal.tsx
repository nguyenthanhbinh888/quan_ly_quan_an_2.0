import React, { useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { authService } from '../services/authService'
import { Button } from './common/Button'
import { Modal } from './common/Modal'

export function ChangePasswordModal({ onClose }: { onClose: () => void }) {
  const { user, logout } = useAuth()
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const data = new FormData(event.currentTarget)
    const current = String(data.get('current'))
    const next = String(data.get('next'))
    if (next.trim().length < 12) return setError('Mật khẩu mới cần ít nhất 12 ký tự.')
    if (new TextEncoder().encode(next).length > 72) return setError('Mật khẩu vượt quá 72 byte UTF-8. Hãy nhập mật khẩu ngắn hơn.')
    if (current === next) return setError('Mật khẩu mới phải khác mật khẩu hiện tại.')
    if (next !== data.get('confirm')) return setError('Mật khẩu xác nhận chưa khớp.')
    setBusy(true)
    setError('')
    try {
      await authService.changePassword(current, next)
      sessionStorage.setItem('passwordChanged', 'true')
      logout()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Không thể đổi mật khẩu. Vui lòng thử lại.')
      setBusy(false)
    }
  }

  return (
    <Modal isOpen title="Đổi mật khẩu" maxWidth="440px" onClose={() => !busy && onClose()}>
      <form className="modal-form" onSubmit={submit}>
        <input type="hidden" name="username" autoComplete="username" value={user?.username} />
        <p>Tài khoản <strong>{user?.username}</strong> sẽ đăng xuất trên tất cả thiết bị sau khi đổi mật khẩu.</p>
        {[
          ['current', 'Mật khẩu hiện tại'],
          ['next', 'Mật khẩu mới (ít nhất 12 ký tự)'],
          ['confirm', 'Nhập lại mật khẩu mới'],
        ].map(([name, label]) => (
          <div className="form-group" key={name}>
            <label htmlFor={'password-' + name}>{label}</label>
            <input className="form-control" type={visible ? 'text' : 'password'}
              name={name} id={'password-' + name} required disabled={busy}
              autoFocus={name === 'current'}
              autoComplete={name === 'current' ? 'current-password' : 'new-password'} />
          </div>
        ))}
        <label><input type="checkbox" checked={visible} onChange={e => setVisible(e.target.checked)} /> Hiện mật khẩu</label>
        {error && <div role="alert" className="alert alert-danger">{error}</div>}
        <div className="modal-actions">
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>Hủy</Button>
          <Button type="submit" isLoading={busy}>Đổi mật khẩu</Button>
        </div>
      </form>
    </Modal>
  )
}
