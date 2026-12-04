import { mockDb } from '../data'
import {
  addDays,
  body,
  daysInclusive,
  fail,
  nextId,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 会籍冻结 mock（对齐后端 v1）。
 *
 * GET  /api/freezes?memberCardId=   必须传卡 id
 * POST /api/freezes                 提交即 APPROVED 并顺延到期日
 *
 * 演示：MK0001 原到期日 2026-12-31，冻结 2026-12-31 ~ 2027-01-09（10 天）
 * -> 新到期日 2027-01-10。
 */
export function registerFreezeMocks(mock) {
  mock.onGet('/freezes').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const cardId = params(config).memberCardId
    if (!cardId) return fail(40000, '请指定 memberCardId')

    const card = mockDb.cards.find((c) => c.id === Number(cardId))
    if (!card) return fail(40400, '会员卡不存在')
    if (auth.user.role === 'MEMBER' && card.memberId !== auth.user.memberId) {
      return fail(40300, '无权查看他人会员卡的冻结记录')
    }

    const list = mockDb.freezes
      .filter((f) => f.memberCardId === Number(cardId))
      .sort((a, b) => b.id - a.id)
    return ok(list)
  })

  mock.onPost('/freezes').reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    if (!req.memberCardId || !req.startDate || !req.endDate) {
      return fail(40000, '请选择会员卡与冻结起止日期')
    }
    if (String(req.endDate) < String(req.startDate)) {
      return fail(40000, '结束日期不能早于开始日期')
    }

    const card = mockDb.cards.find((c) => c.id === Number(req.memberCardId))
    if (!card) return fail(40400, '会员卡不存在')
    if (auth.user.role === 'MEMBER' && card.memberId !== auth.user.memberId) {
      return fail(40300, '只能冻结自己的会员卡')
    }

    const days = daysInclusive(req.startDate, req.endDate)
    if (days < 1 || days > 30) return fail(40000, '冻结天数需在 1~30 天之间')

    const year = String(req.startDate).slice(0, 4)
    const usedThisYear = mockDb.freezes.filter(
      (f) =>
        f.memberCardId === card.id &&
        String(f.startDate).slice(0, 4) === year &&
        f.status !== 'REJECTED'
    ).length

    if (usedThisYear >= 3) return fail(40900, '本年冻结次数已用满（3 次）')

    const overlap = mockDb.freezes.find(
      (f) =>
        f.memberCardId === card.id &&
        f.status !== 'REJECTED' &&
        String(req.startDate) <= String(f.endDate) &&
        String(req.endDate) >= String(f.startDate)
    )
    if (overlap) {
      return fail(40900, `与已有冻结区间 ${overlap.startDate} 至 ${overlap.endDate} 重叠`)
    }

    const oldExpireDate = card.expireDate
    const newExpireDate = addDays(oldExpireDate, days)
    card.originalExpireDate = card.originalExpireDate || oldExpireDate
    card.expireDate = newExpireDate

    const freeze = {
      id: nextId(mockDb.freezes),
      memberCardId: card.id,
      memberId: card.memberId,
      startDate: req.startDate,
      endDate: req.endDate,
      days,
      status: 'APPROVED',
      reason: req.reason || '会员申请',
      rejectReason: null,
      appliedAt: mockDb.now,
      approvedAt: mockDb.now,
      createdAt: mockDb.now
    }
    mockDb.freezes.push(freeze)

    return ok(
      {
        freezeId: freeze.id,
        days,
        oldExpireDate,
        newExpireDate,
        usedThisYear: usedThisYear + 1,
        maxTimesPerYear: 3
      },
      '冻结成功'
    )
  })
}
