import request from './request'
import { toPage } from './helpers'

/**
 * 会员卡与入场核销（已对齐后端 v1）。
 *
 * 后端路径：
 *   GET  /api/cards/types
 *   GET  /api/cards?memberId=
 *   POST /api/cards
 *   POST /api/checkin           Header: Idempotency-Key
 *   GET  /api/checkin/records
 */
export function listCardTypes() {
  return request.get('/cards/types')
}

export async function listCards(params) {
  const list = await request.get('/cards', { params })
  return toPage(list, params)
}

export function createCard(data) {
  return request.post('/cards', data)
}

export function checkin(cardNo, idempotencyKey) {
  return request.post(
    '/checkin',
    { cardNo },
    { headers: { 'Idempotency-Key': idempotencyKey } }
  )
}

export async function listCheckins(params) {
  const list = await request.get('/checkin/records', { params })
  return toPage(list, params)
}
