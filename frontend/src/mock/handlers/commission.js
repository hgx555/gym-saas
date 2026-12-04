import { mockDb } from '../data'
import {
  fail,
  money,
  monthOf,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 提成与工资预览 mock（对齐后端 v1）。
 *
 * 返回字段：coachId / period / rows / salesCommission / teachingCommission /
 * total / cloudTraceId / editable。
 * 导出为 CSV（带 UTF-8 BOM），只允许店长。
 */
export function registerCommissionMocks(mock) {
  mock.onGet('/commissions/preview').reply((config) => {
    const auth = requireRole(config, ['MANAGER', 'COACH'])
    if (auth.error) return auth.error

    const query = params(config)
    const period = query.period || monthOf(mockDb.now)
    const coachId =
      auth.user.role === 'COACH'
        ? auth.user.coachId
        : Number(query.coachId)

    if (!coachId) return fail(40000, '请指定 coachId')

    const rows = mockDb.commissions
      .filter((c) => c.coachId === Number(coachId) && c.period === period)
      .sort((a, b) => a.id - b.id)

    let sales = 0
    let teaching = 0
    let lastTraceId = null
    for (const row of rows) {
      if (row.type === 'SALE') sales += Number(row.amount)
      if (row.type === 'TEACHING') teaching += Number(row.amount)
      if (row.cloudTraceId) lastTraceId = row.cloudTraceId
    }

    return ok({
      coachId: Number(coachId),
      period,
      rows,
      salesCommission: money(sales),
      teachingCommission: money(teaching),
      total: money(sales + teaching),
      cloudTraceId: lastTraceId,
      editable: false
    })
  })

  mock.onGet('/commissions/export').reply((config) => {
    const auth = requireRole(config, ['MANAGER'])
    if (auth.error) return auth.error

    const query = params(config)
    const period = query.period || monthOf(mockDb.now)
    const coachId = Number(query.coachId)
    if (!coachId) return fail(40000, '请指定 coachId')

    const rows = mockDb.commissions.filter(
      (c) => c.coachId === coachId && c.period === period && c.type === 'TEACHING'
    )

    const header = '日期,课时费,系数,节数,提成'
    const lines = rows.map((r) =>
      [r.createdAt, r.baseAmount, r.coefficient, r.sessions, r.amount].join(',')
    )
    const total = money(rows.reduce((sum, r) => sum + Number(r.amount), 0))
    const csv = `﻿${[header, ...lines, `合计,,,,${total}`].join('\n')}`

    return [
      200,
      new Blob([csv], { type: 'text/csv;charset=utf-8' }),
      { 'Content-Disposition': `attachment; filename="commission-${coachId}-${period}.csv"` }
    ]
  })
}
