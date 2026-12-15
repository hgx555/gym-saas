-- ============================================================
-- 演示前"一键重置"：清空业务数据与演示账号/教练，然后重新执行 seed.sql
--
--   mysql -uroot -p gym < db/demo_reset.sql
--   mysql -uroot -p gym < db/seed.sql
--
-- 保留：store / card_type / sys_config
-- 清空：所有"跑出来的"业务数据 + sys_user + coach
--   （演示账号/教练由 seed.sql 用固定 BCrypt 哈希显式重建，
--     这样账号注销后"重置即恢复"，而平时注销就是注销、重启不复活）
-- ============================================================

USE gym;

SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE checkin_record;
TRUNCATE TABLE course_purchase;
TRUNCATE TABLE course_credit_ledger;
TRUNCATE TABLE booking;
TRUNCATE TABLE coach_slot;
TRUNCATE TABLE freeze_request;
TRUNCATE TABLE commission;
TRUNCATE TABLE biz_reminder;
TRUNCATE TABLE card_refund;
TRUNCATE TABLE card_replacement;
TRUNCATE TABLE salary_slip;
TRUNCATE TABLE balance_ledger;
TRUNCATE TABLE member_card;
-- 拔尖功能（体测/附件/审计）也要清，否则 V6/V7/V8 的心率 101 历史会污染下一轮验收
TRUNCATE TABLE assessment_attachment;
TRUNCATE TABLE fitness_assessment;
TRUNCATE TABLE sys_audit_log;
TRUNCATE TABLE store_closure_slot;
TRUNCATE TABLE store_closure;
TRUNCATE TABLE coach_notice;
TRUNCATE TABLE coach_leave;
TRUNCATE TABLE member_notice;
TRUNCATE TABLE member;
-- 演示账号与教练也清掉：由 seed.sql 显式重建（含已注销的演示账号）
TRUNCATE TABLE sys_user;
TRUNCATE TABLE coach;

SET FOREIGN_KEY_CHECKS = 1;

-- 重置后请重新执行 seed.sql（它会补回演示会员、储值卡和 4 条私教课时）
