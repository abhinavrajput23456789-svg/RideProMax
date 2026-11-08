-- Safe to run more than once. Run on an existing database that already has schema.sql imported.
CREATE TABLE IF NOT EXISTS webhook_logs (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  provider VARCHAR(20) NOT NULL,
  event_id VARCHAR(80) NULL,
  event_type VARCHAR(60) NULL,
  signature_valid TINYINT(1) NOT NULL DEFAULT 0,
  result VARCHAR(40) NOT NULL,
  ip VARCHAR(45) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_wh_created (created_at)
) ENGINE=InnoDB;
INSERT IGNORE INTO app_settings (k,v) VALUES
 ('gateway_razorpay_enabled','1'),('gateway_cashfree_enabled','1'),
 ('default_gateway','razorpay'),('allow_gateway_choice','1');
