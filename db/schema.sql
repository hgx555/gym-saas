-- ============================================================
-- 健身房 SaaS 管理系统 —— 数据库结构（MySQL 8.0）
-- 字符集统一 utf8mb4；金额统一 DECIMAL(10,2)；时间统一 DATETIME
--
-- 执行：mysql -uroot -p < db/schema.sql
--
-- 说明：本文件覆盖基础功能、拔尖功能与扩展功能所需表（27 张）。
--      体测档案 / 附件 等拔尖功能表，待《概要设计》评审后追加。
-- ============================================================

CREATE DATABASE IF NOT EXISTS gym
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE gym;

-- ------------------------------------------------------------
-- 1. 门店（单店系统，仅一行，保留是为了后续扩展与报表）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS store (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  name        VARCHAR(100) NOT NULL,
  address     VARCHAR(200) DEFAULT NULL,
  phone       VARCHAR(30)  DEFAULT NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店';

-- ------------------------------------------------------------
-- 2. 系统用户与角色（会员/教练同时也有 business 表，这里只存登录态）
--    role: MEMBER 会员 | COACH 教练 | RECEPTION 前台 | MANAGER 店长
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  username      VARCHAR(50)  NOT NULL,
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希，严禁明文',
  real_name     VARCHAR(50)  NOT NULL,
  phone         VARCHAR(30)  DEFAULT NULL,
  role          VARCHAR(20)  NOT NULL COMMENT 'MEMBER/COACH/RECEPTION/MANAGER',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
  deleted       TINYINT      NOT NULL DEFAULT 0,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username),
  KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录用户';

