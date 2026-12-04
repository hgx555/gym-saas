import request from './request'
import { toPage } from './helpers'

/**
 * 会员档案（已对齐后端 v1：GET/POST /api/members）。
 */
export async function searchMembers(keyword) {
  const list = await request.get('/members', { params: { keyword } })
  return toPage(list)
}

export function createMember(data) {
  return request.post('/members', data)
}

export function getMember(id) {
  return request.get(`/members/${id}`)
}
