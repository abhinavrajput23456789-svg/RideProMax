-- Run once on an existing database (phpMyAdmin -> SQL).
ALTER TABLE users ADD COLUMN last_seen_at DATETIME NULL;
CREATE TABLE IF NOT EXISTS admin_sessions (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  admin_id BIGINT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,
  user_agent VARCHAR(160) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_used_at DATETIME NULL,
  UNIQUE KEY uq_admin_session (token_hash),
  KEY ix_admin_sessions_admin (admin_id),
  CONSTRAINT fk_admin_sessions_admin FOREIGN KEY (admin_id) REFERENCES admin_users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
INSERT IGNORE INTO app_settings (k,v) VALUES
 ('referral_rides_required','10'),('referral_link_base',''),('ride_stale_seconds','20'),('engine_requires_plan','1'),
 ('ride_platform_rapido','1'),('ride_platform_uber','1');
UPDATE app_settings SET v='matched_rides' WHERE k='referral_qualify_on';
UPDATE app_settings SET v='RidePro' WHERE k='app_name' AND v='RidePro Max';
-- Old built-in demo admin (admin / Abhinav@123): delete it so the first visit creates your own admin.
DELETE FROM admin_users WHERE username='admin' AND must_change_password=1 AND last_login_at IS NULL;
-- Optional: remove demo plans so you can add your own
-- DELETE FROM subscription_plans;
