import request from './request'

/**
 * 店长教练管理（新增账号）。
 * 教练账号由店长创建，公开注册只允许会员。
 */
export function listCoaches() {
  return request.get('/admin/coaches')
}

export function createCoach(data) {
  return request.post('/admin/coaches', data)
}
