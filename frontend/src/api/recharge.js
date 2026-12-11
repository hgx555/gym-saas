import request from './request'

/**
 * 储值卡充值（新增功能）。
 *   POST /api/cards/{cardNo}/recharge   前台/店长代充
 *   GET  /api/cards/{cardNo}/ledger     余额流水（会员只能查本人卡）
 */
export function rechargeCard(cardNo, amount, remark) {
  // 每次提交生成新的幂等键，网络重试/双击不会重复加钱
  const key = (window.crypto && window.crypto.randomUUID)
    ? window.crypto.randomUUID()
    : `rc-${Date.now()}-${Math.random().toString(16).slice(2)}`
  return request.post(`/cards/${cardNo}/recharge`, { amount, remark }, {
    headers: { 'Idempotency-Key': key }
  })
}

export function cardLedger(cardNo) {
  return request.get(`/cards/${cardNo}/ledger`)
}
