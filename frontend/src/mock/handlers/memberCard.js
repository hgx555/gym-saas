import { mockDb } from '../data'
import {
  body,
  fail,
  findCardByNo,
  findCardType,
  findMember,
  getHeader,
  idempotencyCache,
  money,
  nextId,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 会员卡与核销 mock（对齐后端 v1）。
 *
 *   GET  /api/cards/types
 *   GET  /api/cards?memberId=
 *   POST /api/cards
 *   GET  /api/cards/{cardNo}
 *   POST /api/checkin           Idempotency-Key
 *   GET  /api/checkin/records
 *
 * 关键数字：MK0001 储值卡余额 1000.00，折扣 0.80，单次标价 100.00，
 * 核销一次扣 80.00，余额 920.00。
 */
export function registerMemberCardMocks(mock) {
  mock.onGet('/cards/types').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error
    return ok(mockDb.cardTypes)
  })

  mock.onGet('/cards').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const query = params(config)
    let memberId = query.memberId ? Number(query.memberId) : null

    // 会员只能看本人卡；员工必须指定 memberId（与后端一致）
    if (auth.user.role === 'MEMBER') {
      memberId = auth.user.memberId
    }
    if (!memberId) {
      return fail(40000, '请指定 memberId')
    }

    const list = mockDb.cards.filter((c) => c.memberId === memberId)
    return ok(list)
  })

  mock.onPost('/cards').reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    const member = findMember(req.memberId)
    const cardType = findCardType(req.cardTypeId)
    if (!member) return fail(40400, '会员不存在')
    if (!cardType) return fail(40400, '卡类型不存在或已停用')

    const today = mockDb.now.slice(0, 10)
    const validDays = cardType.validDays || 365
    const expireDate = addDaysText(today, validDays)
    const card = {
      id: nextId(mockDb.cards),
      cardNo: `MK${String(mockDb.cards.length + 1).padStart(4, '0')}`,
      memberId: member.id,
      cardTypeId: cardType.id,
      category: cardType.category,
      status: 'ACTIVE',
      startDate: req.startDate || today,
      expireDate,
      originalExpireDate: expireDate,
      remainTimes: cardType.category === 'COUNT' ? cardType.totalTimes : null,
      balance: cardType.category === 'VALUE' ? cardType.price : null,
      discountRate: cardType.discountRate,
      singlePrice: cardType.singlePrice,
      version: 0
    }
    mockDb.cards.push(card)

    // 售卡提成：演示 V10，真实后端由 fn-commission 计算
    if (req.coachId && Number(cardType.price) > 0) {
      const amount = money(Number(cardType.price) * 0.05)
      mockDb.commissions.push({
        id: nextId(mockDb.commissions),
        coachId: Number(req.coachId),
        type: 'SALE',
        baseAmount: money(cardType.price),
        coefficient: '1.00',
        sessions: 0,
        amount,
        period: mockDb.now.slice(0, 7),
        bookingId: null,
        memberCardId: card.id,
        source: 'HUAWEI_FUNCTIONGRAPH',
        cloudTraceId: `mock-cloud-sale-${card.id}`,
        createdAt: mockDb.now
      })
    }

    return ok(card, '办卡成功')
  })

  mock.onGet(/\/cards\/[^/]+$/).reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const cardNo = decodeURIComponent(String(config.url).split('/').pop())
    const card = findCardByNo(cardNo)
    if (!card) return fail(40400, '卡号不存在')
    if (auth.user.role === 'MEMBER' && card.memberId !== auth.user.memberId) {
      return fail(40300, '无权查看他人的会员卡')
    }
    return ok(card)
  })

  mock.onPost('/checkin').reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const idempotencyKey = getHeader(config, 'Idempotency-Key')
    if (!idempotencyKey) return fail(40000, '缺少幂等键（请求头 Idempotency-Key）')
    if (idempotencyCache.has(idempotencyKey)) {
      return idempotencyCache.get(idempotencyKey)
    }

    const { cardNo } = body(config)
    const card = findCardByNo(cardNo)
    if (!card) return fail(40400, '卡号不存在')

    const today = mockDb.now.slice(0, 10)
    if (card.status === 'FROZEN') return fail(40900, '会籍冻结中，暂不能入场')
    if (card.status === 'USED_UP') return fail(40900, '次数已用尽，请联系前台续卡')
    if (card.status === 'EXPIRED' || (card.expireDate && card.expireDate < today)) {
      card.status = 'EXPIRED'
      return fail(40900, `会籍已于 ${card.expireDate} 到期`)
    }

    let consumeType = 'UNLIMITED'
    let consumeAmount = '0.00'
    let timesBefore = null
    let timesAfter = null
    let balanceBefore = null
    let balanceAfter = null

    if (card.category === 'VALUE') {
      consumeType = 'BALANCE'
      consumeAmount = money(Number(card.singlePrice) * Number(card.discountRate))
      balanceBefore = Number(card.balance)
      if (balanceBefore < Number(consumeAmount)) {
        return fail(
          40900,
          `余额不足（本次需 ${consumeAmount}，当前余额 ${money(balanceBefore)}）`
        )
      }
      balanceAfter = Number((balanceBefore - Number(consumeAmount)).toFixed(2))
      card.balance = money(balanceAfter)
    } else if (card.category === 'COUNT') {
      consumeType = 'TIMES'
      timesBefore = Number(card.remainTimes)
      if (timesBefore < 1) {
        return fail(40900, '次数已用尽，请联系前台续卡')
      }
      timesAfter = timesBefore - 1
      card.remainTimes = timesAfter
    }

    const record = {
      id: nextId(mockDb.checkins),
      memberId: card.memberId,
      memberCardId: card.id,
      checkinAt: mockDb.now,
      consumeType,
      consumeAmount,
      timesBefore,
      timesAfter,
      balanceBefore,
      balanceAfter,
      operatorId: auth.user.id,
      idempotencyKey
    }
    mockDb.checkins.push(record)

    const member = findMember(card.memberId)
    const result = {
      allowed: true,
      reasonCode: null,
      consumeAmount,
      consumeType,
      cardNo: card.cardNo,
      memberName: member?.name || null,
      remainTimes: timesAfter,
      balance: balanceAfter,
      checkinAt: mockDb.now,
      duplicated: false
    }
    const reply = ok(result, '放行成功')
    idempotencyCache.set(idempotencyKey, reply)
    return reply
  })

  mock.onGet('/checkin/records').reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const query = params(config)
    let list = [...mockDb.checkins]
    if (query.memberId) list = list.filter((r) => r.memberId === Number(query.memberId))
    list.sort((a, b) => b.id - a.id)
    return ok(list)
  })
}

function addDaysText(dateText, days) {
  const [y, m, d] = String(dateText).split('-').map(Number)
  const date = new Date(y, m - 1, d, 12, 0, 0)
  date.setDate(date.getDate() + Number(days || 0))
  const yy = date.getFullYear()
  const mm = String(date.getMonth() + 1).padStart(2, '0')
  const dd = String(date.getDate()).padStart(2, '0')
  return `${yy}-${mm}-${dd}`
}
