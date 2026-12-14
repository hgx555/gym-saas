import { defineStore } from 'pinia'
import { login as loginApi, me as meApi, register as registerApi } from '../api/auth'
import {
  clearAuth,
  getStoredUser,
  getToken,
  setStoredUser,
  setToken
} from '../utils/storage'
import { homePath } from '../utils/format'

/**
 * 当前登录用户。
 *
 * 约定：
 * - token 与 user 同时落 localStorage，刷新页面不掉登录；
 * - user 可能为空但 token 存在（例如换浏览器后只保留了 token），
 *   路由守卫会调用 fetchMe() 补拉；
 * - 退出登录时两样一起清。
 */
export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    user: getStoredUser(),
    loading: false
  }),

  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    role: (state) => state.user?.role || '',
    displayName: (state) => state.user?.realName || state.user?.username || '',
    homePath: (state) => homePath(state.user?.role)
  },

  actions: {
    /** 登录成功后保存 token 与用户信息 */
    async login(form) {
      this.loading = true
      try {
        const data = await loginApi(form)
        this.token = data.token
        this.user = data.user
        setToken(data.token)
        setStoredUser(data.user)
        return data
      } finally {
        this.loading = false
      }
    },

    /** 会员自助注册成功后直接进入登录态 */
    async register(form) {
      this.loading = true
      try {
        const data = await registerApi(form)
        this.token = data.token
        this.user = data.user
        setToken(data.token)
        setStoredUser(data.user)
        return data
      } finally {
        this.loading = false
      }
    },

    /** 修改用户名后同步本地缓存 */
    updateUser(patch) {
      this.user = { ...(this.user || {}), ...(patch || {}) }
      setStoredUser(this.user)
    },

    /** 页面刷新后补拉当前用户；失败交给调用方处理 */
    async fetchMe() {
      if (!this.token) return null
      const data = await meApi()
      this.user = data
      setStoredUser(data)
      return data
    },

    logout() {
      this.token = ''
      this.user = null
      clearAuth()
    }
  }
})
