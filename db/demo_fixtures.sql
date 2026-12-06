-- ============================================================
-- 演示/验收用预置数据（demo fixtures）
--
-- 用途：补齐 seed.sql 里没有、但 V1–V13 验收需要的数据
--       （次卡余次 0、过期卡、两个用于提醒的会员、连续 30 日未入场记录）。
--
-- 使用顺序（重要）：
--   1) mysql -uroot -p gym < db\demo_reset.sql
--   2) mysql -uroot -p gym < db\seed.sql
--   3) 按本轮要录的画面，单独执行本文对应段落（不用整份执行）
--
-- 全部语句都可重复执行（FROM DUAL + NOT EXISTS 保护）。
-- 注意：段落 2、3 会改变"会员最早到期卡"，会影响提醒结果，
--       所以录提醒前请先执行段落末尾的清理语句。
-- ============================================================

USE gym;

-- ============================================================
-- 段落 1（CASE V1-1）：主演示卡就位
--   seed.sql 已提供 MK0001：余额 1000.00、折扣 0.80、标价 100.00、到期 2026-12-31
--   上一轮核销扣过钱的话，用这句恢复
-- ============================================================
UPDATE member_card
   SET balance = 1000.00, status = 'ACTIVE', version = 0
 WHERE card_no = 'MK0001';

-- ============================================================
-- 段落 2（CASE X-5）：次卡余次 0 → 核销必须被拒
-- ============================================================
INSERT INTO member_card
  (card_no, member_id, card_type_id, category, status, start_date, expire_date,
   original_expire_date, remain_times, discount_rate, version, deleted)
SELECT 'MK9001', m.id, ct.id, 'COUNT', 'ACTIVE', '2026-01-01', '2026-12-31',
       '2026-12-31', 0, 1.00, 0, 0
  FROM member m
  JOIN card_type ct ON ct.code = 'CARD_COUNT_30'
 WHERE m.member_no = 'M0001'
   AND NOT EXISTS (SELECT 1 FROM member_card mc WHERE mc.card_no = 'MK9001');

-- ============================================================
-- 段落 3（CASE X-6）：期限卡已过期（到期日 2026-11-01）→ 核销必须被拒
--   ⚠️ 这张卡比 MK0001 更早到期，会改变提醒快照，录提醒前请清理
-- ============================================================
INSERT INTO member_card
  (card_no, member_id, card_type_id, category, status, start_date, expire_date,
   original_expire_date, discount_rate, version, deleted)
SELECT 'MK9002', m.id, ct.id, 'PERIOD', 'ACTIVE', '2025-01-01', '2026-11-01',
       '2026-11-01', 1.00, 0, 0
  FROM member m
  JOIN card_type ct ON ct.code = 'CARD_PERIOD_YEAR'
 WHERE m.member_no = 'M0001'
   AND NOT EXISTS (SELECT 1 FROM member_card mc WHERE mc.card_no = 'MK9002');

-- ============================================================
-- 段落 4（CASE V11-2）：到期前 15 日 / 7 日提醒
--   提醒快照对"每个会员只取最早到期的一张有效卡"，
--   所以 15 日与 7 日必须落在两个不同会员身上。
-- ============================================================
INSERT INTO member (member_no, name, phone, gender, deleted)
SELECT 'M0002', '李四', '13800000002', '女', 0 FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM member m WHERE m.member_no = 'M0002');

INSERT INTO member_card
  (card_no, member_id, card_type_id, category, status, start_date, expire_date,
   original_expire_date, discount_rate, version, deleted)
SELECT 'MK9003', m.id, ct.id, 'PERIOD', 'ACTIVE', '2025-12-16', '2026-12-16',
       '2026-12-16', 1.00, 0, 0
  FROM member m
  JOIN card_type ct ON ct.code = 'CARD_PERIOD_YEAR'
 WHERE m.member_no = 'M0002'
   AND NOT EXISTS (SELECT 1 FROM member_card mc WHERE mc.card_no = 'MK9003');

INSERT INTO member (member_no, name, phone, gender, deleted)
SELECT 'M0003', '王五', '13800000003', '男', 0 FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM member m WHERE m.member_no = 'M0003');

INSERT INTO member_card
  (card_no, member_id, card_type_id, category, status, start_date, expire_date,
   original_expire_date, discount_rate, version, deleted)
SELECT 'MK9004', m.id, ct.id, 'PERIOD', 'ACTIVE', '2025-12-08', '2026-12-08',
       '2026-12-08', 1.00, 0, 0
  FROM member m
  JOIN card_type ct ON ct.code = 'CARD_PERIOD_YEAR'
 WHERE m.member_no = 'M0003'
   AND NOT EXISTS (SELECT 1 FROM member_card mc WHERE mc.card_no = 'MK9004');

-- ============================================================
-- 段落 5（CASE V11-3）：连续 30 日未入场
--   让 M0001 的最后一次入场停在 2026-10-20（距 2026-12-01 共 42 天）
--   —— 也可以用"把时钟拨到 2026-10-20 核销一次再拨回来"来演示，效果更真实
-- ============================================================
INSERT INTO checkin_record
  (member_id, member_card_id, checkin_at, consume_type, consume_amount,
   balance_before, balance_after, idempotency_key)
SELECT m.id, c.id, '2026-10-20 10:00:00', 'BALANCE', 80.00, 1000.00, 920.00,
       'fixture-inactive-30'
  FROM member m
  JOIN member_card c ON c.card_no = 'MK0001'
 WHERE m.member_no = 'M0001'
   AND NOT EXISTS (SELECT 1 FROM checkin_record r WHERE r.idempotency_key = 'fixture-inactive-30');

-- ============================================================
-- 段落 6（CASE V2 / V3 / V9）：课时兜底与可约时段复位
--   DataInitializer 首次启动会给 M0001 发放 10 课时；
--   如果已经消耗光，用下面这句补到 10 课时。
-- ============================================================
INSERT INTO course_credit_ledger
  (member_id, booking_id, change_amount, balance_after, reason, remark)
SELECT m.id, NULL, 10 - COALESCE(s.bal, 0), 10, 'ADMIN_GRANT', '演示补充课时'
  FROM member m
  CROSS JOIN (SELECT COALESCE(SUM(l.change_amount), 0) AS bal
                FROM course_credit_ledger l
                JOIN member mm ON mm.id = l.member_id
               WHERE mm.member_no = 'M0001') s
 WHERE m.member_no = 'M0001'
   AND s.bal < 10;

-- 4 条私教时段复位（slot#1~#3 王教练 100.00/h，slot#4 李教练 80.00/h）
UPDATE coach_slot SET booked = 0, status = 'OPEN' WHERE id IN (1, 2, 3, 4);

-- ============================================================
-- 清理：录提醒（第 10 步）之前先执行这一行，
--   否则 MK9002（2026-11-01 到期）会成为 M0001 的"最早到期卡"，
--   把 MK0001（2026-12-31）的提醒挤掉。
-- ============================================================
-- DELETE FROM member_card WHERE card_no IN ('MK9001', 'MK9002');

-- ============================================================
-- 清理：全部录完之后再执行（⚠️ 会删掉 M0002/M0003，
--   第 11 步"跨档案附件 403"要用到 M0002 的档案，别提前执行）
-- ============================================================
-- DELETE FROM biz_reminder;
-- DELETE FROM checkin_record WHERE idempotency_key = 'fixture-inactive-30';
-- DELETE FROM member_card WHERE card_no IN ('MK9003', 'MK9004');
-- DELETE FROM member WHERE member_no IN ('M0002', 'M0003');
