import request from './request'
import { toPage } from './helpers'

/**
 * 私教时段 / 预约 / 取消 / 课时（已对齐后端 v1）。
 *
 * 注意：
 * - 后端列表接口直接返回数组，这里统一包成 { items, total }；
 * - 会员/教练调用时可以不传 memberId/coachId，后端从登录态解析本人；
 * - 课时余额与流水分两个接口，这里合并成页面要的结构。
 */
export async function listSlots(params) {
  const list = await request.get('/slots', { params })
  return toPage(list, params)
}

export function createSlot(data) {
  return request.post('/slots', data)
}

export function deleteSlot(id) {
  return request.delete(`/slots/${id}`)
}

export async function listBookings(params) {
  const list = await request.get('/bookings', { params })
  return toPage(list, params)
}

export function book(slotId) {
  // 会员不传 memberId，后端从 token 取本人
  return request.post('/bookings', { slotId })
}

export function cancelBooking(id, note) {
  return request.post(`/bookings/${id}/cancel`, note ? { note } : {})
}

export function completeBooking(id) {
  return request.post(`/bookings/${id}/complete`)
}

/** 课时余额 + 流水合并；会员不传 memberId 时后端取本人 */
export async function listCredits(params) {
  const [balanceData, ledger] = await Promise.all([
    request.get('/credits', { params }),
    request.get('/credits/ledger', { params })
  ])
  return {
    balance: balanceData?.balance ?? 0,
    items: Array.isArray(ledger) ? ledger : []
  }
}
