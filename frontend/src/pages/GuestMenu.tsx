import { useEffect, useRef, useState } from 'react'
import { api, getImageUrl } from '../services/apiClient'
import type { MenuItem } from '../types/menu'
import './guest-menu.css'
import { GuestPanels, type Panel, type Theme } from './GuestPanels'
import { translateDish } from './guestCatalogue'

export type Dish = Pick<MenuItem, 'id' | 'name' | 'categoryName' | 'description' | 'price' | 'imageUrl' | 'ingredients'>

function DishPhoto({ dish }: { dish: Dish }) {
  const url = getImageUrl(dish.imageUrl)
  const [failedUrl, setFailedUrl] = useState('')
  return url && url !== failedUrl
    ? <img src={url} alt={dish.name} onError={() => setFailedUrl(url)} />
    : <span className="gm-monogram" aria-label={dish.name}>{dish.name.trim().charAt(0)}</span>
}

export function GuestMenu() {
  const [cart, setCart] = useState<(Dish & {quantity:number})[]>([])
  function change(item: Dish, quantity: number) {
    setCart(rows => quantity <= 0 ? rows.filter(row => row.id !== item.id) :
      rows.some(row => row.id === item.id) ? rows.map(row => row.id === item.id ? {...row, quantity} : row) :
      [...rows, {...item, quantity}])
  }
  const [panel, open] = useState<Panel | null>(null)
  const [en, language] = useState(() => localStorage.getItem('guest-language') === 'en')
  const [theme, setTheme] = useState<Theme>(() => {
    const saved = localStorage.getItem('guest-theme')
    return saved === 'forest' || saved === 'wine' ? saved : 'cream'
  })
  useEffect(() => {
    localStorage.setItem('guest-language', en ? 'en' : 'vi')
    localStorage.setItem('guest-theme', theme)
  }, [en, theme])
  const currency = new Intl.NumberFormat(en ? 'en-US' : 'vi-VN', { style: 'currency', currency: 'VND' })
  const [items, setItems] = useState<Dish[]>([])
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [index, setIndex] = useState(0)
  const [rotation, setRotation] = useState(0)
  const activeCard = useRef<HTMLButtonElement>(null)
  const strip = useRef<HTMLDivElement>(null)

  useEffect(() => {
    let current = true
    setStatus('loading')
    api.get<Dish[]>('/public/menu', { anonymous: true }).then(data => {
      if (current) {
        setItems(data)
        setIndex(0)
        setStatus('ready')
      }
    }).catch(() => { if (current) setStatus('error') })
    return () => { current = false }
  }, [attempt])

  useEffect(() => {
    const card = activeCard.current
    const list = strip.current
    if (card && list) list.scrollLeft = card.offsetLeft - (list.clientWidth - card.offsetWidth) / 2
  }, [index, items])

  function select(next: number, direction: number) {
    if (next === index) return
    setIndex(next)
    setRotation(angle => angle + direction * 80)
  }

  const dish = items[index]
  return <main id="guest-top" className="guest-menu" data-theme={theme} lang={en ? 'en' : 'vi'}>
    <header className="gm-header">
      <span className="gm-wordmark">Bếp Nhà</span>
      {!!cart.length && <button className="gm-open-nav" onClick={() => open('order')}>{en ? 'Cart' : 'Giỏ'} ({cart.reduce((n,x)=>n+x.quantity,0)})</button>}
      <button className="gm-open-nav" aria-haspopup="dialog" onClick={() => open('nav')}>{en ? 'Explore' : 'Khám phá'} ☰</button>
    </header>
    {status !== 'ready' || !dish ? <section className="gm-message" aria-live="polite">
      <h1>{en ? 'Bếp Nhà menu' : 'Thực đơn Bếp Nhà'}</h1>
      <p>{en ? (status === 'loading' ? 'Loading menu…' : status === 'error' ? 'Unable to load the menu.' : 'No dishes are available.') : status === 'loading' ? 'Đang tải thực đơn…' : status === 'error'
        ? 'Chưa thể tải thực đơn. Bạn vui lòng thử lại.' : 'Hiện chưa có món đang phục vụ.'}</p>
      {status === 'error' && <button onClick={() => setAttempt(a => a + 1)}>{en ? 'Retry' : 'Thử lại'}</button>}
    </section> : <>
      <div className="gm-stage">
        <div className="gm-table" aria-hidden="true">
          <div className="gm-wood" style={{ transform: 'rotate(' + rotation + 'deg)' }} />
        </div>
        <button className="gm-plate" aria-label={en ? 'View dish details' : 'Xem chi tiết món'} onClick={() => open('detail')}><span key={dish.id} className="gm-food"><DishPhoto dish={dish} /></span></button>
      </div>
      <section className="gm-dish" aria-live="polite" aria-atomic="true">
        <span className="gm-category">{translateDish(dish.categoryName,en)}</span>
        <h1>{translateDish(dish.name,en)}</h1>
        {dish.description && <p>{translateDish(dish.description,en)}</p>}
        <strong>{currency.format(dish.price)}</strong>
        <button className="gm-open-nav" onClick={() => open('detail')}>{en ? 'Ingredients & ordering' : 'Xem nguyên liệu và đặt món'} →</button>
      </section>
      <section id="guest-list" className="gm-selector" aria-label={en ? 'Select a dish' : 'Chọn món'}>
        <div className="gm-controls"><h2>{en ? 'Select a dish' : 'Chọn món'}</h2><div>
          <button disabled={items.length < 2} aria-label="Món trước" onClick={() => select((index + items.length - 1) % items.length, -1)}>←</button>
          <button disabled={items.length < 2} aria-label="Món kế tiếp" onClick={() => select((index + 1) % items.length, 1)}>→</button>
        </div></div>
        <div className="gm-strip" ref={strip}>{items.map((item, i) =>
          <button key={item.id} ref={i === index ? activeCard : undefined} aria-pressed={i === index}
            className="gm-card" onClick={() => select(i, Math.sign(i - index))}>
            <span className="gm-thumb"><DishPhoto dish={item} /></span>
            <span>{translateDish(item.name,en)}<small>{currency.format(item.price)}</small></span>
          </button>)}</div>
      </section>
    </>}
    {panel && <GuestPanels key={panel} panel={panel} cart={cart} change={change} clear={() => setCart([])} open={open} dish={dish}
      en={en} language={language} theme={theme} setTheme={setTheme}/>}
  </main>
}
