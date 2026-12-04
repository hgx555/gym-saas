import { mockDb } from '../data'
import {
  body,
  fail,
  nextId,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 会员档案 mock（对齐后端 v1）：
 *   GET  /api/members?keyword=
 *   POST /api/members
 *   GET  /api/members/{id}
 */
export function registerMemberMocks(mock) {
  mock.onGet('/members').reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const keyword = String(params(config).keyword || '').trim().toLowerCase()
    const list = mockDb.members.filter((m) => {
      if (!keyword) return true
      return (
        String(m.memberNo || '').toLowerCase().includes(keyword) ||
        String(m.name || '').toLowerCase().includes(keyword) ||
        String(m.phone || '').includes(keyword)
      )
    })
    return ok(list)
  })

  mock.onPost('/members').reply((config) => {
    const auth = requireRole(config, ['RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const req = body(config)
    const memberNo = String(req.memberNo || '').trim()
    const name = String(req.name || '').trim()
    if (!memberNo) return fail(40000, '会员号不能为空')
    if (!name) return fail(40000, '姓名不能为空')
    if (mockDb.members.some((m) => m.memberNo === memberNo)) {
      return fail(40900, '会员号已存在')
    }

    const member = {
      id: nextId(mockDb.members),
      userId: null,
      memberNo,
      name,
      phone: req.phone || null,
      gender: req.gender || null,
      birthday: req.birthday || null,
      remark: req.remark || null
    }
    mockDb.members.push(member)
    return ok(member, '建档成功')
  })

  mock.onGet(/\/members\/\d+$/).reply((config) => {
    const auth = requireRole(config, [])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/members\/(\d+)$/)?.[1])
    const member = mockDb.members.find((m) => m.id === id)
    return member ? ok(member) : fail(40400, '会员不存在')
  })
}
