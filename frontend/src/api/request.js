import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearAuth, getToken } from '../utils/storage'
import { emitCardChanged } from '../utils/events'

/**
 * 统一 axios 实例。
 *
 * 所有页面都不要直接 import axios，而是 import 本目录下的业务 api 文件。
 * 这样 openapi.yaml 冻结后，字段/路径变化只需要改 api/*.js 与 mock/handlers/*.js。
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 10000
})

// 请求拦截：自动带 JWT。登录接口本身不需要 token。
request.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截：统一拆 R<T>，业务错误统一提示；40100 清登录态并回登录页。
request.interceptors.response.use(
  (response) => {
    const body = response.data

    // 文件下载等非 R 结构直接返回
    if (!body || typeof body.code === 'undefined') {
      return body
    }

    if (body.code !== 0) {
      const isLoginRequest = String(response.config?.url || '').includes('/auth/login')

      // token 失效：清掉本地登录态，回登录页。
      // 登录接口返回 40100 表示账号密码错误，不能触发跳转。
      if (body.code === 40100 && !isLoginRequest) {
        clearAuth()
        if (window.location.pathname !== '/login') {
          window.location.assign('/login')
        }
      }

      ElMessage.error(body.message || '请求失败')
      return Promise.reject(body)
    }

    // 写操作成功后广播“卡/余额/冻结可能变化”，页面可监听后立即刷新。
    // 这里按 URL 粗粒度判断，避免每个页面各自记得发事件。
    const url = String(response.config?.url || '')
    const method = String(response.config?.method || 'get').toLowerCase()
    if (method !== 'get' && /(\/cards|\/checkin|\/freezes|\/card-refunds)/.test(url)) {
      emitCardChanged({ url, method })
    }

    // 页面只拿 data，不关心 code/message/traceId 外壳。
    return body.data
  },
  (error) => {
    // 网络错误或 HTTP 状态码错误（后端业务错误目前统一走 HTTP 200 + code）
    const status = error.response?.status
    if (status === 401) {
      clearAuth()
      if (window.location.pathname !== '/login') {
        window.location.assign('/login')
      }
    }
    const msg = error.response?.data?.message || error.message || '网络错误'
    ElMessage.error(msg)
    return Promise.reject(error.response?.data || error)
  }
)

export default request
