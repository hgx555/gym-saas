-- ============================================================
-- 初始化数据（需求"五、初始化数据"）
-- 1 家门店、三种卡、初级与高级教练各 1 名、不少于 4 条私教课时
-- 执行：mysql -uroot -p gym < db/seed.sql
--
-- 演示账号：由本脚本显式创建（密码 123456 的 BCrypt 哈希固定写在下面）。
--   · 新库/演示数据重置（demo_reset.sql 会清空 sys_user）后执行本脚本即可恢复 4 个演示账号；
--   · 产品里的"账号注销"依然是不可逆的：注销后重启后端不会自动恢复，
--     只有再次显式执行 demo_reset.sql + seed.sql 才会回到演示初始状态。
-- ============================================================

USE gym;

-- ---------- 演示登录账号（id 固定 1~4；密码 123456）----------
INSERT IGNORE INTO sys_user (id, username, password_hash, real_name, phone, role, status, deleted)
VALUES
  (1, 'manager',   '$2a$10$/GcN5koFCjq3r.sM2TzAnO6rpWnu50bJtiV3auSaX3qXWoPXbqYCK', '张店长', NULL, 'MANAGER',   1, 0),
  (2, 'reception', '$2a$10$/GcN5koFCjq3r.sM2TzAnO6rpWnu50bJtiV3auSaX3qXWoPXbqYCK', '李前台', NULL, 'RECEPTION', 1, 0),
  (3, 'coach',     '$2a$10$/GcN5koFCjq3r.sM2TzAnO6rpWnu50bJtiV3auSaX3qXWoPXbqYCK', '王教练', NULL, 'COACH',     1, 0),
  (4, 'member',    '$2a$10$/GcN5koFCjq3r.sM2TzAnO6rpWnu50bJtiV3auSaX3qXWoPXbqYCK', '张三',   NULL, 'MEMBER',    1, 0);

-- ---------- 门店 ----------
INSERT INTO store (id, name, address, phone)
VALUES (1, '星动力健身（总店）', '示例市示例区示例路 1 号', '010-00000000')
ON DUPLICATE KEY UPDATE name = VALUES(name);

-- ---------- 卡类型 ----------
INSERT INTO card_type (code, name, category, price, valid_days, total_times, discount_rate, single_price, status)
VALUES
  ('CARD_PERIOD_YEAR', '年卡（期限卡）', 'PERIOD', 2000.00, 365, NULL, 1.00, NULL, 1),
  ('CARD_COUNT_30',    '30 次卡',        'COUNT',  1500.00, 365, 30,  1.00, NULL, 1),
  ('CARD_VALUE_1000',  '储值卡（1000 元）', 'VALUE', 1000.00, 365, NULL, 0.80, 100.00, 1)
ON DUPLICATE KEY UPDATE
  name = VALUES(name), price = VALUES(price), discount_rate = VALUES(discount_rate),
  single_price = VALUES(single_price), valid_days = VALUES(valid_days), total_times = VALUES(total_times);

-- ---------- 教练：初级（课时费 80）+ 高级（课时费 100，验收用例用它） ----------
INSERT INTO coach (coach_no, name, level, hourly_fee)
VALUES
  ('C001', '李教练', 'JUNIOR', 80.00),
  ('C002', '王教练', 'SENIOR', 100.00)
ON DUPLICATE KEY UPDATE level = VALUES(level), hourly_fee = VALUES(hourly_fee);

-- ---------- 4 条私教课时（可约时段），固定 id 便于演示与测试 ----------
-- id=1 12-01 10:00（王 SENIOR）、id=2 12-01 15:00（王）、id=3 12-02 10:00（王）、id=4 12-02 15:00（李 JUNIOR）
INSERT INTO coach_slot (id, coach_id, start_at, end_at, capacity, booked, status)
SELECT 1, c.id, '2026-12-01 10:00:00', '2026-12-01 11:00:00', 1, 0, 'OPEN' FROM coach c WHERE c.coach_no = 'C002'
UNION ALL
SELECT 2, c.id, '2026-12-01 15:00:00', '2026-12-01 16:00:00', 1, 0, 'OPEN' FROM coach c WHERE c.coach_no = 'C002'
UNION ALL
SELECT 3, c.id, '2026-12-02 10:00:00', '2026-12-02 11:00:00', 1, 0, 'OPEN' FROM coach c WHERE c.coach_no = 'C002'
UNION ALL
SELECT 4, c.id, '2026-12-02 15:00:00', '2026-12-02 16:00:00', 1, 0, 'OPEN' FROM coach c WHERE c.coach_no = 'C001'
-- 写死主键是为了演示与测试能按 id 引用；因此必须容忍重复执行（否则重跑 seed 会主键冲突中断）
ON DUPLICATE KEY UPDATE status = coach_slot.status;

