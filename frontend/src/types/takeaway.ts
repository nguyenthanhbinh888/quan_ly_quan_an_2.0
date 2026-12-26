export const stages = {
  SEATED: ['Đang phục vụ','At table'],
  PENDING: ['Chờ xác nhận','Awaiting confirmation'],
  PREPARING: ['Đang chuẩn bị','Preparing'],
  READY: ['Sẵn sàng nhận món','Ready for pickup'],
  PAID: ['Đã hoàn thành','Completed'],
  CANCELLED: ['Đã hủy','Cancelled'],
  REJECTED: ['Đã từ chối','Declined'],
} as const

export type Pickup = {
  service:'DINE_IN'|'PICKUP'
  table_name?:string
  id:number
  stage:keyof typeof stages
  customer_name:string
  contact:string
  created_at:string
  pickup_at?:string
  order_id?:number
  details:string
  total:number
  reason?:string
}
