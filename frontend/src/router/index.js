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
        path: 'desk/recharge',
        name: 'desk-recharge',
        component: () => import('../views/desk/RechargeView.vue'),
        meta: { title: '储值卡充值', roles: ['RECEPTION', 'MANAGER'] }
      },
      {
        path: 'desk/refund',
        name: 'desk-refund',
        component: () => import('../views/desk/RefundApplyView.vue'),
        meta: { title: '退卡退费', roles: ['MEMBER', 'RECEPTION'] }
      },
      {
        path: 'desk/loss',
        name: 'desk-loss',
        component: () => import('../views/desk/CardLossView.vue'),
        meta: { title: '挂失补卡', roles: ['RECEPTION', 'MANAGER'] }
      },
      {
        path: 'sales',
        name: 'sales-records',
        component: () => import('../views/SalesRecordsView.vue'),
        meta: { title: '营业记录', roles: ['RECEPTION', 'MANAGER'] }
      },
      {
        path: 'attendance',
        name: 'attendance-records',
        component: () => import('../views/AttendanceRecordsView.vue'),
        meta: { title: '上课记录', roles: ['MEMBER', 'COACH', 'RECEPTION', 'MANAGER'] }
      },
      {
        path: 'manager/refund-audit',
        name: 'manager-refund-audit',
        component: () => import('../views/manager/RefundAuditView.vue'),
        meta: { title: '退卡审批', roles: ['MANAGER'] }
      },
      {
        path: 'manager/salary',
        name: 'manager-salary',
        component: () => import('../views/manager/SalaryView.vue'),
        meta: { title: '工资结算', roles: ['MANAGER'] }
      },
      {
        path: 'manager/exports',
        name: 'manager-exports',
        component: () => import('../views/manager/ExportCenterView.vue'),
        meta: { title: '报表导出', roles: ['MANAGER'] }
      },
      {
        path: 'coach/salary',
        name: 'coach-salary',
        component: () => import('../views/coach/MySalaryView.vue'),
        meta: { title: '我的工资单', roles: ['COACH'] }
      },
      {
        path: 'coach/slots',
        name: 'coach-slots',
        component: () => import('../views/coach/SlotManageView.vue'),
        meta: { title: '我的时段', roles: ['COACH'] }
      },
      {
        path: 'coach/leave',
        name: 'coach-leave',
        component: () => import('../views/coach/LeaveView.vue'),
        meta: { title: '我的请假', roles: ['COACH'] }
      },
      {
        path: 'coach/notices',
        name: 'coach-notices',
        component: () => import('../views/coach/CoachNoticeView.vue'),
        meta: { title: '我的通知', roles: ['COACH'] }
      },
      {
        path: 'manager/store-closure',
        name: 'manager-store-closure',
        component: () => import('../views/manager/StoreClosureView.vue'),
        meta: { title: '停业公告', roles: ['MANAGER'] }
      },
      {
        path: 'member/notices',
        name: 'member-notices',
        component: () => import('../views/member/NoticeView.vue'),
        meta: { title: '我的通知', roles: ['MEMBER'] }
      },
      {
        path: 'manager/leave-audit',
        name: 'manager-leave-audit',
        component: () => import('../views/manager/LeaveAuditView.vue'),
        meta: { title: '请假审批', roles: ['MANAGER'] }
      },
      {
        path: 'member/bookings',
        name: 'member-bookings',
        component: () => import('../views/member/BookingView.vue'),
        meta: { title: '预约课时', roles: ['MEMBER'] }
      },
      {
        path: 'member/cards',
        name: 'member-cards',
        component: () => import('../views/member/MyCardsView.vue'),
        meta: { title: '我的会员卡', roles: ['MEMBER'] }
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
        path: 'manager/coaches',
        name: 'manager-coaches',
        component: () => import('../views/manager/CoachManageView.vue'),
        meta: { title: '教练管理', roles: ['MANAGER'] }
      },
      {
        path: 'manager/members',
        name: 'manager-members',
        component: () => import('../views/manager/MemberManageView.vue'),
        meta: { title: '会员信息', roles: ['MANAGER'] }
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
