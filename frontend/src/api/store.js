import request from './request'

/** 门店停业公告（新增功能）。 */
export function publishClosure(data) {
  return request.post('/admin/store-closures', data)
}

export function listClosures() {
  return request.get('/admin/store-closures')
}

export function cancelClosure(id, restoreSlots = false) {
  return request.post(`/admin/store-closures/${id}/cancel`, { restoreSlots })
}

export function storeStatus() {
  return request.get('/store-status')
}
