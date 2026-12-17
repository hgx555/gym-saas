import { roleLabel } from '../utils/format'

/**
 * 侧边栏菜单配置。
 *
 * 设计原则：
 * 1. 菜单只做“入口展示”，真正的权限拦截在 router.beforeEach；
 * 2. 同一路由可以出现在多个角色分组里（例如体测、提醒），由 roles 控制；
 * 3. 新增页面时，在这里加一行，再到 router/index.js 注册路由。
 */
export const MENU_GROUPS = [
  {
    title: '前台工作台',
    roles: ['RECEPTION', 'MANAGER'],
    items: [
      { path: '/desk/checkin', title: '核销入场', roles: ['RECEPTION', 'MANAGER'] },
      { path: '/desk/cards', title: '办卡', roles: ['RECEPTION', 'MANAGER'] },
  { path: '/desk/recharge', title: '储值卡充值', roles: ['RECEPTION', 'MANAGER'] },
  { path: '/desk/refund', title: '退卡退费', roles: ['MEMBER', 'RECEPTION'] },
  { path: '/desk/loss', title: '挂失补卡', roles: ['RECEPTION', 'MANAGER'] },
  { path: '/sales', title: '售课与营业记录', roles: ['RECEPTION'] },
  { path: '/attendance', title: '上课记录', roles: ['RECEPTION'] },
      // 店长的“提醒中心”放在店长工作台，避免同一菜单出现两次
      { path: '/reminders', title: '提醒中心', roles: ['RECEPTION'] }
    ]
  },
  {
    title: '教练工作台',
    roles: ['COACH'],
    items: [
      { path: '/coach/slots', title: '我的时段', roles: ['COACH'] },
      { path: '/attendance', title: '我的上课记录', roles: ['COACH'] },
      { path: '/coach/leave', title: '我的请假', roles: ['COACH'] },
      { path: '/coach/notices', title: '我的通知', roles: ['COACH'] },
  { path: '/coach/salary', title: '我的工资单', roles: ['COACH'] },
      { path: '/assessments', title: '体测档案', roles: ['COACH'] },
      { path: '/manager/commissions', title: '我的提成', roles: ['COACH'] }
    ]
  },
  {
    title: '会员中心',
    roles: ['MEMBER'],
    items: [
      { path: '/member/bookings', title: '预约课时', roles: ['MEMBER'] },
      { path: '/member/cards', title: '我的会员卡', roles: ['MEMBER'] },
      { path: '/attendance', title: '我的上课记录', roles: ['MEMBER'] },
      { path: '/member/freeze', title: '会籍冻结', roles: ['MEMBER'] },
      { path: '/member/notices', title: '我的通知', roles: ['MEMBER'] },
  { path: '/desk/refund', title: '退卡退费', roles: ['MEMBER'] },
      { path: '/assessments', title: '我的体测', roles: ['MEMBER'] },
      { path: '/reminders', title: '我的提醒', roles: ['MEMBER'] }
    ]
  },
  {
    title: '店长工作台',
    roles: ['MANAGER'],
    items: [
      { path: '/manager/dashboard', title: '经营看板', roles: ['MANAGER'] },
      { path: '/sales', title: '营业记录', roles: ['MANAGER'] },
      { path: '/attendance', title: '上课记录', roles: ['MANAGER'] },
      { path: '/manager/coaches', title: '教练管理', roles: ['MANAGER'] },
      { path: '/manager/members', title: '会员信息', roles: ['MANAGER'] },
      { path: '/manager/freeze-audit', title: '冻结审批', roles: ['MANAGER'] },
      { path: '/manager/leave-audit', title: '请假审批', roles: ['MANAGER'] },
      { path: '/manager/store-closure', title: '停业公告', roles: ['MANAGER'] },
  { path: '/manager/refund-audit', title: '退卡审批', roles: ['MANAGER'] },
  { path: '/manager/salary', title: '工资结算', roles: ['MANAGER'] },
  { path: '/manager/exports', title: '报表导出', roles: ['MANAGER'] },
      { path: '/manager/commissions', title: '工资预览', roles: ['MANAGER'] },
      { path: '/manager/config', title: '参数配置', roles: ['MANAGER'] },
      { path: '/manager/clock', title: '时间面板', roles: ['MANAGER'] },
      { path: '/reminders', title: '提醒中心', roles: ['MANAGER'] },
      { path: '/manager/audit', title: '审计日志', roles: ['MANAGER'] }
    ]
  }
]

/** 返回当前角色可见的菜单分组（空分组会被过滤掉） */
export function menusForRole(role) {
  return MENU_GROUPS
    .filter((group) => group.roles.includes(role))
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => item.roles.includes(role))
    }))
    .filter((group) => group.items.length > 0)
}

/** 页面头部展示“当前角色”，方便演示时确认登录身份 */
export function currentRoleText(role) {
  return `当前身份：${roleLabel(role)}`
}
