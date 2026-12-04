import { mockDb } from '../data'
import { body, fail, ok, requireRole } from '../helpers'

/**
 * 参数配置 mock（对齐后端 v1）。
 * GET /api/admin/config 返回 Map<String,String>；
 * PUT 每次只改一个 key，body { configKey, configValue, remark }。
 */
export function registerConfigMocks(mock) {
  mock.onGet('/admin/config').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error
    return ok(toMap())
  })

  mock.onPut('/admin/config').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    const key = String(req.configKey || '').trim()
    const value = String(req.configValue ?? '').trim()
    if (!key) return fail(40000, 'configKey 不能为空')
    if (!value) return fail(40000, 'configValue 不能为空')

    const error = validate(key, value)
    if (error) return fail(40000, error)

    const target = mockDb.config.find((c) => c.key === key)
    if (target) {
      target.value = value
      if (req.remark) target.remark = req.remark
    } else {
      mockDb.config.push({ key, value, remark: req.remark || null })
    }

    return ok({ [key]: value }, '参数已保存，仅影响新业务')
  })
}

function toMap() {
  return mockDb.config.reduce((map, item) => {
    map[item.key] = item.value
    return map
  }, {})
}

function validate(key, value) {
  if (key === 'COMMISSION.SALES_RATE' && !(Number(value) > 0)) {
    return '销售提成比例必须大于 0'
  }
  if (key.startsWith('COMMISSION.COEF.') && !(Number(value) > 0)) {
    return '教练课时费系数必须大于 0'
  }
  if (key === 'BODYTEST.HEART_RATE_UPPER') {
    const rate = Number(value)
    if (!Number.isFinite(rate) || rate < 30 || rate > 220) {
      return '心率上限需在 30~220 之间'
    }
  }
  if (key === 'FREEZE.MAX_TIMES_PER_YEAR' && !(Number(value) >= 1)) {
    return '每年冻结次数至少为 1'
  }
  if (key === 'FREEZE.MAX_DAYS' && !(Number(value) >= 1 && Number(value) <= 60)) {
    return '单次冻结最多天数需在 1~60 之间'
  }
  if (key === 'BOOKING.CANCEL_FREE_HOURS' && Number(value) < 0) {
    return '取消免费时限不能为负数'
  }
  return null
}
