import request from './request'
import { toPage } from './helpers'

/**
 * 会籍冻结（已对齐后端 v1）。
 *
 * 后端 GET /api/freezes 必须传 memberCardId；页面先查会员卡，再逐卡查冻结记录。
 * 提交即生效（APPROVED），返回 FreezeResult：
 *   { freezeId, days, oldExpireDate, newExpireDate, usedThisYear, maxTimesPerYear }
 */
export async function listFreezes(params) {
  const list = await request.get('/freezes', { params })
  return toPage(list, params)
}

export function createFreeze(data) {
  return request.post('/freezes', data)
}
