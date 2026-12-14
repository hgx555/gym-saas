-- ============================================================
-- v0.9 上课确认与到课记录
--
--   mysql -uroot -p gym < db/migration-v0.9-attendance.sql
--
-- 内容：
--   1) coach_slot：班次级到课结算字段
--   2) booking：学员到课/异常取消状态、退款标记
--   3) commission：slot_id，上课提成按班次记一次
--   4) 新增参数 ATTENDANCE.REVIEW_GRACE_MINUTES
--
-- 可重复执行；不需要新增表，表总数仍为 27。
-- ============================================================

USE gym;

-- 1) coach_slot
SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='coach_slot' AND column_name='attendance_status');
SET @sql = IF(@c=0,
  'ALTER TABLE coach_slot ADD COLUMN attendance_status VARCHAR(20) NOT NULL DEFAULT ''PENDING'' COMMENT ''PENDING/SETTLED/COACH_ABSENT/FORCE_CANCELLED/PENDING_REVIEW/CANCELLED'' AFTER status',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='coach_slot' AND column_name='attendance_settled_at');
SET @sql = IF(@c=0,
  'ALTER TABLE coach_slot ADD COLUMN attendance_settled_at DATETIME DEFAULT NULL AFTER attendance_status',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='coach_slot' AND column_name='attendance_settled_by');
SET @sql = IF(@c=0,
  'ALTER TABLE coach_slot ADD COLUMN attendance_settled_by BIGINT DEFAULT NULL COMMENT ''确认人 sys_user.id'' AFTER attendance_settled_at',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='coach_slot' AND column_name='attendance_note');
SET @sql = IF(@c=0,
  'ALTER TABLE coach_slot ADD COLUMN attendance_note VARCHAR(200) DEFAULT NULL AFTER attendance_settled_by',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 2) booking
SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='booking' AND column_name='refunded');
SET @sql = IF(@c=0,
  'ALTER TABLE booking ADD COLUMN refunded TINYINT NOT NULL DEFAULT 0 COMMENT ''异常取消/未到结算时是否已退课时'' AFTER cancel_note',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='booking' AND column_name='settled_at');
SET @sql = IF(@c=0,
  'ALTER TABLE booking ADD COLUMN settled_at DATETIME DEFAULT NULL COMMENT ''班次结算时该学员状态的确认时间'' AFTER refunded',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='booking' AND column_name='settle_note');
SET @sql = IF(@c=0,
  'ALTER TABLE booking ADD COLUMN settle_note VARCHAR(200) DEFAULT NULL AFTER settled_at',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 修改状态注释（MySQL 支持 MODIFY COLUMN，可重复执行）
ALTER TABLE booking MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'BOOKED'
  COMMENT 'BOOKED/CANCELLED/COMPLETED/NO_SHOW/COACH_CANCELLED/FORCE_CANCELLED';

-- 3) commission
SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='commission' AND column_name='slot_id');
SET @sql = IF(@c=0,
  'ALTER TABLE commission ADD COLUMN slot_id BIGINT DEFAULT NULL COMMENT ''上课提成按班次记一次；销售提成为空'' AFTER booking_id',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema='gym' AND table_name='commission' AND index_name='uk_teaching_slot');
SET @sql = IF(@c=0,
  'ALTER TABLE commission ADD UNIQUE KEY uk_teaching_slot (slot_id, type)',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 4) 配置
INSERT INTO sys_config (config_key, config_value, remark)
VALUES ('ATTENDANCE.REVIEW_GRACE_MINUTES', '120', '下课后 N 分钟未确认上课转前台处理')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value), remark = VALUES(remark);

SELECT COUNT(*) AS tables_in_gym
  FROM information_schema.tables WHERE table_schema = 'gym';
