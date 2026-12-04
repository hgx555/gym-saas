/**
 * 教练展示名映射。
 *
 * 后端 v1 的 CoachSlot / Booking / Commission 只返回 coachId，没有 coachName，
 * 也还没有 GET /api/coaches 列表接口。这里先按 db/seed.sql 的两名教练做展示映射：
 *   id=1 李教练 JUNIOR 80.00
 *   id=2 王教练 SENIOR 100.00
 *
 * 如果后面后端补了教练列表接口，只需要把这里换成接口数据。
 */
export const COACH_OPTIONS = [
  { id: 1, name: '李教练', level: 'JUNIOR' },
  { id: 2, name: '王教练', level: 'SENIOR' }
]

export function coachName(coachId) {
  return COACH_OPTIONS.find((c) => c.id === Number(coachId))?.name || `教练 #${coachId}`
}
