import request from './request'
import { toPage } from './helpers'

/**
 * 提醒中心（已对齐后端 v1）。
 *
 * 后端 GET /api/reminders?date=&handled= 仅 RECEPTION/MANAGER；
 * 会员视图需要 shxtts 补 MEMBER 权限 + 本人过滤（已发过去）。
 */
export async function listReminders(params) {
  const list = await request.get('/reminders', { params })
  return toPage(list, params)
}

/** 仅店长可调用 */
export function runReminders() {
  return request.post('/reminders/run')
}

export function handleReminder(id) {
  return request.put(`/reminders/${id}/handled`)
}
