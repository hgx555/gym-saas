import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../stores/user'

/**
 * 路由与权限。
 *
 * 权限分两层：
 * 1. 这里按 meta.roles 做“页面级”拦截；
 * 2. 后端接口仍必须用 @RequireRole + 资源归属校验，
 *    前端隐藏菜单/按钮只作辅助，不能当安全边界。
 */
const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('../layouts/MainLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      // 登录后按角色跳到各自首页
      {
        path: '',
        name: 'home',
        component: () => import('../views/HomeRedirect.vue'),
        meta: { title: '首页' }
      },
      {
        path: 'desk/checkin',
        name: 'desk-checkin',
        component: () => import('../views/desk/CheckinView.vue'),
        meta: { title: '核销入场', roles: ['RECEPTION', 'MANAGER'] }
      },
      {
        path: 'desk/cards',
        name: 'desk-cards',
        component: () => import('../views/desk/CardCreateView.vue'),
        meta: { title: '办卡', roles: ['RECEPTION', 'MANAGER'] }
      },
      {
        path: 'coach/slots',
        name: 'coach-slots',
        component: () => import('../views/coach/SlotManageView.vue'),
        meta: { title: '我的时段', roles: ['COACH'] }
      },
      {
        path: 'member/bookings',
        name: 'member-bookings',
        component: () => import('../views/member/BookingView.vue'),
        meta: { title: '预约课时', roles: ['MEMBER'] }
      },
      {
        path: 'member/freeze',
        name: 'member-freeze',
        component: () => import('../views/member/FreezeView.vue'),
        meta: { title: '会籍冻结', roles: ['MEMBER'] }
      },
      {
        path: 'assessments',
        name: 'assessments',
        component: () => import('../views/AssessmentView.vue'),
        meta: { title: '体测档案', roles: ['MEMBER', 'COACH', 'RECEPTION'] }
      },
      {
        path: 'manager/dashboard',
        name: 'manager-dashboard',
        component: () => import('../views/manager/DashboardView.vue'),
        meta: { title: '经营看板', roles: ['MANAGER'] }
      },
      {
        path: 'manager/freeze-audit',
        name: 'manager-freeze-audit',
        component: () => import('../views/manager/FreezeAuditView.vue'),
        meta: { title: '冻结审批', roles: ['MANAGER'] }
      },
      {
        path: 'manager/commissions',
        name: 'manager-commissions',
        component: () => import('../views/manager/CommissionView.vue'),
        meta: { title: '提成与工资预览', roles: ['MANAGER', 'COACH'] }
      },
      {
        path: 'manager/config',
        name: 'manager-config',
        component: () => import('../views/manager/ConfigView.vue'),
        meta: { title: '参数配置', roles: ['MANAGER'] }
      },
      {
        path: 'manager/clock',
        name: 'manager-clock',
        component: () => import('../views/manager/ClockView.vue'),
        meta: { title: '时间面板', roles: ['MANAGER'] }
      },
      {
        path: 'reminders',
        name: 'reminders',
        component: () => import('../views/ReminderView.vue'),
        meta: { title: '提醒中心', roles: ['RECEPTION', 'MEMBER', 'MANAGER'] }
      },
      {
        path: 'manager/audit',
        name: 'manager-audit',
        component: () => import('../views/manager/AuditLogView.vue'),
        meta: { title: '审计日志', roles: ['MANAGER'] }
      }
    ]
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('../views/ForbiddenView.vue'),
    meta: { title: '无操作权限' }
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('../views/NotFoundView.vue'),
    meta: { title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior() {
    return { top: 0 }
  }
})

router.beforeEach(async (to) => {
  document.title = to.meta.title
    ? `${to.meta.title} · 健身房 SaaS 管理系统`
    : '健身房 SaaS 管理系统'

  const userStore = useUserStore()

  // 公开页：已登录访问登录页时，直接送回角色首页
  if (to.meta.public) {
    if (to.name === 'login' && userStore.isLoggedIn) {
      if (!userStore.user) {
        try {
          await userStore.fetchMe()
        } catch (e) {
          userStore.logout()
          return true
        }
      }
      return userStore.homePath
    }
    return true
  }

  // 未登录：统一去登录页，并记录原目标
  if (!userStore.isLoggedIn) {
    return {
      name: 'login',
      query: { redirect: to.fullPath }
    }
  }

  // 有 token 但没有用户信息：补拉一次
  if (!userStore.user) {
    try {
      await userStore.fetchMe()
    } catch (e) {
      userStore.logout()
      return {
        name: 'login',
        query: { redirect: to.fullPath }
      }
    }
  }

  // 页面级角色校验
  const roles = to.meta.roles
  if (Array.isArray(roles) && roles.length > 0 && !roles.includes(userStore.role)) {
    return { name: 'forbidden' }
  }

  return true
})

export default router
