import request from './request'

/** 退卡/退费（新增功能）。 */
export function applyRefund(cardNo, reason) {
  return request.post('/card-refunds', { cardNo, reason })
}
export function listPendingRefunds() {
  return request.get('/card-refunds/pending')
}
export function approveRefund(id) {
  return request.post(`/card-refunds/${id}/approve`)
}
export function rejectRefund(id, reason) {
  return request.post(`/card-refunds/${id}/reject`, { reason })
}
export function listRefunds() {
  return request.get('/card-refunds')
}
