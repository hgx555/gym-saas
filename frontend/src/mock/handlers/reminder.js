import { mockDb } from '../data'
import { fail, ok, params, requireRole } from '../helpers'

/**
 * 提醒中心 mock。
 *
 * 后端 GET /api/reminders 目前只允许 RECEPTION/MANAGER；
 * 会员视图需要 shxtts 补 MEMBER 权限 + 按本人过滤（已发过去）。
 * mock 先按“会员看本人”实现，方便页面和演示。
 */
export function registerReminderMocks(mock) {
  mock.onGet('/reminders').reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MEMBER', 'MANAGER'])
    if (auth.error) return auth.error

    const query = params(config)
    let list = [...mockDb.reminders]

    if (auth.user.role === 'MEMBER') {
      list = list.filter((r) => r.memberId === auth.user.memberId)
    }
    if (query.date) list = list.filter((r) => r.remindDate === query.date)
    if (query.handled !== undefined && query.handled !== null && query.handled !== '') {
      const handled = query.handled === true || query.handled === 'true' || Number(query.handled) === 1
      list = list.filter((r) => Boolean(r.handled) === handled)
    }

    list.sort((a, b) => String(b.remindDate).localeCompare(String(a.remindDate)) || b.id - a.id)
    return ok(list)
  })

  mock.onPost('/reminders/run').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error

    return ok({
      today: mockDb.now.slice(0, 10),
      scannedMembers: mockDb.members.length,
      created: 0,
      skipped: mockDb.reminders.length,
      keys: [],
      message: '今日任务已执行：重复触发不新增提醒'
    })
  })

  mock.onPut(/\/reminders\/\d+\/handled$/).reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/reminders\/(\d+)\/handled$/)?.[1])
    const reminder = mockDb.reminders.find((r) => r.id === id)
    if (!reminder) return fail(40400, '提醒不存在')

    reminder.handled = 1
    reminder.handleBy = auth.user.id
    reminder.handleAt = mockDb.now
    return ok(reminder, '已标记处理')
  })
}
