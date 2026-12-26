import { useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { PickupFeed } from '../context/Takeaway'
import { useRouter } from '../context/RouterContext'
import { tableService } from '../services/tableService'
import type { DiningTable } from '../types/table'
import { api } from '../services/apiClient'
import { paymentService } from '../services/paymentService'
import { stages, type Pickup } from '../types/takeaway'
import type { Payment, PaymentMethod } from '../types/payment'
import './pickup.css'

const money = (value:number) => value.toLocaleString('vi-VN')+' ₫'
const date = (value:string) => new Date(value).toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'})
const pickupTime = (row:Pickup) => row.pickup_at ? date(row.pickup_at) : 'Sớm nhất có thể'
const filters = {
  table: 'Sơ đồ bàn', pending:'Chờ xác nhận', seated:'Đang phục vụ', active:'Mang về', paid:'Đã hoàn thành', closed:'Hủy / Từ chối',
}
type Tab = keyof typeof filters
type Action = 'ACCEPT'|'REJECT'|'READY'|'CANCEL'|'PAY'|'PRINT'|'BILL'
const actions:Record<Action,string> = {
  ACCEPT:'Xác nhận & chuyển bếp', REJECT:'Từ chối', READY:'Đã chuẩn bị xong', CANCEL:'Hủy đơn',
  PAY:'Thu tiền & giao món', PRINT:'In phiếu bếp', BILL:'In hóa đơn',
}
const buttons:Record<Pickup['stage'],Action[]> = {
  SEATED:[],
  PENDING:['ACCEPT','REJECT'], PREPARING:['READY','PRINT','CANCEL'], READY:['PAY','PRINT','CANCEL'],
  PAID:['BILL'], CANCELLED:[], REJECTED:[],
}
const dine = (row:Pickup) => row.service==='DINE_IN'
const code = (row:Pickup) => (dine(row)?'TB-':'MV-')+row.id
const label = (row:Pickup, action:Action) => dine(row) && action==='ACCEPT' ? 'Xác nhận & chọn bàn' : actions[action]
const totalLabel = (row:Pickup) => row.total == null ? 'Đơn cũ · kiểm tra giá từng món' : money(row.total)
const group = (row:Pickup):Tab => {
  switch (row.stage) {
    case 'SEATED': return 'seated'
    case 'PENDING': return 'pending'
    case 'PREPARING': case 'READY': return 'active'
    case 'PAID': return 'paid'
    default: return 'closed'
  }
}

export function PickupBoard({tables}:{tables?:ReactNode}) {
  const {rows,status,reload,openOrder} = useContext(PickupFeed)!
  const {navigate} = useRouter()
  const [tab,setTab] = useState<Tab>(tables?'table':'pending')
  const [selection,setSelection] = useState<{row:Pickup;action:Action}>()
  const [message,setMessage] = useState('')
  const visible = rows.filter(x=>group(x)===tab)
  return <>
    <div className="mv-tabs">
      {(Object.keys(filters) as Tab[]).filter(key=>key!=='table'||tables).map(key=>
        <button key={key} aria-pressed={tab===key} onClick={()=>{setTab(key);setMessage('')}}>
          {filters[key]} {key!=='table' && <b>{rows.filter(x=>group(x)===key).length}</b>}
        </button>)}
      {tab!=='table' && <button onClick={reload}>↻ Làm mới</button>}
    </div>
    {tab==='table' ? tables : <section className="mv-board">
      <p role="status">{status || message || (visible.length ? 'Tự cập nhật sau mỗi 15 giây' : 'Chưa có đơn trong mục này.')}</p>
      {visible.map(row=><article key={row.id}>
        <header><strong>{code(row)} · {row.customer_name}</strong><span>{stages[row.stage][0]}</span></header>
        <p>{row.contact} · Đặt lúc {date(row.created_at)}</p>
        <b>{dine(row) ? 'Tại bàn' + (row.table_name?' · '+row.table_name:'') : 'Mang về · '+pickupTime(row)}</b>
        <div className="mv-lines">{dine(row) ? row.details.replace(/\nTại bàn(?=\n|$)/,'') : row.details}</div>
        {row.reason && <p>Lý do: {row.reason}</p>}
        <footer><strong>{dine(row) && row.order_id ? 'Tổng POS · ' : ''}{totalLabel(row)}</strong>
          {row.stage==='SEATED' && <button onClick={()=>{
            openOrder.current=row.order_id
            if(tables) setTab('table')
            else navigate('/pos')
          }}>Mở POS</button>}
          {buttons[row.stage].filter(action=>!dine(row)||action!=='BILL').map(action=><button key={action} disabled={!!status} onClick={()=>setSelection({row,action})}>{label(row,action)}</button>)}
        </footer>
      </article>)}
    </section>}
    {selection && <PickupDialog {...selection} close={()=>setSelection(undefined)} done={(next,info)=>{
      setMessage(info)
      setTab(next)
      reload()
      setSelection(undefined)
    }}/>}
  </>
}

function PickupDialog({row,action,close,done}:{
  row:Pickup; action:Action; close:()=>void; done:(next:Tab,message:string)=>void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const [method,setMethod] = useState<PaymentMethod>('CASH')
  const [amount,setAmount] = useState(String(row.total))
  const [verified,setVerified] = useState(false)
  const [reason,setReason] = useState('')
  const choosing = dine(row) && action==='ACCEPT'
  const [tables,setTables] = useState<DiningTable[]>()
  const [tableId,setTableId] = useState('')
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const [bill,setBill] = useState<Payment>()
  const rejecting = action==='REJECT'||action==='CANCEL'
  const printing = action==='PRINT'||action==='BILL'
  const bank = import.meta.env.VITE_VIETQR_BANK
  const account = import.meta.env.VITE_VIETQR_ACCOUNT
  const cash = method==='CASH'
  useEffect(()=>{
    const dialog = ref.current
    dialog?.showModal()
    let active = true
    if(choosing) tableService.getAllTables().then(data=>{
      if(active) setTables(data.filter(t=>t.status==='EMPTY' && !t.currentOrderId))
    }).catch(()=>{if(active)setError('Không tải được danh sách bàn. Hãy đóng và mở lại.')})
    if(action==='BILL') paymentService.getPaymentByOrderId(row.order_id!).then(data=>{
      if(active) setBill(data)
    }).catch(()=>{if(active)setError('Không tải được hóa đơn.')})
    return ()=>{active=false;dialog?.close()}
  },[action,row.order_id,choosing])
  async function submit() {
    if (busy) return
    if (printing) { window.print(); return }
    setBusy(true)
    setError('')
    try {
      if(action==='PAY') {
        const receipt = await paymentService.processPayment({orderId:row.order_id!,paymentMethod:method,amountPaid:cash?Number(amount):row.total})
        done('paid','Đã thanh toán · '+receipt.invoiceCode+' · Trả lại '+money(receipt.changeAmount))
      } else {
        await api.post('/takeaway/'+row.id,{action,reason:reason.trim(),tableId:choosing?Number(tableId):undefined})
        done(rejecting?'closed':choosing?'seated':'active',code(row)+' · '+(choosing?'Đã chuyển sang POS':actions[action]))
      }
    } catch(err) {
      setError(err instanceof Error ? err.message : 'Không xử lý được. Vui lòng làm mới.')
      setBusy(false)
    }
  }
  return createPortal(<dialog className={'mv-dialog'+(printing?' mv-print':'')} ref={ref} aria-labelledby="mv-title"
    onCancel={e=>{e.preventDefault();if(!busy)close()}}>
    <form onSubmit={e=>{e.preventDefault();submit()}}>
      <h2 id="mv-title">{printing ? (bill?'Hóa đơn '+bill.invoiceCode:action==='PRINT'?'Phiếu bếp':'Hóa đơn') : label(row,action)}</h2>
      <b>{dine(row)?'Tại bàn':'Mang về'} · {code(row)} · {row.customer_name}</b>
      {!dine(row) && <p>Giờ nhận · {pickupTime(row)}</p>}
      <div className="mv-lines">{row.details}</div>
      {action!=='PRINT' && <strong>{totalLabel(row)}</strong>}
      {choosing && <label>Bàn trống<select required value={tableId} onChange={e=>setTableId(e.target.value)}>
        <option value="">{!tables?'Đang tải…':tables.length?'Chọn bàn':'Chưa có bàn trống'}</option>
        {tables?.map(t=><option value={t.id} key={t.id}>{t.name} · {t.capacity} chỗ</option>)}
      </select></label>}
      {bill && <p>{date(bill.paidAt)} · {bill.paymentMethod==='CASH'?'Tiền mặt':'Chuyển khoản'}<br/>
        Đã nhận {money(bill.amountPaid)} · Trả lại {money(bill.changeAmount)}<br/>Thu ngân · {bill.processedByName}</p>}
      {rejecting && <label>Lý do<textarea value={reason} onChange={e=>setReason(e.target.value)} required maxLength={255}/></label>}
      {action==='PAY' && <>
        <label>Phương thức thanh toán<select value={method} onChange={e=>setMethod(e.target.value as PaymentMethod)}>
          <option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">Chuyển khoản QR</option>
        </select></label>
        {cash ? <><label>Tiền khách đưa<input required type="number" min={row.total} max={9999999999} value={amount} onChange={e=>setAmount(e.target.value)}/></label>
          <p>Trả lại · {money(Math.max(0,Number(amount)-row.total))}</p></> :
          <>{bank && account ? <img alt="VietQR" width="210" src={'https://img.vietqr.io/image/'+encodeURIComponent(bank)+'-'+encodeURIComponent(account)+'-compact2.png?amount='+row.total+'&addInfo=MV'+row.id}/> :
            <p>Chưa cấu hình VietQR. Dùng mã QR tại quầy, nội dung MV{row.id}.</p>}
          <label><input type="checkbox" required checked={verified} onChange={e=>setVerified(e.target.checked)}/> Đã kiểm tra tài khoản nhận đủ tiền</label></>}
      </>}
      {error && <p role="alert">{error}</p>}
      <footer><button disabled={busy || (choosing&&!tableId) || (rejecting&&!reason.trim()) || (action==='BILL'&&!bill)}>{busy?'Đang xử lý…':choosing?'Chuyển sang POS':actions[action]}</button>
        <button type="button" disabled={busy} onClick={close}>Đóng</button></footer>
    </form>
  </dialog>, document.body)
}
