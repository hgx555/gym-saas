/**
 * Mock 数据。
 *
 * 数据口径尽量对齐 db/seed.sql：
 * - 3 种卡：期限卡 / 30 次卡 / 储值卡（1000 元，折扣 0.80，单次标价 100.00）；
 * - 2 名教练：李教练 C001（初级 80）、王教练 C002（高级 100）；
 * - 会员张三 M0001，持储值卡 MK0001，余额 1000.00；
 * - 4 条可约时段；
 * - 提成演示：销售 50.00 + 上课 360.00 = 410.00。
 *
 * 注意：
 * - mockDb 是模块级内存数据，刷新页面会重置，适合反复演示；
 * - 时间固定为 2026-12-01 09:00:00，与 seed.sql 的时段保持同一业务日；
 * - 所有金额用字符串，和真实接口“金额传字符串两位小数”的约定一致。
 */
export const mockDb = {
  now: '2026-12-01 09:00:00',

  users: [
    {
      id: 1,
      username: 'manager',
      password: '123456',
      realName: '店长',
      phone: '13800000004',
      role: 'MANAGER'
    },
    {
      id: 2,
      username: 'reception',
      password: '123456',
      realName: '前台小李',
      phone: '13800000003',
      role: 'RECEPTION'
    },
    {
      id: 3,
      username: 'coach',
      password: '123456',
      realName: '王教练',
      phone: '13800000005',
      role: 'COACH',
      coachId: 2
    },
    {
      id: 4,
      username: 'member',
      password: '123456',
      realName: '张三',
      phone: '13800000001',
      role: 'MEMBER',
      memberId: 1
    }
  ],

  cardTypes: [
    {
      id: 1,
      code: 'CARD_PERIOD_YEAR',
      name: '年卡（期限卡）',
      category: 'PERIOD',
      price: '2000.00',
      validDays: 365,
      totalTimes: null,
      discountRate: '1.00',
      singlePrice: null,
      status: 1
    },
    {
      id: 2,
      code: 'CARD_COUNT_30',
      name: '30 次卡',
      category: 'COUNT',
      price: '1500.00',
      validDays: 365,
      totalTimes: 30,
      discountRate: '1.00',
      singlePrice: null,
      status: 1
    },
    {
      id: 3,
      code: 'CARD_VALUE_1000',
      name: '储值卡（1000 元）',
      category: 'VALUE',
      price: '1000.00',
      validDays: 365,
      totalTimes: null,
      discountRate: '0.80',
      singlePrice: '100.00',
      status: 1
    }
  ],

  members: [
    { id: 1, memberNo: 'M0001', name: '张三', phone: '13800000001', gender: '男' },
    { id: 2, memberNo: 'M0002', name: '李四', phone: '13800000002', gender: '女' },
    { id: 3, memberNo: 'M0003', name: '王五', phone: '13800000003', gender: '男' }
  ],

  cards: [
    {
      id: 1,
      cardNo: 'MK0001',
      memberId: 1,
      cardTypeId: 3,
      category: 'VALUE',
      status: 'ACTIVE',
      startDate: '2026-01-01',
      expireDate: '2026-12-31',
      originalExpireDate: '2026-12-31',
      remainTimes: null,
      balance: '1000.00',
      discountRate: '0.80',
      singlePrice: '100.00'
    },
    {
      id: 2,
      cardNo: 'MK0002',
      memberId: 1,
      cardTypeId: 2,
      category: 'COUNT',
      status: 'ACTIVE',
      startDate: '2026-01-01',
      expireDate: '2026-12-31',
      originalExpireDate: '2026-12-31',
      remainTimes: 30,
      balance: null,
      discountRate: '1.00',
      singlePrice: null
    },
    {
      id: 3,
      cardNo: 'MK0003',
      memberId: 2,
      cardTypeId: 1,
      category: 'PERIOD',
      status: 'ACTIVE',
      startDate: '2026-01-01',
      expireDate: '2026-12-31',
      originalExpireDate: '2026-12-31',
      remainTimes: null,
      balance: null,
      discountRate: '1.00',
      singlePrice: null
    }
  ],

  coaches: [
    { id: 1, coachNo: 'C001', name: '李教练', level: 'JUNIOR', hourlyFee: '80.00' },
    { id: 2, coachNo: 'C002', name: '王教练', level: 'SENIOR', hourlyFee: '100.00' }
  ],

  slots: [
    {
      id: 1,
      coachId: 2,
      startAt: '2026-12-01 10:00:00',
      endAt: '2026-12-01 11:00:00',
      capacity: 1,
      booked: 0,
      status: 'OPEN'
    },
    {
      id: 2,
      coachId: 2,
      startAt: '2026-12-01 15:00:00',
      endAt: '2026-12-01 16:00:00',
      capacity: 1,
      booked: 0,
      status: 'OPEN'
    },
    {
      id: 3,
      coachId: 2,
      startAt: '2026-12-02 10:00:00',
      endAt: '2026-12-02 11:00:00',
      capacity: 1,
      booked: 0,
      status: 'OPEN'
    },
    {
      id: 4,
      coachId: 1,
      startAt: '2026-12-02 15:00:00',
      endAt: '2026-12-02 16:00:00',
      capacity: 1,
      booked: 0,
      status: 'OPEN'
    }
  ],

  bookings: [],

  // 演示用初始课时：张三有 10 节，预约扣 1，取消按规则退还
  creditLedger: [
    {
      id: 1,
      memberId: 1,
      bookingId: null,
      changeAmount: 10,
      balanceAfter: 10,
      reason: 'ADMIN_GRANT',
      remark: '演示初始课时',
      createdAt: '2026-11-30 10:00:00'
    }
  ],

  freezes: [],

  commissions: [
    {
      id: 1,
      coachId: 2,
      type: 'SALE',
      baseAmount: '1000.00',
      coefficient: '1.00',
      sessions: 0,
      amount: '50.00',
      period: '2026-12',
      bookingId: null,
      memberCardId: 1,
      source: 'HUAWEI_FUNCTIONGRAPH',
      cloudTraceId: 'mock-cloud-sale-50',
      createdAt: '2026-12-01 09:10:00'
    },
    {
      id: 2,
      coachId: 2,
      type: 'TEACHING',
      baseAmount: '100.00',
      coefficient: '1.20',
      sessions: 3,
      amount: '360.00',
      period: '2026-12',
      bookingId: null,
      memberCardId: null,
      source: 'HUAWEI_FUNCTIONGRAPH',
      cloudTraceId: 'mock-cloud-teaching-360',
      createdAt: '2026-12-01 09:20:00'
    }
  ],

  assessments: [
    {
      id: 1,
      memberId: 1,
      testDate: '2026-11-30',
      heartRate: 101,
      adviceText: '静息心率偏高，建议适当休息、补充水分，并由教练调整训练强度。本建议非诊疗意见。',
      adviceHrSnapshot: 101,
      objectKey: 'assessments/1/demo-body-test.jpg',
      createdBy: '前台小李',
      createdAt: '2026-11-30 10:00:00'
    },
    {
      id: 2,
      memberId: 1,
      testDate: '2026-11-20',
      heartRate: 90,
      adviceText: '',
      adviceHrSnapshot: null,
      objectKey: null,
      createdBy: '前台小李',
      createdAt: '2026-11-20 10:00:00'
    }
  ],

  reminders: [
    {
      id: 1,
      bizType: 'EXPIRY_15',
      memberId: 1,
      memberNo: 'M0001',
      remindDate: '2026-12-16',
      content: '会员张三的储值卡将于 2026-12-31 到期，请提醒续费。',
      handled: 0,
      cloudKey: 'reminders/2026-12-16/M0001/EXPIRY_15.json',
      createdAt: '2026-12-01 08:00:00'
    },
    {
      id: 2,
      bizType: 'INACTIVE_30',
      memberId: 2,
      memberNo: 'M0002',
      remindDate: '2026-12-01',
      content: '会员李四已连续 30 日未入场，请前台跟进。',
      handled: 0,
      cloudKey: 'reminders/2026-12-01/M0002/INACTIVE_30.json',
      createdAt: '2026-12-01 08:00:00'
    }
  ],

  config: [
    { key: 'COMMISSION.SALES_RATE', value: '0.05', remark: '销售提成比例 5%' },
    { key: 'COMMISSION.COEF.JUNIOR', value: '1.0', remark: '初级教练课时费系数' },
    { key: 'COMMISSION.COEF.SENIOR', value: '1.2', remark: '高级教练课时费系数' },
    { key: 'FREEZE.MAX_TIMES_PER_YEAR', value: '3', remark: '每年最多冻结次数' },
    { key: 'FREEZE.MIN_DAYS', value: '1', remark: '单次冻结最少天数' },
    { key: 'FREEZE.MAX_DAYS', value: '30', remark: '单次冻结最多天数' },
    { key: 'BOOKING.CANCEL_FREE_HOURS', value: '2', remark: '开课前 N 小时取消可退课时' },
    { key: 'BODYTEST.HEART_RATE_UPPER', value: '100', remark: '心率上限，超过则给建议' }
  ],

  checkins: [],

  auditLogs: [
    {
      id: 1,
      actorId: 2,
      actorName: '前台小李',
      actorRole: 'RECEPTION',
      action: 'CHECKIN',
      objectType: 'member_card',
      objectId: '1',
      beforeJson: '{"balance":"1000.00"}',
      afterJson: '{"balance":"920.00"}',
      traceId: 'mock-audit-1',
      createdAt: '2026-12-01 09:05:00'
    },
    {
      id: 2,
      actorId: 1,
      actorName: '店长',
      actorRole: 'MANAGER',
      action: 'CONFIG_UPDATE',
      objectType: 'sys_config',
      objectId: 'COMMISSION.SALES_RATE',
      beforeJson: '{"value":"0.05"}',
      afterJson: '{"value":"0.05"}',
      traceId: 'mock-audit-2',
      createdAt: '2026-12-01 09:30:00'
    }
  ]
}
