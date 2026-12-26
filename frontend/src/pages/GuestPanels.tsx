import { useEffect, useRef, useState, type FormEvent } from 'react'
import { api, getImageUrl } from '../services/apiClient'
import type { Dish } from './GuestMenu'
import { stages } from '../types/takeaway'
import { translateIngredient, translateDish } from './guestCatalogue'

export type Panel = 'track' | 'nav' | 'detail' | 'order' | 'about' | 'booking' | 'event' | 'hours' | 'contact'
export type Theme = 'cream' | 'forest' | 'wine'
type Props = {
  panel: Panel; open: (panel: Panel | null) => void; en: boolean; language: (en: boolean) => void
  theme: Theme; setTheme: (theme: Theme) => void
  dish?: Dish
  cart: (Dish & {quantity:number})[]
  change: (item:Dish, quantity:number) => void
  clear: () => void
}

export function GuestPanels({ panel, open, en, language, theme, setTheme, dish, cart, change, clear }: Props) {
  const t = (vi: string, english: string) => en ? english : vi
  const titles = {
    nav: t('Khám phá Bếp Nhà','Explore Bếp Nhà'), detail: t('Chi tiết món','Dish details'),
    track: t('Tra cứu đơn mang về','Track takeaway'), order: t('Giỏ món','Your cart'), about: t('Về nhà hàng','Our story'),
    booking: t('Đặt bàn','Reserve a table'), event: t('Tiệc và sự kiện','Private events'),
    hours: t('Giờ mở cửa','Opening hours'), contact: t('Liên hệ','Contact us'),
  }
  const dialog = useRef<HTMLDialogElement>(null)
  const [pickup,setPickup] = useState(true)
  const [receipt,setReceipt] = useState<{code:string;id:number}>()
  const [stage,setStage] = useState<keyof typeof stages>()
  const [error,setError] = useState('')
  const total = cart.reduce((n,row)=>n+row.quantity*row.price,0)
  async function track(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const code = String(new FormData(e.currentTarget).get('code')).trim()
    setState('sending')
    setStage(undefined)
    try {
      const result = await api.get<{stage:keyof typeof stages}>('/public/takeaway?code='+encodeURIComponent(code),{anonymous:true})
      setStage(result.stage)
      setState('done')
    } catch { setState('error') }
  }
  const [state, setState] = useState<'idle'|'sending'|'done'|'error'>('idle')
  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    return () => element?.close()
  }, [])
  const money = (n: number) => n.toLocaleString(en ? 'en-US' : 'vi-VN', {style:'currency',currency:'VND'})
  const ingredients = dish?.ingredients ?? []
  const party = panel === 'booking' || panel === 'event'
  const field = (name: string, label: string, type = 'text') =>
    <label>{label}<input name={name} type={type} required maxLength={name === 'name' ? 100 : 160}
      {...(type === 'tel' && {
        pattern: '(?:0|\\+84)(?:[35789][0-9]{8}|2[0-9]{9})',
        placeholder: '0901234567',
        title: t('Số điện thoại Việt Nam bắt đầu bằng 0 hoặc +84, không có khoảng trắng','Vietnamese phone number starting with 0 or +84, without spaces'),
        autoComplete: 'tel',
      })} /></label>
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (state === 'sending') return
    const values = Object.fromEntries(new FormData(e.currentTarget))
    const kind = {order:'ORDER', booking:'BOOKING', event:'EVENT', contact:'CONTACT'}[panel as 'order'|'booking'|'event'|'contact']
    setState('sending')
    try {
      const result = await api.post<{code:string;id:number}>('/public/requests', {
        kind, name: values.name, contact: values.contact, note: values.note,
        ...(party && { arrival: values.arrival, guests: Number(values.guests) }),
        ...(panel === 'order' && { items:cart.map(({id,quantity,price})=>({dishId:id,quantity,price})), pickup: values.pickup, pickupAt: values.pickupAt || null }),
      }, {anonymous:true})
      if (panel === 'order') {
        if (result.code) {
          setReceipt(result)
          sessionStorage.setItem('pickup-code',result.code)
        }
        clear()
      }
      setState('done')
    } catch (err) { setError(err instanceof Error ? err.message : ''); setState('error') }
  }
  function scrollToMenu(id: string) {
    open(null)
    requestAnimationFrame(() => document.getElementById(id)?.scrollIntoView({block:'start'}))
  }
  return <dialog ref={dialog} className={'gm-dialog ' + (panel === 'nav' ? 'gm-drawer' : '')}
    aria-labelledby="gm-panel-title" onCancel={e => {e.preventDefault(); if(state !== 'sending') open(null)}}
    onClick={e => {if(e.target === e.currentTarget && state !== 'sending') {
      const rect = e.currentTarget.getBoundingClientRect()
      if(e.clientX < rect.left || e.clientX > rect.right || e.clientY < rect.top || e.clientY > rect.bottom) open(null)
    }}}>
    <button className="gm-dismiss" disabled={state === 'sending'} aria-label={t('Đóng','Close')} onClick={() => open(null)}>×</button>
    <h2 id="gm-panel-title">{panel === 'detail' && dish ? translateDish(dish.name,en) : titles[panel]}</h2>
    {panel === 'nav' && <>
      <div className="gm-switch">{(['cream','forest','wine'] as const).map((key,i) =>
        <button key={key} aria-pressed={theme === key} onClick={() => setTheme(key)}>{[t('Kem ấm','Cream'),t('Xanh đêm','Forest'),'Bordeaux'][i]}</button>)}</div>
      <nav>{(['home','menu','track','about','booking','event','hours','contact'] as const).map(key =>
        <button key={key} onClick={() => key === 'home' || key === 'menu' ? scrollToMenu(key === 'home' ? 'guest-top' : 'guest-list') : open(key)}>
          {key === 'home' ? t('Trang chủ','Home') : key === 'menu' ? t('Món ăn','Menu') : titles[key]} <span>›</span>
        </button>)}</nav>
      <div className="gm-switch"><button aria-pressed={!en} onClick={() => language(false)}>Tiếng Việt</button><button aria-pressed={en} onClick={() => language(true)}>English</button></div>
    </>}
    {panel === 'track' && <form onSubmit={track}>
      <label>{t('Mã tra cứu','Tracking code')}<input name="code" defaultValue={sessionStorage.getItem('pickup-code') ?? ''} required maxLength={30} placeholder="MV-…" onChange={()=>{setStage(undefined);setState('idle')}} disabled={state==='sending'}/></label>
      <button className="gm-action" disabled={state==='sending'}>{t('Kiểm tra trạng thái','Check status')}</button>
      {stage && <h3 role="status">{stages[stage][en?1:0]}</h3>}
      {state==='error' && <p role="alert">{t('Không tra cứu được. Kiểm tra mã và thử lại.','Check your code and try again.')}</p>}
    </form>}
    {panel === 'detail' && dish && <>
      {dish.description && <p>{translateDish(dish.description,en)}</p>}
      <h3>{t('Nguyên liệu nổi bật','Ingredient highlights')}</h3>
      {ingredients.length ? <ul className="gm-ingredients">{ingredients.map((name, index) =>
        <li key={index}>{translateIngredient(name, en)}</li>)}</ul> :
        <p>{t('Bếp chưa cập nhật nguyên liệu cho món này.','Ingredient details are not available yet.')}</p>}
      <div className="gm-total"><span>{t('Giá mỗi phần','Per serving')}</span><strong>{money(dish.price)}</strong></div>
      <button className="gm-action" onClick={() => {
        const quantity = cart.find(row=>row.id===dish.id)?.quantity ?? 0
        if (quantity < 99) change(dish,quantity+1)
        open('order')
      }}>{t('Thêm vào giỏ','Add to cart')}</button>
    </>}
    {panel === 'about' && <><h3>{t('Một bữa cơm ở Bếp Nhà','A meal at Bếp Nhà')}</h3>
      <p>{t('Từ món gỏi khai vị đến nồi lẩu dùng chung, thực đơn Bếp Nhà dành cho những bữa ăn quây quần. Bạn có thể chọn từng món để xem thành phần nổi bật và giá mỗi phần.',
        'From fresh salads to hot pots for sharing, our menu is made for gathering around the table. Explore each dish for its highlights and price.')}</p>
      <button className="gm-action" onClick={() => scrollToMenu('guest-list')}>{t('Khám phá món ăn','Explore the menu')}</button></>}
    {panel === 'hours' && <><dl className="gm-hours">
      <div><dt>{t('Thứ Hai – Chủ Nhật','Monday – Sunday')}</dt><dd>11:00 – 22:00</dd></div>
      <div><dt>{t('Bếp nhận món đến','Last kitchen order')}</dt><dd>21:30</dd></div></dl>
      <button className="gm-action" onClick={() => open('booking')}>{titles.booking}</button></>}
    {(party || panel === 'order' || panel === 'contact') && (state === 'done' ?
      <><p role="status">{t('Bếp Nhà đã nhận được yêu cầu của bạn.','Bếp Nhà has received your request.')}</p>
        {receipt && <><h3>{t('Đơn mang về','Takeaway')} MV-{receipt.id}</h3>
          <p>{t('Lưu mã để tra cứu trong mục Khám phá','Save this tracking code for the Explore menu')}</p><strong>{receipt.code}</strong>
          <button className="gm-action" onClick={()=>open('track')}>{titles.track}</button></>}</> :
      <form onSubmit={submit}><fieldset disabled={state==='sending'} style={{border:0,minWidth:0,padding:0}}>
        {panel === 'event' && <p>{t('Chia sẻ dịp tổ chức, số khách và mong muốn về thực đơn để bếp chuẩn bị tiệc.','Tell us the occasion, party size and menu preferences so we can plan your event.')}</p>}
        {panel === 'order' && <>
          {cart.map(row=><div key={row.id}>
            <div className="gm-order-dish">{row.imageUrl && <img src={getImageUrl(row.imageUrl)} alt="" />}<strong>{translateDish(row.name,en)}</strong><span>{money(row.price*row.quantity)}</span></div>
            <div className="gm-total"><button className="gm-open-nav" type="button" onClick={()=>cart.length===1 ? (clear(),open(null)) : change(row,0)}>{t('Xóa','Remove')}</button>
            <div className="gm-step"><button type="button" disabled={row.quantity<=1} onClick={()=>change(row,row.quantity-1)}>−</button><output>{row.quantity}</output><button type="button" disabled={row.quantity>=99} onClick={()=>change(row,row.quantity+1)}>+</button></div></div>
          </div>)}
          <button className="gm-open-nav" type="button" onClick={()=>scrollToMenu('guest-list')}>+ {t('Chọn thêm món','Add more dishes')}</button>
        </>}
        <div className="gm-form-grid">{field('name',t('Họ và tên','Full name'))}
          {field('contact',panel === 'contact' ? 'Email' : t('Điện thoại','Phone'),panel === 'contact' ? 'email' : 'tel')}
          {party && <>{field('arrival',t('Ngày và giờ đến','Arrival date and time'),'datetime-local')}
            <label>{t('Số khách','Guests')}<input name="guests" type="number" min="1" max="200" defaultValue="2" required /></label></>}
        </div>
        {panel === 'order' && <label>{t('Cách nhận món','Service')}<select name="pickup" onChange={e=>setPickup(e.target.value==='PICKUP')}><option value="PICKUP">{t('Mang về','Takeaway')}</option><option value="DINE_IN">{t('Dùng tại quán','Dine in')}</option></select></label>}
        {panel==='order' && pickup && <label>{t('Giờ nhận tại quán (11:00 – 21:30, giờ Việt Nam)','Pickup time (11:00 – 21:30, Vietnam time)')}
          <input type="datetime-local" name="pickupAt" />{t('Để trống nếu muốn nhận sớm nhất có thể.','Leave blank for the earliest pickup.')}</label>}
        <label>{t('Lời nhắn','Message')}<textarea name="note" rows={3} maxLength={1000} required={panel === 'contact'}/></label>
        {panel === 'order' && dish && <div className="gm-total">{t('Tạm tính','Subtotal')}<strong>{money(total)}</strong></div>}
        {state === 'error' && <p role="alert">{!en && error ? error : t('Chưa gửi được. Kiểm tra thông tin và thử lại.','Unable to send. Check the details and try again.')}</p>}
        <button className="gm-action" disabled={state === 'sending'}>{state === 'sending' ? t('Đang gửi…','Sending…') : t('Gửi yêu cầu','Send request')}</button>
      </fieldset></form>)}
  </dialog>
}
