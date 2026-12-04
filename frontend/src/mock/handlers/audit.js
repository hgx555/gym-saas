import { mockDb } from '../data'
import { ok, params, requireRole } from '../helpers'

/**
 * 审计日志 mock（对齐后端 v1）。
 * GET /api/admin/audit-logs?action=&objectType=，仅店长；返回数组。
 */
export function registerAuditMocks(mock) {
  mock.onGet('/admin/audit-logs').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error

    const query = params(config)
    let list = [...mockDb.auditLogs]
    if (query.action) list = list.filter((r) => r.action === query.action)
    if (query.objectType) list = list.filter((r) => r.objectType === query.objectType)

    list.sort((a, b) => b.id - a.id)
    return ok(list)
  })
}
