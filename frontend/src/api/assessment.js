import request from './request'
import { toPage } from './helpers'

/**
 * 体测档案（对接后端 v1 + 待补的列表接口）。
 *
 * 后端已实现：
 *   POST /api/assessments              multipart: memberId, testDate, heartRate, file?
 *   GET  /api/assessments/{id}         详情（含附件元数据）
 *   GET  /api/assessments/{id}/history 同会员同体测日期的版本历史
 *   PUT  /api/assessments/{id}/heart-rate?heartRate=90
 *   GET  /api/assessments/{id}/attachment-url
 *
 * 列表接口 GET /api/assessments?memberId= 已发给 shxtts 补；补之前
 * 页面在真实后端下会提示“列表接口待补”，mock 下正常工作。
 */
export async function listAssessments(params) {
  const data = await request.get('/assessments', { params })
  return Array.isArray(data) ? toPage(data, params) : data
}

export function createAssessment({ memberId, testDate, heartRate, file }) {
  const form = new FormData()
  form.append('memberId', memberId)
  if (testDate) form.append('testDate', testDate)
  form.append('heartRate', heartRate)
  if (file) form.append('file', file)
  // 不手动设置 Content-Type，浏览器会自动带 multipart boundary
  return request.post('/assessments', form)
}

export function reviseAssessment(id, heartRate) {
  return request.put(`/assessments/${id}/heart-rate`, null, {
    params: { heartRate }
  })
}

export function getAssessmentDetail(id) {
  return request.get(`/assessments/${id}`)
}

export function getAssessmentHistory(id) {
  return request.get(`/assessments/${id}/history`)
}

export function getAttachmentUrl(id) {
  return request.get(`/assessments/${id}/attachment-url`)
}
