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

/** 教练下拉选项（会员/前台/店长/教练可用；只返回未注销教练） */
export function listCoachOptions() {
  return request.get('/coaches/options')
}

/** 店长调整教练等级（JUNIOR / SENIOR） */
export function updateCoachLevel(id, level) {
  return request.put(`/admin/coaches/${id}/level`, { level })
}
