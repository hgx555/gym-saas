import axios from 'axios'
import { ElMessage } from 'element-plus'

// 统一 axios 实例：所有请求都走这里，方便以后加 token、traceId
const request = axios.create({
  baseURL: '/api',
  timeout: 10000
})

request.interceptors.request.use((config) => {
  // TODO(C): 登录后把 JWT 放进来
  // config.headers.Authorization = `Bearer ${localStorage.getItem('token')}`
  return config
})

request.interceptors.response.use(
  (response) => {
    const body = response.data
    // 后端统一响应体 { code, message, data, traceId }
    if (body && typeof body.code !== 'undefined') {
      if (body.code !== 0) {
        ElMessage.error(body.message || '请求失败')
        return Promise.reject(body)
      }
      return body.data
    }
    return body
  },
  (error) => {
    const msg = error.response?.data?.message || error.message || '网络错误'
    ElMessage.error(msg)
    return Promise.reject(error)
  }
)

export default request
