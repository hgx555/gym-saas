import request from './request'

/** 月度工资结算单（新增功能）。 */
export function generateSalary(period) {
  return request.post('/salary-slips/generate', null, { params: { period } })
}
export function listSalary(period) {
  return request.get('/salary-slips', { params: { period } })
}
export function mySalary(period) {
  return request.get('/salary-slips/mine', { params: { period } })
}
export function lockSalary(id) {
  return request.post(`/salary-slips/${id}/lock`)
}

/** 店长调整扣款（仅草稿工资单） */
export function adjustDeduction(id, amount, reason) {
  return request.post(`/salary-slips/${id}/deduction`, { amount, reason })
}
export function salaryBlob(period) {
  return request.get('/salary-slips/export', { params: { period }, responseType: 'blob' })
}
