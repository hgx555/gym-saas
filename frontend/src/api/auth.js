import request from './request'

/**
 * 认证接口（已对齐后端 v1）。
 *
 * 后端 LoginResult 是扁平结构：
 *   { token, userId, username, realName, role, expiresInMinutes,
 *     memberId, coachId }
 * 前端 store 需要 { token, user }，所以在这里做一次归一化。
 *
 * /auth/me 也返回同样的 userId/memberId/coachId 字段。
 */
function normalizeUser(raw) {
  return {
    id: raw.userId ?? raw.id ?? null,
    username: raw.username || '',
    realName: raw.realName || raw.username || '',
    role: raw.role || '',
    memberId: raw.memberId ?? null,
    coachId: raw.coachId ?? null,
    expiresInMinutes: raw.expiresInMinutes ?? null
  }
}

export async function login(data) {
  const res = await request.post('/auth/login', data)
  // 兼容 mock 的 { token, user } 与后端的扁平结构
  if (res && res.user) {
    return res
  }
  return {
    token: res.token,
    user: normalizeUser(res)
  }
}

export async function me() {
  const res = await request.get('/auth/me')
  if (res && res.user) return res.user
  return normalizeUser(res)
}
