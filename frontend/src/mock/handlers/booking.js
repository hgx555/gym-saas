import { mockDb } from '../data'
import {
  body,
  creditBalance,
  fail,
  findCoach,
  money,
  monthOf,
  nextId,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 私教时段 / 预约 / 取消 / 课时 mock（对齐后端 v1）。
 *
 * 后端列表接口都直接返回数组；页面由 api/helpers.js 的 toPage 包装。
 * 取消规则：距开课 > 2 小时退 1 课时；0 < t <= 2 小时不退；t <= 0 不可取消。
 */
export function registerBookingMocks(mock) {
  mock.onGet('/slots').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const query = params(config)
    let list = [...mockDb.slots]
    if (query.coachId) list = list.filter((s) => s.coachId === Number(query.coachId))
    if (query.date) list = list.filter((s) => String(s.startAt).startsWith(query.date))
    list.sort((a, b) => String(a.startAt).localeCompare(String(b.startAt)))
    return ok(list)
  })

  mock.onPost('/slots').reply((config) => {
    const auth = requireRole(config, ['COACH', 'MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    const coachId = Number(req.coachId || auth.user.coachId)
    if (!coachId) return fail(40000, '缺少 coachId')
    if (!req.startAt || !req.endAt) return fail(40000, '请选择开始与结束时间')
    if (String(req.startAt) >= String(req.endAt)) return fail(40000, '结束时间必须晚于开始时间')

    const minutes =
      (new Date(String(req.endAt).replace(' ', 'T')) -
        new Date(String(req.startAt).replace(' ', 'T'))) /
      60000
    if (minutes < 30 || minutes > 180) {
      return fail(40000, '单个时段时长需在 30~180 分钟之间')
    }

    const overlap = mockDb.slots.some(
      (s) =>
        s.coachId === coachId &&
        s.status === 'OPEN' &&
        String(req.startAt) < String(s.endAt) &&
        String(req.endAt) > String(s.startAt)
    )
    if (overlap) return fail(40900, '与已有可约时段重叠')

    const slot = {
      id: nextId(mockDb.slots),
      coachId,
      startAt: req.startAt,
      endAt: req.endAt,
      capacity: req.capacity && req.capacity > 0 ? Number(req.capacity) : 1,
      booked: 0,
      status: 'OPEN'
    }
    mockDb.slots.push(slot)
    return ok(slot, '时段发布成功')
  })

  mock.onDelete(/\/slots\/\d+$/).reply((config) => {
    const auth = requireRole(config, ['COACH', 'MANAGER'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/slots\/(\d+)$/)?.[1])
    const slot = mockDb.slots.find((s) => s.id === id)
    if (!slot) return fail(40400, '时段不存在')
    if (slot.booked > 0) return fail(40900, '该时段已有预约，请先联系会员取消')
    slot.status = 'CLOSED'
    return ok(slot, '时段已撤销')
  })

  mock.onGet('/bookings').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const query = params(config)
    let memberId = query.memberId ? Number(query.memberId) : null
    let coachId = query.coachId ? Number(query.coachId) : null

    // 与后端 CurrentUserService 一致：会员看本人，教练看本人，店长看全部
    if (auth.user.role === 'MEMBER') memberId = auth.user.memberId
    if (auth.user.role === 'COACH') coachId = auth.user.coachId

    let list = [...mockDb.bookings]
    if (memberId) list = list.filter((b) => b.memberId === memberId)
    if (coachId) list = list.filter((b) => b.coachId === coachId)
    list.sort((a, b) => b.id - a.id)
    return ok(list)
  })

  mock.onPost('/bookings').reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    const memberId =
      auth.user.role === 'MEMBER' ? auth.user.memberId : Number(req.memberId)
    if (!memberId) return fail(40000, '请指定 memberId')

    const slot = mockDb.slots.find((s) => s.id === Number(req.slotId))
    if (!slot) return fail(40400, '时段不存在')
    if (slot.status !== 'OPEN' || slot.booked >= slot.capacity) {
      return fail(40900, '该时段已被预约')
    }

    const duplicated = mockDb.bookings.some(
      (b) =>
        b.slotId === slot.id &&
        b.memberId === memberId &&
        ['BOOKED', 'COMPLETED'].includes(b.status)
    )
    if (duplicated) return fail(40900, '你已预约该时段')

    const balance = creditBalance(memberId)
    if (balance < 1) return fail(40900, '课时不足，无法预约')

    const booking = {
      id: nextId(mockDb.bookings),
      bookingNo: `BK${String(mockDb.bookings.length + 1).padStart(4, '0')}`,
      memberId,
      coachId: slot.coachId,
      slotId: slot.id,
      status: 'BOOKED',
      classStartAt: slot.startAt,
      creditsUsed: 1,
      bookedAt: mockDb.now,
      cancelledAt: null,
      cancelNote: null
    }
    mockDb.bookings.push(booking)

    slot.booked += 1
    if (slot.booked >= slot.capacity) slot.status = 'FULL'

    mockDb.creditLedger.push({
      id: nextId(mockDb.creditLedger),
      memberId,
      bookingId: booking.id,
      changeAmount: -1,
      balanceAfter: balance - 1,
      reason: 'BOOKING',
      remark: '预约扣减 1 课时',
      createdAt: mockDb.now
    })

    return ok(booking, '预约成功')
  })

  mock.onPost(/\/bookings\/\d+\/cancel$/).reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/bookings\/(\d+)\/cancel$/)?.[1])
    const booking = mockDb.bookings.find((b) => b.id === id)
    if (!booking) return fail(40400, '预约不存在')
    if (auth.user.role === 'MEMBER' && booking.memberId !== auth.user.memberId) {
      return fail(40300, '无权取消他人的预约')
    }
    if (booking.status !== 'BOOKED') return fail(40900, '该预约当前状态不可取消')

    const minutes = (new Date(String(booking.classStartAt).replace(' ', 'T')) -
      new Date(String(mockDb.now).replace(' ', 'T'))) / 60000
    if (minutes <= 0) return fail(40900, '已开课，不能取消')

    const refund = minutes > 2 * 60
    booking.status = 'CANCELLED'
    booking.cancelledAt = mockDb.now

    const slot = mockDb.slots.find((s) => s.id === booking.slotId)
    if (slot) {
      slot.booked = Math.max(0, slot.booked - 1)
      slot.status = 'OPEN'
    }

    if (refund) {
      const balance = creditBalance(booking.memberId)
      mockDb.creditLedger.push({
        id: nextId(mockDb.creditLedger),
        memberId: booking.memberId,
        bookingId: booking.id,
        changeAmount: 1,
        balanceAfter: balance + 1,
        reason: 'CANCEL_REFUND',
        remark: '开课前 2 小时以上取消，退还课时',
        createdAt: mockDb.now
      })
    }

    return ok({
      bookingId: booking.id,
      hoursBeforeClass: Math.round(minutes / 6.0) / 10.0,
      refunded: refund,
      creditBalance: creditBalance(booking.memberId)
    })
  })

  mock.onPost(/\/bookings\/\d+\/complete$/).reply((config) => {
    const auth = requireRole(config, ['COACH', 'MANAGER'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/bookings\/(\d+)\/complete$/)?.[1])
    const booking = mockDb.bookings.find((b) => b.id === id)
    if (!booking) return fail(40400, '预约不存在')
    if (booking.status !== 'BOOKED') return fail(40900, '该预约当前状态不可确认上课')

    booking.status = 'COMPLETED'

    const coach = findCoach(booking.coachId)
    const coefficient = coach?.level === 'SENIOR' ? 1.2 : 1.0
    mockDb.commissions.push({
      id: nextId(mockDb.commissions),
      coachId: booking.coachId,
      type: 'TEACHING',
      baseAmount: coach?.hourlyFee || '0.00',
      coefficient: coefficient.toFixed(2),
      sessions: 1,
      amount: money(Number(coach?.hourlyFee || 0) * coefficient * 1),
      period: monthOf(mockDb.now),
      bookingId: booking.id,
      memberCardId: null,
      source: 'HUAWEI_FUNCTIONGRAPH',
      cloudTraceId: `mock-cloud-teaching-${booking.id}`,
      createdAt: mockDb.now
    })

    return ok(booking, '已确认上课')
  })

  mock.onGet('/credits').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error
    const memberId = resolveMemberId(auth.user, params(config))
    if (!memberId) return fail(40000, '请指定 memberId')
    return ok({ memberId, balance: creditBalance(memberId) })
  })

  mock.onGet('/credits/ledger').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error
    const memberId = resolveMemberId(auth.user, params(config))
    if (!memberId) return fail(40000, '请指定 memberId')

    const list = mockDb.creditLedger
      .filter((r) => r.memberId === memberId)
      .sort((a, b) => b.id - a.id)
    return ok(list)
  })
}

function resolveMemberId(user, query) {
  if (user.role === 'MEMBER') return user.memberId
  return query.memberId ? Number(query.memberId) : null
}
