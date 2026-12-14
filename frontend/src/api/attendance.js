import request from './request'

/**
 * 上课确认与到课记录（扩展）。
 *
 *   GET  /api/attendance/records          前台/店长/教练/会员
 *   GET  /api/attendance/pending          前台/店长
 *   GET  /api/attendance/slots/{slotId}   班次名单（教练/前台/店长）
 *   POST /api/attendance/slots/{slotId}/settle  整班结算
 */
export function listAttendanceRecords(params = {}) {
  return request.get('/attendance/records', { params })
}

export function listPendingAttendance() {
  return request.get('/attendance/pending')
}

export function getSlotAttendance(slotId) {
  return request.get(`/attendance/slots/${slotId}`)
}

export function settleSlotAttendance(slotId, data) {
  return request.post(`/attendance/slots/${slotId}/settle`, data)
}

/** 前台筛选上课记录用的教练下拉 */
export function listCoachOptions() {
  return request.get('/coaches/options')
}
