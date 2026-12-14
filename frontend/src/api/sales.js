import request from './request'

/**
 * 营业记录与前台售课（扩展功能）。
 *
 *   GET  /api/sales/records?from=&to=   前台/店长，按天范围
 *   POST /api/sales/course-purchases    仅前台
 */
export function getSalesRecords(params = {}) {
  return request.get('/sales/records', { params })
}

export function purchaseCourse(data) {
  // 每次提交生成新的幂等键；按钮 loading 期间不能重复点击
  const key = (window.crypto && window.crypto.randomUUID)
    ? window.crypto.randomUUID()
    : `course-${Date.now()}-${Math.random().toString(16).slice(2)}`
  return request.post('/sales/course-purchases', data, {
    headers: { 'Idempotency-Key': key }
  })
}
