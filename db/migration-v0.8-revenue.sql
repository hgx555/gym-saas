-- ============================================================
-- v0.8 营业额扩展：给已有数据库补字段/表（新库直接跑 schema.sql 即可）
--
--   mysql -uroot -p gym < db/migration-v0.8-revenue.sql
--
-- 内容：
--   1) member_card.sale_amount：办卡成交金额快照
--   2) course_purchase：前台付费售课记录
--
-- 说明：sale_amount 只记录升级后的新售卡，不追溯历史卡。
--       这样补卡/演示夹具卡不会被误算成一笔新营业额。
-- ============================================================

USE gym;

-- 1) member_card.sale_amount（仅在不存在时加列，可重复执行）
SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.columns
   WHERE table_schema = 'gym' AND table_name = 'member_card' AND column_name = 'sale_amount'
);
SET @ddl = IF(@col_exists = 0,
  'ALTER TABLE member_card ADD COLUMN sale_amount DECIMAL(10,2) DEFAULT NULL COMMENT ''办卡时成交金额（营业额统计；老数据可回退 card_type.price）'' AFTER single_price',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) 付费课时购买记录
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

SELECT COUNT(*) AS tables_in_gym
  FROM information_schema.tables WHERE table_schema = 'gym';
