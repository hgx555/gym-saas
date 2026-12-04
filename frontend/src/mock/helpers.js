import { mockDb } from './data'

/**
 * Mock 公共工具。
 * 这里刻意只做“够演示用”的实现，不追求和真实后端 100% 等价；
 * 真实业务规则以后端为准，mock 只负责让页面和流程先跑起来。
 */

let traceSeq = 0

export function ok(data = null, message = 'ok') {
  return [200, { code: 0, message, data, traceId: nextTraceId() }]
}

export function fail(code, message) {
  return [200, { code, message, data: null, traceId: nextTraceId() }]
}

function nextTraceId() {
  traceSeq += 1
  return `mock-${Date.now().toString(36)}-${traceSeq}`
}

/** 读取请求体 JSON；解析失败返回空对象，避免 mock 直接抛错 */
export function body(config) {
  try {
    return JSON.parse(config.data || '{}')
  } catch (e) {
    return {}
  }
}

export function params(config) {
  return config.params || {}
}

/** 读取 multipart/form-data 字段（体测录入用） */
export function formValue(config, name) {
  const data = config.data
  if (data && typeof data.get === 'function') {
    return data.get(name)
  }
  return undefined
}

export function paginate(items, query = {}) {
  const page = Math.max(1, Number(query.page) || 1)
  const size = Math.min(100, Math.max(1, Number(query.size) || 10))
  const start = (page - 1) * size
  return {
    items: items.slice(start, start + size),
    page,
    size,
    total: items.length
  }
}

export function money(value) {
  const n = Number(value)
  return Number.isFinite(n) ? n.toFixed(2) : '0.00'
}

export function parseDateTime(value) {
  if (!value) return new Date(NaN)
  const text = String(value).trim()
  // 兼容 "2026-12-01" 与 "2026-12-01 10:00:00"
  return new Date(text.includes('T') ? text : text.replace(' ', 'T'))
}

export function formatDate(date) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function formatDateTime(date) {
  const datePart = formatDate(date)
  const h = String(date.getHours()).padStart(2, '0')
  const m = String(date.getMinutes()).padStart(2, '0')
  const s = String(date.getSeconds()).padStart(2, '0')
  return `${datePart} ${h}:${m}:${s}`
}

/** 日期加天数，返回 YYYY-MM-DD；按中午计算，避开夏令时边界 */
export function addDays(dateText, days) {
  const [y, m, d] = String(dateText).slice(0, 10).split('-').map(Number)
  const date = new Date(y, m - 1, d, 12, 0, 0)
  date.setDate(date.getDate() + days)
  return formatDate(date)
}

/** 包含首尾的天数，例如 12-31 ~ 01-09 是 10 天 */
export function daysInclusive(startText, endText) {
  const start = parseDateTime(String(startText).slice(0, 10) + ' 00:00:00')
  const end = parseDateTime(String(endText).slice(0, 10) + ' 00:00:00')
  return Math.round((end.getTime() - start.getTime()) / 86400000) + 1
}

/** 距离开课还有多少小时（可能为负） */
export function hoursBetween(startText, nowText) {
  return (parseDateTime(startText).getTime() - parseDateTime(nowText).getTime()) / 3600000
}

export function monthOf(dateText) {
  return String(dateText || '').slice(0, 7)
}

export function getHeader(config, name) {
  const headers = config.headers || {}
  if (typeof headers.get === 'function') {
    return headers.get(name)
  }
  const key = Object.keys(headers).find((k) => k.toLowerCase() === name.toLowerCase())
  return key ? headers[key] : undefined
}

export function publicUser(user) {
  if (!user) return null
  return {
    id: user.id,
    username: user.username,
    realName: user.realName,
    phone: user.phone,
    role: user.role,
    memberId: user.memberId ?? null,
    coachId: user.coachId ?? null
  }
}

/** 从 mock token 中解析当前用户；没有 token 返回 null */
export function currentUser(config) {
  const authorization = getHeader(config, 'Authorization') || ''
  const token = String(authorization).replace(/^Bearer\s+/i, '')
  if (!token.startsWith('mock-token-')) return null
  const username = token.slice('mock-token-'.length)
  return mockDb.users.find((u) => u.username === username) || null
}

/**
 * Mock 版角色校验。
 * 返回 { user } 或 { error }，调用方用 `if (auth.error) return auth.error`。
 */
export function requireRole(config, roles) {
  const user = currentUser(config)
  if (!user) return { error: fail(40100, '登录已过期，请重新登录') }
  if (Array.isArray(roles) && roles.length > 0 && !roles.includes(user.role)) {
    return { error: fail(40300, '无操作权限，请联系店长') }
  }
  return { user }
}

export function findMember(memberId) {
  return mockDb.members.find((m) => m.id === Number(memberId)) || null
}

export function memberName(memberId) {
  return findMember(memberId)?.name || '—'
}

export function findCoach(coachId) {
  return mockDb.coaches.find((c) => c.id === Number(coachId)) || null
}

export function coachName(coachId) {
  return findCoach(coachId)?.name || '—'
}

export function findCardType(cardTypeId) {
  return mockDb.cardTypes.find((t) => t.id === Number(cardTypeId)) || null
}

export function cardTypeName(cardTypeId) {
  return findCardType(cardTypeId)?.name || '—'
}

export function findCardByNo(cardNo) {
  return mockDb.cards.find((c) => c.cardNo === String(cardNo || '').trim()) || null
}

export function cardView(card) {
  return {
    ...card,
    memberName: memberName(card.memberId),
    cardTypeName: cardTypeName(card.cardTypeId)
  }
}

export function nextId(list) {
  return list.reduce((max, item) => Math.max(max, Number(item.id) || 0), 0) + 1
}

/** 课时余额 = 流水最后一条的 balanceAfter；没有流水则为 0 */
export function creditBalance(memberId) {
  const rows = mockDb.creditLedger
    .filter((r) => r.memberId === Number(memberId))
    .sort((a, b) => a.id - b.id)
  return rows.length ? rows[rows.length - 1].balanceAfter : 0
}

/** 同一个 Idempotency-Key 的首次核销结果，用于演示“连点不重复扣” */
export const idempotencyCache = new Map()
