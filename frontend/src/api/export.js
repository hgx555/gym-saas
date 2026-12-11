import request from './request'

/** 报表导出中心（新增功能）。返回 Blob 由页面触发下载。 */
export function exportCsv(kind) {
  return request.get(`/admin/exports/${kind}`, { responseType: 'blob' })
}
