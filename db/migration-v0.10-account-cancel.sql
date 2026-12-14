-- ============================================================
-- v0.10 账号注销
--
--   mysql -uroot -p gym < db/migration-v0.10-account-cancel.sql
--
-- 内容：member / coach 增加 cancelled_at 标记（账号已注销、资料已匿名化）。
-- 不新增表，表总数仍为 27；可重复执行。
-- ============================================================

USE gym;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='member' AND column_name='cancelled_at');
SET @sql = IF(@c=0,
  'ALTER TABLE member ADD COLUMN cancelled_at DATETIME DEFAULT NULL COMMENT ''账号注销时间；非空表示资料已匿名化，历史记录保留'' AFTER remark',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='coach' AND column_name='cancelled_at');
SET @sql = IF(@c=0,
  'ALTER TABLE coach ADD COLUMN cancelled_at DATETIME DEFAULT NULL COMMENT ''账号注销时间；非空表示资料已匿名化，历史记录保留'' AFTER phone',
  'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SELECT COUNT(*) AS tables_in_gym
  FROM information_schema.tables WHERE table_schema = 'gym';
