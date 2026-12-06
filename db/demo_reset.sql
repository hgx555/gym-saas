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
-- 拔尖功能（体测/附件/审计）也要清，否则 V6/V7/V8 的心率 101 历史会污染下一轮验收
TRUNCATE TABLE assessment_attachment;
TRUNCATE TABLE fitness_assessment;
TRUNCATE TABLE sys_audit_log;
TRUNCATE TABLE member;

SET FOREIGN_KEY_CHECKS = 1;

-- 重置后请重新执行 seed.sql（它会补回演示会员、储值卡和 4 条私教课时）
