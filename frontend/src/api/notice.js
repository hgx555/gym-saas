import request from './request'

/** 会员站内通知（新增功能）。 */
export function listNotices() {
  return request.get('/notices')
}

export function unreadCount() {
  return request.get('/notices/unread-count')
}

export function markNoticeRead(id) {
  return request.put(`/notices/${id}/read`)
}

/** 教练站内通知（门店停业等）。 */
export function listCoachNotices() {
  return request.get('/coach-notices')
}

export function coachUnreadCount() {
  return request.get('/coach-notices/unread-count')
}

export function markCoachNoticeRead(id) {
  return request.put(`/coach-notices/${id}/read`)
}
