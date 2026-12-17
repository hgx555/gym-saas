-- ============================================================
-- v0.11 工资扣款原因
--   mysql -uroot -p gym < db/migration-v0.11-salary-deduction.sql
-- 仅新增 salary_slip.deduction_reason，可重复执行，无新表。
-- ============================================================
USE gym;
SET @c = (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema='gym' AND table_name='salary_slip' AND column_name='deduction_reason');
SET @sql = IF(@c=0,
  'ALTER TABLE salary_slip ADD COLUMN deduction_reason VARCHAR(200) DEFAULT NULL COMMENT ''最近一次扣款调整原因，教练端可见'' AFTER deduction',
  'SELECT 1');
PREPARE st FROM @sql; EXECUTE st; DEALLOCATE PREPARE st;
SELECT COUNT(*) AS tables_in_gym FROM information_schema.tables WHERE table_schema='gym';
