import request from './request'

/** 经营看板（新增模块）：GET /api/admin/dashboard?date=yyyy-MM-dd */
export function getDashboard(date) {
  return request.get('/admin/dashboard', { params: date ? { date } : {} })
}
