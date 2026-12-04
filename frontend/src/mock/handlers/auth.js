import { mockDb } from '../data'
import { body, fail, ok, requireRole } from '../helpers'

/**
 * 认证 mock（与后端 v1 LoginResult 形状一致）。
 * 后端返回扁平结构：userId / username / realName / role / expiresInMinutes。
 * memberId / coachId 是前端页面需要的额外字段；后端 /auth/me 补上后即可一致。
 */
export function registerAuthMocks(mock) {
  mock.onPost('/auth/login').reply((config) => {
    const { username, password } = body(config)
    const user = mockDb.users.find((u) => u.username === String(username || '').trim())

    if (!user || user.password !== password) {
      return fail(40100, '用户名或密码错误')
    }

    return ok({
      token: `mock-token-${user.username}`,
      userId: user.id,
      username: user.username,
      realName: user.realName,
      role: user.role,
      memberId: user.memberId ?? null,
      coachId: user.coachId ?? null,
      expiresInMinutes: 720
    })
  })

  mock.onGet('/auth/me').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error
    return ok({
      userId: auth.user.id,
      username: auth.user.username,
      realName: auth.user.realName,
      role: auth.user.role,
      memberId: auth.user.memberId ?? null,
      coachId: auth.user.coachId ?? null
    })
  })
}
