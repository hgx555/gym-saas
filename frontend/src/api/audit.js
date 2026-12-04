import request from './request'
import { toPage } from './helpers'

/**
 * 审计日志（已对齐后端 v1）。
 * GET /api/admin/audit-logs?action=&objectType=，仅店长；后端返回数组。
 */
export async function listAuditLogs(params) {
  const list = await request.get('/admin/audit-logs', { params })
  return toPage(list, params)
}
