import { createContext, useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../services/apiClient'
import type { Pickup } from '../types/takeaway'

export function usePickupFeed() {
  const [rows, setRows] = useState<Pickup[]>([])
  const [status, setStatus] = useState('Đang tải đơn…')
  const openOrder = useRef<number>()
  const [notice, setNotice] = useState('')
  const last = useRef<number>()
  const sequence = useRef(0)
  const reload = useCallback(async () => {
    const request = ++sequence.current
    try {
      const data = await api.get<Pickup[]>('/takeaway')
      if (request !== sequence.current) return
      const latest = data[0]?.id ?? 0
      const fresh = data.filter(x=>x.stage==='PENDING' && x.id > (last.current ?? latest))
      if (fresh.length) setNotice(fresh.length+' đơn mới chờ xác nhận')
      last.current = latest
      setRows(data)
      setStatus('')
    } catch {
      if(request === sequence.current) setStatus('Không cập nhật được đơn. Vui lòng làm mới.')
    }
  }, [])
  useEffect(()=>{
    reload()
    const timer = window.setInterval(reload, 15000)
    return () => { clearInterval(timer); sequence.current++ }
  },[reload])
  useEffect(()=>{
    if(!notice) return
    const timer = window.setTimeout(()=>setNotice(''),8000)
    return ()=>clearTimeout(timer)
  },[notice])
  return { rows, status, notice, reload, openOrder, pending: rows.filter(x=>x.stage==='PENDING').length }
}

export const PickupFeed = createContext<ReturnType<typeof usePickupFeed> | null>(null)
