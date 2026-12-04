import { mockDb } from '../data'
import {
  body,
  fail,
  formatDateTime,
  ok,
  requireRole
} from '../helpers'

/**
 * 系统与时钟 mock（与后端 v1 对齐）。
 *
 * - GET /api/health 公开，顶栏所有角色都用它取 serverTime/clockMode；
 * - GET/PUT /api/admin/clock 仅店长，供时间面板使用。
 */
export function registerSystemMocks(mock) {
  mock.onGet('/health').reply(() => {
    return ok({
      status: 'UP',
      app: 'gym-backend (mock)',
      serverTime: mockDb.now,
      clockMode: mockDb.clockMode || 'MOCK'
    })
  })

  mock.onGet('/admin/clock').reply((config) => {
    // 后端 v1 已把“读时钟”对全角色开放，只有 PUT 仍限店长
    const auth = requireRole(config, [])
    if (auth.error) return auth.error
    return ok(clockSnapshot())
  })

  mock.onPut('/admin/clock').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error

    const { mode, fixedDatetime } = body(config)
    if (!['REAL', 'MOCK', 'real', 'mock'].includes(mode)) {
      return fail(40000, '模式只能是 real 或 mock')
    }

    const normalizedMode = String(mode).toUpperCase()
    if (normalizedMode === 'REAL') {
      mockDb.clockMode = 'REAL'
      mockDb.now = formatDateTime(new Date())
    } else {
      mockDb.clockMode = 'MOCK'
      mockDb.now = fixedDatetime || mockDb.now
    }

    return ok(clockSnapshot())
  })
}

function clockSnapshot() {
  return {
    mode: mockDb.clockMode || 'MOCK',
    currentTime: mockDb.now,
    fixedDatetime: mockDb.clockMode === 'MOCK' ? mockDb.now : null
  }
}
