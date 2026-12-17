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
    MEMBER_CREATE: '会员建档',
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
    SLOT_PUBLISH: '发布时段',
    SLOT_CANCEL: '撤销时段',
    BOOKING_CREATE: '预约课程',
    BOOKING_CANCEL: '取消预约',
    BODYTEST_CREATE: '录入体测',
    BODYTEST_REVISE: '修改体测心率',
    ATTENDANCE_SETTLED: '整班上课确认',
    ATTENDANCE_COACH_ABSENT: '教练原因取消课程',
    ATTENDANCE_FORCE_CANCEL: '不可抗力取消课程',
    ACCOUNT_CANCEL: '注销账号',
    COACH_LEVEL_UPDATE: '教练等级调整',
    SALARY_GENERATE: '工资单生成',
    SALARY_LOCK: '工资单锁定',
    SALARY_DEDUCTION: '扣款调整',
    COACH_LEAVE_APPLY: '教练请假申请',
    COACH_LEAVE_APPROVE: '教练请假批准',
    COACH_LEAVE_REJECT: '教练请假驳回',
    STORE_CLOSURE: '停业公告发布',
    STORE_CLOSURE_PUBLISH: '停业公告发布',
    STORE_CLOSURE_CANCEL: '停业公告撤销'
  }[action] || '其他操作'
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
  }[type] || '其他对象'
}

/** 审计详情 key=value → 中文可读摘要（保留值，翻译常见字段与枚举）。 */
export function auditDetailLabel(text) {
  if (!text) return '—'
  const keyMap = {
    memberId: '会员编号', memberNo: '会员号', cardNo: '卡号', coachId: '教练编号', slotId: '时段编号',
    bookingId: '预约编号', type: '类型', amount: '金额', before: '变更前', after: '变更后',
    period: '期间', deduction: '扣款', reason: '原因', startAt: '开始时间', endAt: '结束时间',
    range: '日期范围', closedSlots: '关闭时段', slots: '关闭时段', cancelled: '取消预约',
    cancelledBookings: '取消预约', members: '通知会员', notifiedMembers: '通知会员',
    notifiedCoaches: '通知教练', cancelledCards: '注销卡数', forfeitedCredits: '作废课时',
    attended: '到课人数', noShow: '未到人数', note: '备注', role: '角色', cards: '卡数', days: '天数',
    old: '变更前', new: '变更后', usedDays: '实际天数', refundDays: '退回天数',
    heartRate: '心率', advice: '有建议', restored: '恢复时段', skipped: '跳过',
    duplicate: '重复', duplicated: '重复', operator: '操作人', category: '卡类型', status: '状态',
    restoreSlots: '恢复时段', cancelledSlots: '关闭班次', refunded: '退课时',
    oldCardNo: '旧卡号', newCardNo: '新卡号', reasonGroup: '原因分类', source: '来源',
    lessons: '节数', unitPrice: '课时单价', created: '新建', updated: '刷新', inserted: '落库',
    payment: '收款方式', paymentMethod: '收款方式', total: '合计', active: '可用',
    cancelledCardsCount: '注销卡数', deletedAssessments: '删除体测', oldValue: '原值', newValue: '新值',
    key: '参数项', endDate: '结束日期', fromId: '原档案编号'
  }
  const configKeyMap = {
    'COMMISSION.SALES_RATE': '销售提成比例',
    'COMMISSION.COEF.JUNIOR': '初级教练提成系数',
    'COMMISSION.COEF.SENIOR': '高级教练提成系数',
    'CARD.VALUE_DISCOUNT': '储值卡消费折扣',
    'FREEZE.MAX_TIMES_PER_YEAR': '每年最多冻结次数',
    'FREEZE.MIN_DAYS': '单次冻结最少天数',
    'FREEZE.MAX_DAYS': '单次冻结最多天数',
    'BOOKING.CANCEL_FREE_HOURS': '开课前免费取消小时数',
    'ATTENDANCE.REVIEW_GRACE_MINUTES': '上课确认宽限期（分钟）',
    'REMIND.DAYS_BEFORE': '到期前提醒天数',
    'INACTIVE.DAYS': '连续未入场提醒天数',
    'BODYTEST.HEART_RATE_UPPER': '体测心率上限'
  }
  const valueMap = {
    BALANCE: '扣余额', TIMES: '扣次', UNLIMITED: '不限次', VALUE: '储值卡', COUNT: '次卡',
    PERIOD: '期限卡', MEMBER: '会员', COACH: '教练', RECEPTION: '前台', MANAGER: '店长',
    true: '是', false: '否', null: '无', MOCK: '模拟时间', REAL: '真实时间',
    PENDING: '待审批', APPROVED: '已生效', REJECTED: '已拒绝', UNFROZEN: '已解冻',
    CASH: '现金', WECHAT: '微信', ALIPAY: '支付宝', BANK_CARD: '银行卡', OTHER: '其他',
    SALARY_DEDUCTION: '工资扣款', COACH_ABSENT: '教练原因', FORCE_MAJEURE: '不可抗力'
  }
  return String(text).split(',').map((part) => {
    const idx = part.indexOf('=')
    if (idx < 0) return part.trim()
    const key = part.slice(0, idx).trim()
    const rawVal = part.slice(idx + 1).trim()
    const label = keyMap[key] || key
    let val = valueMap[rawVal] || rawVal
    if (key === 'key' && configKeyMap[rawVal]) {
      val = configKeyMap[rawVal]
    } else if (!valueMap[rawVal]) {
      val = val.replace(/\bMOCK\b/g, '模拟时间').replace(/\bREAL\b/g, '真实时间')
    }
    return `${label}=${val}`
  }).join('，')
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
