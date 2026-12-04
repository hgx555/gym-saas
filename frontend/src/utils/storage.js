/**
 * 本地登录态存储。
 *
 * 说明：
 * - 只存 token 与当前用户信息，不存密码；
 * - key 统一放在这里，避免 request.js 与 Pinia store 各写一套字符串。
 */
const TOKEN_KEY = 'gym-saas-token'
const USER_KEY = 'gym-saas-user'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token)
  } else {
    localStorage.removeItem(TOKEN_KEY)
  }
}

export function getStoredUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch (e) {
    // 本地数据损坏时直接当作未登录，避免页面白屏
    return null
  }
}

export function setStoredUser(user) {
  if (user) {
    localStorage.setItem(USER_KEY, JSON.stringify(user))
  } else {
    localStorage.removeItem(USER_KEY)
  }
}

export function clearAuth() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}
