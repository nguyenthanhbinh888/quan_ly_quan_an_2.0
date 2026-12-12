import { useEffect, useState } from 'react'
import { api } from '../services/apiClient'
import { PickupBoard } from './PickupBoard'

type Entry = { id:number; kind:'ORDER'|'BOOKING'|'EVENT'|'CONTACT'; customer_name:string; contact:string; details:string; created_at:string }
const kinds = {ORDER:'Đặt món',BOOKING:'Đặt bàn',EVENT:'Tiệc và sự kiện',CONTACT:'Liên hệ'}

export function GuestRequestsPage() {
  const [entries,setEntries] = useState<Entry[]>([])
  const [status,setStatus] = useState('Đang tải…')
  const [refresh,setRefresh] = useState(0)
  useEffect(() => {
    let active = true
    setStatus('Đang tải…')
    api.get<Entry[]>('/guest-requests').then(rows => {
      if(active){setEntries(rows);setStatus(rows.length ? '' : 'Chưa có yêu cầu.')}
    }).catch(() => {if(active)setStatus('Không tải được yêu cầu.')})
    return () => {active=false}
  },[refresh])
  return <section><h1 className="page-title">Yêu cầu của khách</h1>
    <PickupBoard />
    <div className="mv-tabs"><h2>Yêu cầu khác</h2><button onClick={() => setRefresh(v => v+1)}>Làm mới</button></div>
    <p role="status">{status}</p>{entries.map(row => <article key={row.id} style={{padding:'1rem',borderBottom:'1px solid #ccc'}}>
      <h3>{kinds[row.kind]} · {row.customer_name}</h3><p>{row.contact} · {new Date(row.created_at).toLocaleString('vi-VN')}</p>
      <p style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere'}}>{row.details}</p></article>)}</section>
}
