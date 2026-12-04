import { mockDb } from '../data'
import {
  fail,
  formValue,
  nextId,
  ok,
  params,
  requireRole
} from '../helpers'

/**
 * 体测档案 mock（对齐后端 v1 + 待补列表接口）。
 *
 * 后端已实现：
 *   POST /api/assessments（multipart）
 *   PUT  /api/assessments/{id}/heart-rate?heartRate=
 *   GET  /api/assessments/{id}
 *   GET  /api/assessments/{id}/history
 *   GET  /api/assessments/{id}/attachment-url
 * 列表 GET /api/assessments?memberId= 等 shxtts 补；mock 先支持。
 */
export function registerAssessmentMocks(mock) {
  mock.onGet('/assessments').reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'COACH', 'RECEPTION'])
    if (auth.error) return auth.error

    const query = params(config)
    let list = [...mockDb.assessments]
    if (auth.user.role === 'MEMBER') {
      list = list.filter((a) => a.memberId === auth.user.memberId)
    } else if (query.memberId) {
      list = list.filter((a) => a.memberId === Number(query.memberId))
    } else {
      // 与后端 CurrentUserService.resolveMemberId 一致：员工必须指定会员
      return fail(40000, '请指定 memberId')
    }

    list.sort((a, b) => b.id - a.id)
    return ok(list)
  })

  mock.onPost('/assessments').reply((config) => {
    const auth = requireRole(config, ['COACH', 'RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const memberId = Number(formValue(config, 'memberId'))
    const testDate = formValue(config, 'testDate') || mockDb.now.slice(0, 10)
    const heartRate = Number(formValue(config, 'heartRate'))
    const file = formValue(config, 'file')

    if (!memberId) return fail(40000, '请选择会员')
    if (!Number.isFinite(heartRate) || heartRate < 30 || heartRate > 220) {
      return fail(40000, '心率需在 30~220 之间')
    }

    const assessment = buildAssessment({
      memberId,
      testDate,
      heartRate,
      objectKey: file ? `assessments/${nextId(mockDb.assessments)}/${file.name || 'attachment'}` : null,
      createdBy: auth.user.id
    })
    mockDb.assessments.push(assessment)
    return ok(assessment, assessment.adviceText ? '已录入，并生成建议' : '已录入，无需生成建议')
  })

  mock.onPut(/\/assessments\/\d+\/heart-rate$/).reply((config) => {
    const auth = requireRole(config, ['COACH', 'RECEPTION', 'MANAGER'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/assessments\/(\d+)\/heart-rate$/)?.[1])
    const old = mockDb.assessments.find((a) => a.id === id)
    if (!old) return fail(40400, '体测档案不存在')

    const heartRate = Number(params(config).heartRate)
    if (!Number.isFinite(heartRate) || heartRate < 30 || heartRate > 220) {
      return fail(40000, '心率需在 30~220 之间')
    }

    // 新版本：旧记录保留（REQ-F-052）
    const revised = buildAssessment({
      memberId: old.memberId,
      testDate: old.testDate,
      heartRate,
      objectKey: null,
      createdBy: auth.user.id
    })
    mockDb.assessments.push(revised)
    return ok(revised, '已生成新版本，旧记录保留')
  })

  mock.onGet(/\/assessments\/\d+\/history$/).reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'COACH', 'RECEPTION'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/assessments\/(\d+)\/history$/)?.[1])
    const assessment = mockDb.assessments.find((a) => a.id === id)
    if (!assessment) return fail(40400, '体测档案不存在')
    if (auth.user.role === 'MEMBER' && assessment.memberId !== auth.user.memberId) {
      return fail(40300, '无权查看他人的体测档案')
    }

    const list = mockDb.assessments
      .filter((a) => a.memberId === assessment.memberId && a.testDate === assessment.testDate)
      .sort((a, b) => a.id - b.id)
    return ok(list)
  })

  mock.onGet(/\/assessments\/\d+$/).reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'COACH', 'RECEPTION'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/assessments\/(\d+)$/)?.[1])
    const assessment = mockDb.assessments.find((a) => a.id === id)
    if (!assessment) return fail(40400, '体测档案不存在')
    if (auth.user.role === 'MEMBER' && assessment.memberId !== auth.user.memberId) {
      return fail(40300, '无权查看他人的体测档案')
    }

    return ok({
      assessment,
      attachment: assessment.objectKey
        ? {
            id: assessment.id,
            assessmentId: assessment.id,
            objectKey: assessment.objectKey,
            fileName: assessment.objectKey.split('/').pop(),
            size: null,
            contentType: null
          }
        : null
    })
  })

  mock.onGet(/\/assessments\/\d+\/attachment-url$/).reply((config) => {
    const auth = requireRole(config, ['MEMBER', 'COACH', 'RECEPTION'])
    if (auth.error) return auth.error

    const id = Number(String(config.url).match(/\/assessments\/(\d+)\/attachment-url$/)?.[1])
    const assessment = mockDb.assessments.find((a) => a.id === id)
    if (!assessment) return fail(40400, '体测档案不存在')
    if (auth.user.role === 'MEMBER' && assessment.memberId !== auth.user.memberId) {
      return fail(40300, '无权访问他人的体测附件')
    }
    if (!assessment.objectKey) return fail(40400, '该体测档案没有附件')

    return ok({
      signedUrl: `https://obs.example.com/${assessment.objectKey}?mock-sign=1`,
      fileName: assessment.objectKey.split('/').pop(),
      expiresInSeconds: 300
    })
  })
}

function buildAssessment({ memberId, testDate, heartRate, objectKey, createdBy }) {
  const limit = Number(
    mockDb.config.find((c) => c.key === 'BODYTEST.HEART_RATE_UPPER')?.value || 100
  )
  const adviceText =
    heartRate > limit
      ? '静息心率偏高，建议适当休息、补充水分，并由教练调整训练强度。本建议非诊疗意见。'
      : ''
  return {
    id: nextId(mockDb.assessments),
    memberId,
    testDate,
    heartRate,
    adviceText,
    adviceHrSnapshot: adviceText ? heartRate : null,
    objectKey,
    createdBy,
    createdAt: mockDb.now
  }
}