-- ---------- 演示用会员 + 储值卡（折扣 0.8、单次标价 100 -> 扣款 80.00） ----------
INSERT INTO member (member_no, name, phone, gender)
VALUES ('M0001', '张三', '13800000001', '男')
ON DUPLICATE KEY UPDATE name = VALUES(name);

-- 把演示会员/教练账号与业务档案绑定（sys_user 由后端 DataInitializer 首次启动时创建）。
-- 为什么放在这里：demo_reset.sql 会清空 member/coach，若不重新绑定，
-- 会员账号登录后调任何"本人数据"接口都会报「当前账号未绑定会员档案」，
-- 而 DataInitializer 只在后端启动时补绑定 —— 演示中途重置数据就会踩这个坑。
UPDATE member
   SET user_id = (SELECT u.id FROM sys_user u WHERE u.username = 'member' LIMIT 1)
 WHERE member_no = 'M0001'
   AND user_id IS NULL
   AND EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'member');

UPDATE coach
   SET user_id = (SELECT u.id FROM sys_user u WHERE u.username = 'coach' LIMIT 1)
 WHERE coach_no = 'C002'
   AND user_id IS NULL
   AND EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'coach');

-- 演示课时 10 节。
-- 为什么放在这里：demo_reset.sql 会清空 course_credit_ledger，而课时只由
-- DataInitializer 在**后端启动时**补发 —— 演示中途重置数据后若不重启后端，
-- 会员课时就是 0，预约会报「课时不足」。写进 seed 后 reset + seed 即可复现。
-- 幂等：该会员只要已有流水就不再插（避免重复发放）。
INSERT INTO course_credit_ledger
  (member_id, booking_id, change_amount, balance_after, reason, remark)
SELECT m.id, NULL, 10, 10, 'ADMIN_GRANT', 'seed: 演示初始化 10 课时'
  FROM member m
 WHERE m.member_no = 'M0001'
   AND NOT EXISTS (SELECT 1 FROM course_credit_ledger l WHERE l.member_id = m.id);

INSERT INTO member_card
  (card_no, member_id, card_type_id, category, status, start_date, expire_date,
   original_expire_date, remain_times, balance, discount_rate, single_price, sale_amount, version)
SELECT 'MK0001', m.id, ct.id, ct.category, 'ACTIVE',
       '2026-01-01', '2026-12-31', '2026-12-31',
       NULL, 1000.00, 0.80, 100.00, 1000.00, 0
FROM member m
JOIN card_type ct ON ct.code = 'CARD_VALUE_1000'
WHERE m.member_no = 'M0001'
  AND NOT EXISTS (SELECT 1 FROM member_card mc WHERE mc.card_no = 'MK0001');

-- ---------- 业务参数 ----------
INSERT INTO sys_config (config_key, config_value, remark) VALUES
  ('COMMISSION.SALES_RATE',        '0.05',  '销售提成比例 5%'),
  ('COMMISSION.COEF.JUNIOR',       '1.0',   '初级教练课时费系数'),
  ('COMMISSION.COEF.SENIOR',       '1.2',   '高级教练课时费系数'),
  ('CARD.VALUE_DISCOUNT',          '0.80',  '储值卡扣款折扣，办卡时快照进会员卡'),
  ('FREEZE.MAX_TIMES_PER_YEAR',    '3',     '每年最多冻结次数'),
  ('FREEZE.MIN_DAYS',              '1',     '单次冻结最少天数'),
  ('FREEZE.MAX_DAYS',              '30',    '单次冻结最多天数'),
  ('BOOKING.CANCEL_FREE_HOURS',    '2',     '开课前 N 小时取消可退课时'),
  ('ATTENDANCE.REVIEW_GRACE_MINUTES', '120', '下课后 N 分钟未确认上课，由系统自动置爽约'),
  ('REMIND.DAYS_BEFORE',           '15,7',  '到期前提醒天数'),
  ('INACTIVE.DAYS',                '30',    '连续未入场提醒阈值'),
  ('BODYTEST.HEART_RATE_UPPER',    '100',   '心率上限，超过则给建议')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value), remark = VALUES(remark);
