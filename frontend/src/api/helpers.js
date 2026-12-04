/**
 * API 适配小工具。
 *
 * 后端 v1 的列表接口大多直接返回数组（没有分页），而页面统一按
 * { items, total } 使用。这里集中做一次包装，页面就不用关心后端返回的是
 * 数组还是分页对象。
 */
export function toPage(listOrPage, params = {}) {
  if (Array.isArray(listOrPage)) {
    return {
      items: listOrPage,
      page: Number(params.page) || 1,
      size: Number(params.size) || listOrPage.length,
      total: listOrPage.length
    }
  }
  if (listOrPage && Array.isArray(listOrPage.items)) {
    return listOrPage
  }
  return {
    items: [],
    page: Number(params.page) || 1,
    size: Number(params.size) || 0,
    total: 0
  }
}

/** 后端 /api/admin/config 返回 Map<String,String>，页面按 items 渲染 */
export function configMapToItems(map) {
  return Object.entries(map || {}).map(([key, value]) => ({ key, value }))
}
