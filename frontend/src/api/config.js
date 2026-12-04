import request from './request'
import { configMapToItems } from './helpers'

/**
 * 参数配置（已对齐后端 v1）。
 * 后端 GET /api/admin/config 返回 Map<String,String>；
 * PUT 每次只改一个 key，这里把页面传的 items 逐条提交。
 */
export async function getConfig() {
  const map = await request.get('/admin/config')
  return { items: configMapToItems(map) }
}

export async function updateConfig(items) {
  const results = []
  for (const item of items) {
    results.push(
      await request.put('/admin/config', {
        configKey: item.key,
        configValue: String(item.value ?? ''),
        remark: item.remark
      })
    )
  }
  return results
}
