import MockAdapter from 'axios-mock-adapter'
import request from '../api/request'
import { USE_MOCK } from '../config/env'
import { registerAuthMocks } from './handlers/auth'
import { registerSystemMocks } from './handlers/system'
import { registerMemberMocks } from './handlers/member'
import { registerMemberCardMocks } from './handlers/memberCard'
import { registerBookingMocks } from './handlers/booking'
import { registerFreezeMocks } from './handlers/freeze'
import { registerCommissionMocks } from './handlers/commission'
import { registerAssessmentMocks } from './handlers/assessment'
import { registerReminderMocks } from './handlers/reminder'
import { registerConfigMocks } from './handlers/config'
import { registerAuditMocks } from './handlers/audit'

/**
 * 前端 Mock 总入口。
 *
 * 开关：frontend/.env.development 的 VITE_USE_MOCK
 * - true ：所有接口走浏览器内存 mock，不依赖后端；
 * - false：走 Vite 代理到 http://localhost:8080，进入真实联调。
 *
 * 约定：mock 的路径与字段是“暂定契约”，openapi.yaml 冻结后只改
 * api/*.js 与 mock/handlers/*.js，页面不用动。
 */
export function setupMock() {
  if (!USE_MOCK) {
    return null
  }

  const mock = new MockAdapter(request, {
    delayResponse: 200,
    // 未匹配到的请求放行到 Vite 代理，方便发现“页面调了但 mock 没写”的接口
    onNoMatch: 'passthrough'
  })

  registerAuthMocks(mock)
  registerSystemMocks(mock)
  registerMemberMocks(mock)
  registerMemberCardMocks(mock)
  registerBookingMocks(mock)
  registerFreezeMocks(mock)
  registerCommissionMocks(mock)
  registerAssessmentMocks(mock)
  registerReminderMocks(mock)
  registerConfigMocks(mock)
  registerAuditMocks(mock)

  // 方便在浏览器控制台调试：window.__gymMock.history 可看请求记录
  if (typeof window !== 'undefined') {
    window.__gymMock = mock
  }
  console.info('[gym-mock] 前端 Mock 已启用：演示账号密码均为 123456')

  return mock
}
