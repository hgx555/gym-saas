-- ============================================================
-- 演示前"一键重置"：清空业务数据，然后重新执行 seed.sql
--
--   mysql -uroot -p gym < db/demo_reset.sql
--   mysql -uroot -p gym < db/seed.sql
--
-- 保留：store / card_type / coach / sys_config / sys_user
-- 清空：所有"跑出来的"业务数据
-- ============================================================

USE gym;

SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE checkin_record;
TRUNCATE TABLE course_credit_ledger;
TRUNCATE TABLE booking;
TRUNCATE TABLE coach_slot;
TRUNCATE TABLE freeze_request;
TRUNCATE TABLE commission;
TRUNCATE TABLE biz_reminder;
TRUNCATE TABLE member_card;
TRUNCATE TABLE member;

SET FOREIGN_KEY_CHECKS = 1;

-- 重置后请重新执行 seed.sql（它会补回演示会员、储值卡和 4 条私教课时）
