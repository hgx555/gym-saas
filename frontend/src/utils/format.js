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
    FROZEN: '已冻结',
    EXPIRED: '已过期',
    USED_UP: '次数用尽',
    LOST: '已挂失',
    REFUNDED: '已退卡',
    REPLACED: '已补卡',
    CANCELLED: '已注销'
  }[status] || status || '—'
}

/** 预约状态中文名 */
export function bookingStatusLabel(status) {
  return {
    BOOKED: '待上课',
    CANCELLED: '已取消',
    COMPLETED: '已到课',
    NO_SHOW: '学员未到',
    COACH_CANCELLED: '教练原因取消',
    FORCE_CANCELLED: '不可抗力取消'
  }[status] || status || '—'
}

/** 班次到课结算状态 */
export function attendanceStatusLabel(status) {
  return {
    PENDING: '待确认',
    SETTLED: '已结算',
    COACH_ABSENT: '教练原因取消',
    FORCE_CANCELLED: '不可抗力取消',
    PENDING_REVIEW: '待前台处理',
    CANCELLED: '已取消'
  }[status] || status || '—'
}

export function attendanceStatusTagType(status) {
  return {
    PENDING: 'info',
    SETTLED: 'success',
    COACH_ABSENT: 'danger',
    FORCE_CANCELLED: 'danger',
    PENDING_REVIEW: 'warning',
    CANCELLED: 'info'
  }[status] || 'info'
}

export function bookingStatusTagType(status) {
  return {
    BOOKED: 'success',
    CANCELLED: 'info',
    COMPLETED: 'primary',
    NO_SHOW: 'warning',
    COACH_CANCELLED: 'danger',
    FORCE_CANCELLED: 'danger'
  }[status] || 'info'
}

export function freezeStatusLabel(status) {
  return {
    PENDING: '待审批',
    APPROVED: '已生效',
    REJECTED: '已拒绝',
    UNFROZEN: '已解冻'
  }[status] || status || '—'
}

export function refundStatusLabel(status) {
  return {
    PENDING: '待审批',
    APPROVED: '已批准',
    REJECTED: '已驳回'
  }[status] || status || '—'
}

export function refundTypeLabel(type) {
  return {
    BALANCE: '退余额',
    TIMES: '退次数'
  }[type] || type || '—'
}

export function leaveStatusLabel(status) {
  return {
    PENDING: '待审批',
    APPROVED: '已批准',
    REJECTED: '已驳回'
  }[status] || status || '—'
}

export function salaryStatusLabel(status) {
  return {
    DRAFT: '草稿',
    LOCKED: '已锁定'
  }[status] || status || '—'
}

export function slotStatusLabel(status) {
  return {
    OPEN: '可预约',
    CLOSED: '已关闭',
    FULL: '已约满',
    EXPIRED: '已过期'
  }[status] || status || '—'
}

export function closureStatusLabel(status) {
  return {
    ACTIVE: '生效中',
    CANCELLED: '已撤销'
  }[status] || status || '—'
}

export function consumeTypeLabel(type) {
  return {
    TIMES: '扣次',
    BALANCE: '扣余额',
    UNLIMITED: '不限次'
  }[type] || type || '—'
}

export function balanceTypeLabel(type) {
  return {
    RECHARGE: '充值',
    CONSUME: '消费',
    REFUND: '退款',
    FORFEIT: '注销作废'
  }[type] || type || '—'
}

export function clockModeLabel(mode) {
  return {
    MOCK: '模拟时间',
    REAL: '真实时间'
  }[mode] || mode || '—'
}

export function creditReasonLabel(reason) {
  return {
    BOOKING: '预约扣减 1 课时',
    CANCEL_REFUND: '取消预约退回 1 课时',
    ADMIN_GRANT: '后台发放课时',
    NO_SHOW_REFUND: '未确认上课退回 1 课时',
    PURCHASE: '购买课时',
    COACH_CANCEL_REFUND: '教练原因取消退回课时',
    FORCE_MAJEURE_REFUND: '不可抗力取消退回课时',
    ACCOUNT_CANCELLED: '账号注销作废课时'
  }[reason] || reason || '—'
}

/** 售课/充值收款方式 */
export function paymentMethodLabel(method) {
  return {
    CASH: '现金',
    WECHAT: '微信',
    ALIPAY: '支付宝',
    BANK_CARD: '银行卡',
    OTHER: '其他'
  }[method] || method || '—'
}

export function auditActionLabel(action) {
  return {
    CARD_ISSUE: '办卡',
    CHECKIN: '核销入场',
    CONFIG_UPDATE: '参数修改',
    CLOCK_SWITCH: '时间切换',
    FREEZE_APPLY: '冻结申请',
    FREEZE_APPROVE: '冻结批准',
    FREEZE_REJECT: '冻结驳回',
    FREEZE_UNFREEZE: '提前解冻',
    FREEZE_EXPIRE: '冻结申请过期',
    CARD_REFUND_APPROVE: '退卡批准',
    CARD_REFUND_REJECT: '退卡驳回',
    CARD_REPORT_LOSS: '挂失',
    CARD_REPLACE: '补卡',
    CARD_RECHARGE: '储值卡充值',
    COURSE_PURCHASE: '前台售课',
    ATTENDANCE_SETTLED: '整班上课确认',
    ATTENDANCE_COACH_ABSENT: '教练原因取消课程',
    ATTENDANCE_FORCE_CANCEL: '不可抗力取消课程',
    ACCOUNT_CANCEL: '注销账号',
    SALARY_GENERATE: '工资单生成',
    SALARY_LOCK: '工资单锁定',
    SALARY_DEDUCTION: '扣款调整',
    COACH_LEAVE_APPLY: '教练请假申请',
    COACH_LEAVE_APPROVE: '教练请假批准',
    COACH_LEAVE_REJECT: '教练请假驳回',
    STORE_CLOSURE: '停业公告发布',
    STORE_CLOSURE_CANCEL: '停业公告撤销'
  }[action] || action || '—'
}

export function auditObjectTypeLabel(type) {
  return {
    member: '会员档案',
    member_card: '会员卡',
    checkin_record: '入场流水',
    freeze_request: '冻结申请',
    card_refund: '退卡申请',
    course_purchase: '课时购买',
    salary_slip: '工资单',
    sys_config: '参数配置',
    gym_clock: '系统时钟',
    coach_leave: '教练请假',
    store_closure: '停业公告',
    booking: '预约',
    coach: '教练档案',
    coach_slot: '课程时段',
    commission: '提成',
    fitness_assessment: '体测档案'
  }[type] || type || '—'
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