-- ------------------------------------------------------------
-- 3. 业务参数配置（折扣、提成比例、系数、心率上限等，店长可改的部分放这里）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_config (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  config_key   VARCHAR(80)  NOT NULL,
  config_value VARCHAR(200) NOT NULL,
  remark       VARCHAR(200) DEFAULT NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_config_key (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务参数';

-- ------------------------------------------------------------
-- 4. 卡类型（三种：期限卡 / 次卡 / 储值卡）
--    category: PERIOD 期限卡 | COUNT 次卡 | VALUE 储值卡
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS card_type (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  code          VARCHAR(30)   NOT NULL,
  name          VARCHAR(50)   NOT NULL,
  category      VARCHAR(20)   NOT NULL COMMENT 'PERIOD/COUNT/VALUE',
  price         DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '办卡/充值金额',
  valid_days    INT           DEFAULT NULL COMMENT '期限卡：有效天数',
  total_times   INT           DEFAULT NULL COMMENT '次卡：总次数',
  discount_rate DECIMAL(4,2)  NOT NULL DEFAULT 1.00 COMMENT '折扣，0.8 表示八折',
  single_price  DECIMAL(10,2) DEFAULT NULL COMMENT '储值卡：单次入场标价',
  status        TINYINT       NOT NULL DEFAULT 1,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_card_type_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='卡类型';

-- ------------------------------------------------------------
-- 5. 会员
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS member (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  member_no  VARCHAR(30) NOT NULL COMMENT '会员号',
  user_id    BIGINT      DEFAULT NULL COMMENT '关联登录用户 sys_user.id；会员角色据此定位本人档案',
  name       VARCHAR(50) NOT NULL,
  phone      VARCHAR(30) DEFAULT NULL,
  gender     VARCHAR(10) DEFAULT NULL,
  birthday   DATE        DEFAULT NULL,
  remark     VARCHAR(200) DEFAULT NULL,
  cancelled_at DATETIME  DEFAULT NULL COMMENT '账号注销时间；非空表示资料已匿名化，历史记录保留',
  deleted    TINYINT     NOT NULL DEFAULT 0,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_member_no (member_no),
  UNIQUE KEY uk_member_user (user_id),
  KEY idx_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员';

-- ------------------------------------------------------------
-- 6. 会员卡（折扣在办卡时从 card_type 快照，之后改配置不影响老卡）
--    status: ACTIVE 正常 | FROZEN 冻结中 | EXPIRED 已过期 | USED_UP 次数用尽 | CANCELLED 已注销
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS member_card (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  card_no             VARCHAR(30)   NOT NULL,
  member_id           BIGINT        NOT NULL,
  card_type_id        BIGINT        NOT NULL,
  category            VARCHAR(20)   NOT NULL COMMENT '冗余卡类型，便于查询',
  status              VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
  start_date          DATE          NOT NULL,
  expire_date         DATE          NOT NULL COMMENT '到期日（冻结会自动顺延）',
  original_expire_date DATE         DEFAULT NULL COMMENT '首次办卡到期日，用于演示顺延',
  remain_times        INT           DEFAULT NULL COMMENT '次卡剩余次数',
  balance             DECIMAL(10,2) DEFAULT NULL COMMENT '储值卡余额',
  discount_rate       DECIMAL(4,2)  NOT NULL DEFAULT 1.00 COMMENT '办卡时快照的折扣',
  single_price        DECIMAL(10,2) DEFAULT NULL COMMENT '办卡时快照的单次标价',
  sale_amount         DECIMAL(10,2) DEFAULT NULL COMMENT '办卡时成交金额快照（补卡/历史卡为空，不计营业额）',
  version             INT           NOT NULL DEFAULT 0 COMMENT '乐观锁',
  deleted             TINYINT       NOT NULL DEFAULT 0,
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_card_no (card_no),
  KEY idx_member (member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员卡';

-- ------------------------------------------------------------
-- 7. 入场核销记录
--    consume_type: TIMES 扣次 | BALANCE 扣余额 | UNLIMITED 期限卡不限次
--    idempotency_key 唯一索引 === 同一次入场要么成功要么全不变（防重复提交）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS checkin_record (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  member_id       BIGINT        NOT NULL,
  member_card_id  BIGINT        NOT NULL,
  checkin_at      DATETIME      NOT NULL COMMENT '业务时间（走模拟时钟）',
  consume_type    VARCHAR(20)   NOT NULL,
  consume_amount  DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '扣款金额，扣次为 0',
  times_before    INT           DEFAULT NULL,
  times_after     INT           DEFAULT NULL,
  balance_before  DECIMAL(10,2) DEFAULT NULL,
  balance_after   DECIMAL(10,2) DEFAULT NULL,
  operator_id     BIGINT        DEFAULT NULL COMMENT '前台用户 id',
  idempotency_key VARCHAR(64)   NOT NULL,
  created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_checkin_idem (idempotency_key),
  KEY idx_member_time (member_id, checkin_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='入场核销';

-- ------------------------------------------------------------
-- 8. 教练
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS coach (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  user_id     BIGINT        DEFAULT NULL,
  coach_no    VARCHAR(30)   NOT NULL,
  name        VARCHAR(50)   NOT NULL,
  level       VARCHAR(20)   NOT NULL COMMENT 'JUNIOR 初级 / SENIOR 高级',
  hourly_fee  DECIMAL(10,2) NOT NULL COMMENT '课时费',
  phone       VARCHAR(30)   DEFAULT NULL,
  cancelled_at DATETIME     DEFAULT NULL COMMENT '账号注销时间；非空表示资料已匿名化，历史记录保留',
  deleted     TINYINT       NOT NULL DEFAULT 0,
  created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_coach_no (coach_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教练';

-- ------------------------------------------------------------
-- 9. 教练可约时段
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS coach_slot (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  coach_id   BIGINT      NOT NULL,
  start_at   DATETIME    NOT NULL,
  end_at     DATETIME    NOT NULL,
  capacity   INT         NOT NULL DEFAULT 1,
  booked     INT         NOT NULL DEFAULT 0,
  status     VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED/FULL',
  attendance_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SETTLED/COACH_ABSENT/FORCE_CANCELLED/PENDING_REVIEW/CANCELLED',
  attendance_settled_at DATETIME DEFAULT NULL,
  attendance_settled_by BIGINT DEFAULT NULL COMMENT '确认人 sys_user.id',
  attendance_note VARCHAR(200) DEFAULT NULL,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_coach_start (coach_id, start_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可约时段';

-- ------------------------------------------------------------
-- 10. 私教预约
--     uk_slot_member 防止同一时段重复预约
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS booking (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  booking_no    VARCHAR(30) NOT NULL,
  member_id     BIGINT      NOT NULL,
  coach_id      BIGINT      NOT NULL,
  slot_id       BIGINT      NOT NULL,
  status        VARCHAR(20) NOT NULL DEFAULT 'BOOKED' COMMENT 'BOOKED/CANCELLED/COMPLETED/NO_SHOW/COACH_CANCELLED/FORCE_CANCELLED',
  class_start_at DATETIME   NOT NULL COMMENT '开课时间，用于判断 2 小时取消规则',
  credits_used  INT         NOT NULL DEFAULT 1,
  booked_at     DATETIME    NOT NULL,
  cancelled_at  DATETIME    DEFAULT NULL,
  cancel_note   VARCHAR(200) DEFAULT NULL,
  refunded      TINYINT     NOT NULL DEFAULT 0 COMMENT '异常取消/未到结算时是否已退课时',
  settled_at    DATETIME    DEFAULT NULL COMMENT '班次结算时该学员状态的确认时间',
  settle_note   VARCHAR(200) DEFAULT NULL,
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_booking_no (booking_no),
  -- 注意：这里不能对 (slot_id, member_id) 建**唯一**索引。MySQL 唯一索引不区分状态，
  -- 取消后的记录仍占用唯一键，会导致“取消后无法再次预约同一时段”。
  -- 防重复预约改为：应用层按 status IN (BOOKED, COMPLETED) 判定 + 时段行的 booked 乐观更新串行化。
  KEY idx_slot_member (slot_id, member_id),
  KEY idx_member_status (member_id, status),
  -- 爽约结算每 10 分钟扫 status='BOOKED' AND class_start_at < now
  KEY idx_status_start (status, class_start_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私教预约';

-- ------------------------------------------------------------
-- 11. 课时流水（只增不改，用来证明"课时只能随预约和按规定取消变化"）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS course_credit_ledger (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  member_id     BIGINT      NOT NULL,
  booking_id    BIGINT      DEFAULT NULL,
  change_amount INT         NOT NULL COMMENT '正数退回，负数消耗',
  balance_after INT         NOT NULL,
  reason        VARCHAR(30) NOT NULL COMMENT 'BOOKING/CANCEL_REFUND/ADMIN_GRANT/PURCHASE/NO_SHOW_REFUND/COACH_CANCEL_REFUND/FORCE_MAJEURE_REFUND/ACCOUNT_CANCELLED',
  remark        VARCHAR(200) DEFAULT NULL,
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_member (member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课时流水';

-- ------------------------------------------------------------
-- 12. 冻结申请
--     status: PENDING 待审 | APPROVED 已生效 | REJECTED 被拒
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS freeze_request (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  member_card_id BIGINT      NOT NULL,
  member_id      BIGINT      NOT NULL,
  start_date     DATE        NOT NULL,
  end_date       DATE        NOT NULL,
  days           INT         NOT NULL COMMENT '实际冻结天数，到期日按此顺延',
  status         VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  reason         VARCHAR(200) DEFAULT NULL,
  reject_reason  VARCHAR(200) DEFAULT NULL COMMENT '第4次申请被拒时记录原因',
  applied_at     DATETIME    NOT NULL,
  approved_by    BIGINT      DEFAULT NULL,
  approved_at    DATETIME    DEFAULT NULL,
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_card_date (member_card_id, start_date, end_date),
  KEY idx_member (member_id),
  -- 预约时按「会员 + 已批准 + 区间」判定是否在冻结期内
  KEY idx_member_status_start (member_id, status, start_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='冻结申请';

-- ------------------------------------------------------------
-- 13. 提成（只增不改；需求规定"不得直接修改某一笔已经算出的提成"）
--     type: SALE 销售提成 | TEACHING 上课提成
--     cloud_trace_id 证明这笔钱是华为云函数算出来的
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS commission (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  coach_id       BIGINT        DEFAULT NULL COMMENT '销售提成为空',
  type           VARCHAR(20)   NOT NULL COMMENT 'SALE/TEACHING',
  base_amount    DECIMAL(10,2) NOT NULL COMMENT '售卡金额 或 课时费',
  coefficient    DECIMAL(4,2)  NOT NULL DEFAULT 1.00,
  sessions       INT           NOT NULL DEFAULT 0,
  amount         DECIMAL(10,2) NOT NULL COMMENT '算出的提成',
  period         VARCHAR(20)   NOT NULL COMMENT '归属月份 yyyy-MM',
  booking_id     BIGINT        DEFAULT NULL,
  slot_id        BIGINT        DEFAULT NULL COMMENT '上课提成按班次记一次；销售提成为空',
  member_card_id BIGINT        DEFAULT NULL,
  source         VARCHAR(30)   NOT NULL DEFAULT 'HUAWEI_FUNCTIONGRAPH',
  cloud_trace_id VARCHAR(64)   DEFAULT NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_coach_period (coach_id, period, type),
  UNIQUE KEY uk_teaching_slot (slot_id, type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提成（追加式）';

-- ------------------------------------------------------------
-- 14. 提醒（云端生成，同步落库；唯一索引保证重复触发不新增）
--     biz_type: EXPIRY_15 到期前15日 | EXPIRY_7 到期前7日 | INACTIVE_30 连续30日未入场
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_reminder (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  biz_type    VARCHAR(30) NOT NULL,
  member_id   BIGINT      NOT NULL,
  member_no   VARCHAR(30) NOT NULL,
  remind_date DATE        NOT NULL,
  content     VARCHAR(300) DEFAULT NULL,
  handled     TINYINT     NOT NULL DEFAULT 0,
  handle_by   BIGINT      DEFAULT NULL,
  handle_at   DATETIME    DEFAULT NULL,
  cloud_key   VARCHAR(200) DEFAULT NULL COMMENT 'OBS 对象键，作为幂等键',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_reminder (biz_type, member_no, remind_date),
  KEY idx_date (remind_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务提醒';

-- ------------------------------------------------------------
-- 15~17. 拔尖功能：体测档案 / 附件 / 审计日志（UNIT-13，概设评审后追加）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS fitness_assessment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  test_date DATE NOT NULL,
  heart_rate INT NOT NULL COMMENT '30~220',
  advice_text VARCHAR(500) DEFAULT NULL COMMENT '生成建议时的建议文本（可空）',
  advice_hr_snapshot INT DEFAULT NULL COMMENT '生成建议时的心率快照，用于历史标注',
  object_key VARCHAR(300) DEFAULT NULL COMMENT '附件对象键（可空）',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_member_date (member_id, test_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='体测档案';

CREATE TABLE IF NOT EXISTS assessment_attachment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  assessment_id BIGINT NOT NULL,
  object_key VARCHAR(300) NOT NULL,
  file_name VARCHAR(200) DEFAULT NULL,
  size BIGINT DEFAULT NULL,
  content_type VARCHAR(100) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_object_key (object_key),
  KEY idx_assessment (assessment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='体测附件';

CREATE TABLE IF NOT EXISTS sys_audit_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  actor_id BIGINT DEFAULT NULL,
  actor_role VARCHAR(20) DEFAULT NULL,
  action VARCHAR(50) NOT NULL,
  object_type VARCHAR(50) DEFAULT NULL,
  object_id BIGINT DEFAULT NULL,
  before_json TEXT,
  after_json TEXT,
  trace_id VARCHAR(64) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_object (object_type, object_id),
  KEY idx_actor (actor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='审计日志';

-- ------------------------------------------------------------
-- 18~19. 教练请假 / 会员通知（教练请假功能，v0.5 追加）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS coach_leave (
  id BIGINT NOT NULL AUTO_INCREMENT,
  coach_id BIGINT NOT NULL,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  reason VARCHAR(200) DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  applied_at DATETIME NOT NULL,
  approved_by BIGINT DEFAULT NULL,
  approved_at DATETIME DEFAULT NULL,
  reject_reason VARCHAR(200) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_coach_date (coach_id, start_date, end_date),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教练请假';

CREATE TABLE IF NOT EXISTS member_notice (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  type VARCHAR(30) NOT NULL COMMENT 'COACH_LEAVE 等',
  title VARCHAR(100) NOT NULL,
  content VARCHAR(500) DEFAULT NULL,
  related_id BIGINT DEFAULT NULL,
  is_read TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_member_read (member_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员通知';

-- ------------------------------------------------------------
-- 20~21. 门店停业 / 教练通知（停业公告功能，v0.5 追加）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS store_closure (
  id BIGINT NOT NULL AUTO_INCREMENT,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  reason VARCHAR(200) DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/CANCELLED',
  created_by BIGINT DEFAULT NULL,
  cancelled_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_range (start_date, end_date),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店停业公告';

CREATE TABLE IF NOT EXISTS coach_notice (
  id BIGINT NOT NULL AUTO_INCREMENT,
  coach_id BIGINT NOT NULL,
  type VARCHAR(30) NOT NULL COMMENT 'STORE_CLOSURE 等',
  title VARCHAR(100) NOT NULL,
  content VARCHAR(500) DEFAULT NULL,
  related_id BIGINT DEFAULT NULL,
  is_read TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_coach_read (coach_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教练通知';

-- 22. 停业关闭的时段（撤销时恢复用）
CREATE TABLE IF NOT EXISTS store_closure_slot (
  id BIGINT NOT NULL AUTO_INCREMENT,
  closure_id BIGINT NOT NULL,
  slot_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_closure_slot (closure_id, slot_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='停业关闭了哪些时段（用于撤销时恢复）';

-- 23. 储值卡余额流水（充值/消费）
CREATE TABLE IF NOT EXISTS balance_ledger (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_card_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  change_amount DECIMAL(10,2) NOT NULL COMMENT '正数=充值，负数=消费',
  balance_before DECIMAL(10,2) NOT NULL,
  balance_after DECIMAL(10,2) NOT NULL,
  type VARCHAR(20) NOT NULL COMMENT 'RECHARGE/CONSUME/REFUND/FORFEIT',
  operator_id BIGINT DEFAULT NULL,
  remark VARCHAR(200) DEFAULT NULL,
  idempotency_key VARCHAR(80) DEFAULT NULL COMMENT '充值幂等键',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_idem (idempotency_key),
  KEY idx_card_time (member_card_id, created_at),
  KEY idx_member_time (member_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='储值卡余额流水';

-- 24~26. 退卡/挂失补卡/工资单（财务闭环，v0.7 追加）
CREATE TABLE IF NOT EXISTS card_refund (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_card_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  type VARCHAR(20) NOT NULL COMMENT 'BALANCE/TIMES',
  refund_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  remain_times INT DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  reason VARCHAR(200) DEFAULT NULL,
  applied_at DATETIME NOT NULL,
  approved_by BIGINT DEFAULT NULL,
  approved_at DATETIME DEFAULT NULL,
  reject_reason VARCHAR(200) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_card (member_card_id),
  KEY idx_status (status),
  KEY idx_member (member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退卡/退费申请';

CREATE TABLE IF NOT EXISTS card_replacement (
  id BIGINT NOT NULL AUTO_INCREMENT,
  old_card_id BIGINT NOT NULL,
  new_card_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  reason VARCHAR(200) DEFAULT NULL,
  operator_id BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_old (old_card_id),
  KEY idx_new (new_card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='挂失补卡记录';

CREATE TABLE IF NOT EXISTS salary_slip (
  id BIGINT NOT NULL AUTO_INCREMENT,
  coach_id BIGINT NOT NULL,
  period CHAR(7) NOT NULL COMMENT 'YYYY-MM',
  sales_base DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  sales_commission DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  teaching_commission DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  deduction DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  deduction_reason VARCHAR(200) DEFAULT NULL COMMENT '最近一次扣款调整原因，教练端可见',
  total DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/LOCKED',
  locked_by BIGINT DEFAULT NULL,
  locked_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_coach_period (coach_id, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='月度工资结算单';

-- 27. 付费课时购买（扩展功能，不计教练销售提成）
--     amount = unit_price × lessons；created_at 走业务时钟，供营业额按天统计。
CREATE TABLE IF NOT EXISTS course_purchase (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  lessons INT NOT NULL COMMENT '购买节数',
  unit_price DECIMAL(10,2) NOT NULL COMMENT '前台手动输入的课时单价',
  amount DECIMAL(10,2) NOT NULL COMMENT '成交金额 = 单价 × 节数',
  payment_method VARCHAR(30) NOT NULL DEFAULT 'CASH' COMMENT 'CASH/WECHAT/ALIPAY/BANK_CARD/OTHER',
  operator_id BIGINT DEFAULT NULL COMMENT '经办前台 sys_user.id',
  remark VARCHAR(200) DEFAULT NULL,
  idempotency_key VARCHAR(80) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_course_purchase_idem (idempotency_key),
  KEY idx_member_time (member_id, created_at),
  KEY idx_time (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='付费课时购买记录（扩展）';
