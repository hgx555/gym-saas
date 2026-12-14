import request from './request'
import { toPage } from './helpers'

/**
 * 会籍冻结（v2：申请 → 审批 → 提前解冻）。
 *
 * 后端：
 *   POST /api/freezes                提交申请（PENDING，不动到期日）
 *   GET  /api/freezes/pending        待审批（店长）
 *   POST /api/freezes/{id}/approve   批准（顺延到期日）
 *   POST /api/freezes/{id}/reject    驳回
 *   POST /api/freezes/{id}/unfreeze  提前解冻（只算实际天数）
 *   GET  /api/freezes?memberCardId=  某卡冻结记录
 */
export async function listFreezes(params) {
  const list = await request.get('/freezes', { params })
  return toPage(list, params)
}

/** 会员本人的会籍冻结记录（会员级，不分卡） */
export function listMyFreezes() {
  return request.get('/freezes/mine')
}

export function createFreeze(data) {
  return request.post('/freezes', data)
}

export function listPendingFreezes() {
  return request.get('/freezes/pending')
}

/** 已批准且未结束的冻结（店长提前解冻用） */
export function listActiveFreezes() {
  return request.get('/freezes/active')
}

export function approveFreeze(id) {
  return request.post(`/freezes/${id}/approve`)
}

export function rejectFreeze(id, reason) {
  return request.post(`/freezes/${id}/reject`, { reason })
}

export function unfreeze(id) {
  return request.post(`/freezes/${id}/unfreeze`)
}
