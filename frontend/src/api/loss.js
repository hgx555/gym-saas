import request from './request'

/** 挂失与补卡（新增功能）。 */
export function reportLoss(cardNo, reason) {
  return request.post(`/cards/${cardNo}/report-loss`, { reason })
}
export function replaceCard(cardNo, reason) {
  return request.post(`/cards/${cardNo}/replace`, { reason })
}
export function listReplacements() {
  return request.get('/cards/replacements')
}
