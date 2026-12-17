import request from './request'

/**
 * 教练请假（新增功能）。
 *   POST /api/coach-leaves?coachId=&startDate=&endDate=&reason=   提交申请
 *   GET  /api/coach-leaves/pending                                待审批（店长）
 *   POST /api/coach-leaves/{id}/approve                           批准（关时段+退课时+通知）
 *   POST /api/coach-leaves/{id}/reject                            驳回
 *   GET  /api/coach-leaves?coachId=                               本人/指定教练的记录
 */
export function applyLeave({ coachId, startDate, endDate, reason }) {
  return request.post('/coach-leaves', null, { params: { coachId, startDate, endDate, reason } })
}

export function listPendingLeaves() {
  return request.get('/coach-leaves/pending')
}

export function approveLeave(id) {
  return request.post(`/coach-leaves/${id}/approve`)
}

export function rejectLeave(id, reason) {
  return request.post(`/coach-leaves/${id}/reject`, { reason })
}

export function listLeaves(coachId) {
  return request.get('/coach-leaves', { params: { coachId } })
}

/** 店长查看全部请假记录（含已批准/已驳回） */
export function listLeaveHistory() {
  return request.get('/coach-leaves/history')
}
