/**
 * 页面通用格式化工具。
 *
 * 约定（与 02-需求规格文档一致）：
 * - 金额统一两位小数；
 * - 日期 YYYY-MM-DD；
 * - 日期时间 YYYY-MM-DD HH:mm:ss；
 * - 角色固定四种。
 */
export const ROLE_LABELS = {
  MEMBER: '会员',
  COACH: '教练',
  RECEPTION: '前台',
  MANAGER: '店长'
}

export function roleLabel(role) {
  return ROLE_LABELS[role] || role || '未知'
}

export function roleTagType(role) {
  return {
    MEMBER: 'success',
    COACH: 'warning',
    RECEPTION: 'primary',
    MANAGER: 'danger'
  }[role] || 'info'
}

/** 登录后进入的角色首页 */
export function homePath(role) {
  return {
    MEMBER: '/member/bookings',
    COACH: '/coach/slots',
    RECEPTION: '/desk/checkin',
    MANAGER: '/manager/commissions'
  }[role] || '/login'
}

/** 金额展示：null/空值显示破折号，其余固定两位小数 */
export function formatMoney(value) {
  if (value === null || value === undefined || value === '') return '—'
  const n = Number(value)
  return Number.isFinite(n) ? n.toFixed(2) : String(value)
}

export function formatDateTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 19)
}

export function formatDate(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 10)
}

/** 卡类型 / 卡分类中文名 */
export function cardCategoryLabel(category) {
  return {
    PERIOD: '期限卡',
    COUNT: '次卡',
    VALUE: '储值卡'
  }[category] || category || '—'
}

/** 卡状态中文名 */
export function cardStatusLabel(status) {
  return {
    ACTIVE: '正常',
    FROZEN: '冻结中',
    EXPIRED: '已过期',
    USED_UP: '次数用尽'
  }[status] || status || '—'
}

/** 预约状态中文名 */
export function bookingStatusLabel(status) {
  return {
    BOOKED: '已预约',
    CANCELLED: '已取消',
    COMPLETED: '已完成',
    NO_SHOW: '未到场'
  }[status] || status || '—'
}

/** 提醒类型中文名 */
export function reminderTypeLabel(type) {
  return {
    EXPIRY_15: '到期前 15 天',
    EXPIRY_7: '到期前 7 天',
    INACTIVE_30: '连续 30 天未入场'
  }[type] || type || '—'
}

/** 提成类型中文名 */
export function commissionTypeLabel(type) {
  return {
    SALE: '销售提成',
    TEACHING: '上课提成'
  }[type] || type || '—'
}
