import request from './request'

/**
 * 提成与工资预览（已对齐后端 v1）。
 *
 * 后端 preview 返回：
 *   { coachId, period, rows, salesCommission, teachingCommission, total,
 *     cloudTraceId, editable }
 * export 返回 CSV（UTF-8 BOM），前端只负责触发下载。
 */
export function previewCommission(params) {
  return request.get('/commissions/preview', { params })
}

export function exportCommission(params) {
  return request.get('/commissions/export', {
    params,
    responseType: 'blob'
  })
}
