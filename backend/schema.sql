-- RidePro Max schema (MySQL 8.x, InnoDB, utf8mb4). Import once into an EMPTY database.
-- Money = DECIMAL(10,2) in INR. All timestamps are UTC (set in config).
SET NAMES utf8mb4;

CREATE TABLE users (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  full_name VARCHAR(80) NOT NULL,
  mobile_number VARCHAR(20) NOT NULL,
  normalized_mobile_number VARCHAR(16) NOT NULL,
  email VARCHAR(190) NOT NULL,                  -- lower-cased; chosen from a Google account on the phone
  email_verification_status ENUM('unverified','verified') NOT NULL DEFAULT 'unverified',
  referral_code VARCHAR(12) NOT NULL,
  referred_by_user_id BIGINT UNSIGNED NULL,
  account_status ENUM('active','suspended','recovery_required') NOT NULL DEFAULT 'active',
  phone_verification_status ENUM('unverified','verified') NOT NULL DEFAULT 'unverified',
  deletion_requested_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  last_login_at DATETIME NULL,
  last_seen_at DATETIME NULL,
  UNIQUE KEY uq_users_mobile (normalized_mobile_number),
  UNIQUE KEY uq_users_email (email),
  UNIQUE KEY uq_users_refcode (referral_code),
  KEY ix_users_status (account_status),
  KEY ix_users_created (created_at),
  CONSTRAINT fk_users_referrer FOREIGN KEY (referred_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
  CONSTRAINT ck_no_self_ref CHECK (referred_by_user_id IS NULL OR referred_by_user_id <> id)
) ENGINE=InnoDB;

CREATE TABLE user_devices (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  install_id VARCHAR(64) NOT NULL,
  device_token_hash CHAR(64) NOT NULL,
  device_label VARCHAR(80) NULL,
  status ENUM('active','revoked') NOT NULL DEFAULT 'active',
  active_slot TINYINT NULL DEFAULT 1,           -- 1 while active, NULL when revoked => one active device per user
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  revoked_at DATETIME NULL,
  UNIQUE KEY uq_device_token (device_token_hash),
  UNIQUE KEY uq_one_active_device (user_id, active_slot),
  KEY ix_devices_install (install_id),
  CONSTRAINT fk_devices_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE user_sessions (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  device_id BIGINT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,                 -- SHA-256 of the token; raw token is never stored
  ip VARCHAR(45) NULL,
  expires_at DATETIME NOT NULL,
  revoked_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_session_token (token_hash),
  KEY ix_sessions_user (user_id),
  CONSTRAINT fk_sessions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_sessions_device FOREIGN KEY (device_id) REFERENCES user_devices(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE referrals (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  referrer_user_id BIGINT UNSIGNED NOT NULL,
  referred_user_id BIGINT UNSIGNED NOT NULL,
  code_used VARCHAR(12) NOT NULL,
  status ENUM('registered','qualified','rejected') NOT NULL DEFAULT 'registered',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  qualified_at DATETIME NULL,
  UNIQUE KEY uq_referred_once (referred_user_id),   -- a user can only ever have one referrer
  KEY ix_ref_referrer (referrer_user_id),
  CONSTRAINT fk_ref_referrer FOREIGN KEY (referrer_user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ref_referred FOREIGN KEY (referred_user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT ck_ref_not_self CHECK (referrer_user_id <> referred_user_id)
) ENGINE=InnoDB;

CREATE TABLE referral_rewards (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  referral_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,               -- the referrer who earns it
  amount DECIMAL(10,2) NOT NULL,
  status ENUM('pending','approved','rejected','paid') NOT NULL DEFAULT 'pending',
  reviewed_by_admin_id BIGINT UNSIGNED NULL,
  reviewed_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_reward_per_referral (referral_id),   -- prevents duplicate reward claims
  KEY ix_reward_user (user_id),
  CONSTRAINT fk_reward_ref FOREIGN KEY (referral_id) REFERENCES referrals(id) ON DELETE CASCADE,
  CONSTRAINT fk_reward_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE reward_ledger (                       -- append-only audit trail of every reward change
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  reward_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  entry_type ENUM('created','approved','rejected','paid') NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  actor VARCHAR(40) NOT NULL,                      -- 'system' or 'admin:<id>'
  note VARCHAR(255) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_ledger_reward (reward_id),
  CONSTRAINT fk_ledger_reward FOREIGN KEY (reward_id) REFERENCES referral_rewards(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE subscription_plans (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(30) NOT NULL,
  name VARCHAR(60) NOT NULL,
  price DECIMAL(10,2) NOT NULL DEFAULT 0,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  duration_days INT UNSIGNED NOT NULL DEFAULT 30,
  features JSON NULL,
  is_active TINYINT(1) NOT NULL DEFAULT 1,
  trial_days INT UNSIGNED NOT NULL DEFAULT 0,
  discount_percent DECIMAL(5,2) NOT NULL DEFAULT 0,
  promo_text VARCHAR(120) NULL,
  sort_order INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_plan_code (code)
) ENGINE=InnoDB;

CREATE TABLE payment_transactions (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  plan_id INT UNSIGNED NOT NULL,
  provider VARCHAR(20) NOT NULL DEFAULT 'razorpay',
  provider_order_id VARCHAR(80) NOT NULL,
  provider_payment_id VARCHAR(80) NULL,
  amount DECIMAL(10,2) NOT NULL,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  status ENUM('created','verified','failed','refunded') NOT NULL DEFAULT 'created',
  webhook_event_id VARCHAR(80) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  verified_at DATETIME NULL,
  UNIQUE KEY uq_provider_order (provider, provider_order_id),
  UNIQUE KEY uq_provider_payment (provider_payment_id),   -- duplicate payment processing guard
  UNIQUE KEY uq_webhook_event (webhook_event_id),
  KEY ix_pay_user (user_id),
  CONSTRAINT fk_pay_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_pay_plan FOREIGN KEY (plan_id) REFERENCES subscription_plans(id)
) ENGINE=InnoDB;

CREATE TABLE user_subscriptions (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  plan_id INT UNSIGNED NOT NULL,
  status ENUM('active','expired','cancelled') NOT NULL DEFAULT 'active',
  starts_at DATETIME NOT NULL,
  ends_at DATETIME NOT NULL,
  source_txn_id BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_sub_txn (source_txn_id),
  KEY ix_sub_user (user_id, status, ends_at),
  CONSTRAINT fk_sub_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_sub_plan FOREIGN KEY (plan_id) REFERENCES subscription_plans(id),
  CONSTRAINT fk_sub_txn FOREIGN KEY (source_txn_id) REFERENCES payment_transactions(id) ON DELETE SET NULL
) ENGINE=InnoDB;

CREATE TABLE ride_rules (
  user_id BIGINT UNSIGNED PRIMARY KEY,
  rules_json JSON NOT NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_rules_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE ride_events (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  client_event_id VARCHAR(64) NOT NULL,
  platform VARCHAR(20) NOT NULL,
  simulated TINYINT(1) NOT NULL DEFAULT 1,
  payload JSON NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_event_client (user_id, client_event_id),
  KEY ix_events_user (user_id, created_at),
  CONSTRAINT fk_events_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE ride_evaluations (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  ride_event_id BIGINT UNSIGNED NOT NULL,
  outcome ENUM('MATCHED','ACCEPT_SIM','REJECTED','SKIPPED') NOT NULL,
  reason VARCHAR(500) NULL,
  eval_micros INT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_eval_event (ride_event_id),
  CONSTRAINT fk_eval_event FOREIGN KEY (ride_event_id) REFERENCES ride_events(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE automation_events (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  event_text VARCHAR(200) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_auto_user (user_id, created_at),
  CONSTRAINT fk_auto_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE user_notifications (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  category ENUM('subscription','referral','system') NOT NULL DEFAULT 'system',
  title VARCHAR(100) NOT NULL,
  body VARCHAR(500) NOT NULL,
  read_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_notif_user (user_id, created_at),
  CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE support_tickets (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL,
  subject VARCHAR(120) NOT NULL,
  status ENUM('open','answered','closed') NOT NULL DEFAULT 'open',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY ix_ticket_user (user_id),
  KEY ix_ticket_status (status),
  CONSTRAINT fk_ticket_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE support_messages (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  ticket_id BIGINT UNSIGNED NOT NULL,
  sender ENUM('user','admin') NOT NULL,
  admin_id BIGINT UNSIGNED NULL,
  body TEXT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_msg_ticket (ticket_id),
  CONSTRAINT fk_msg_ticket FOREIGN KEY (ticket_id) REFERENCES support_tickets(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE app_settings (
  k VARCHAR(60) PRIMARY KEY,
  v TEXT NOT NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE admin_users (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(40) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,           -- bcrypt; the plain password is never stored
  role ENUM('superadmin','support','finance') NOT NULL DEFAULT 'support',
  must_change_password TINYINT(1) NOT NULL DEFAULT 1,
  failed_attempts INT NOT NULL DEFAULT 0,
  locked_until DATETIME NULL,
  last_login_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_admin_username (username)
) ENGINE=InnoDB;

CREATE TABLE admin_sessions (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  admin_id BIGINT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,                 -- SHA-256 of the long-life login cookie
  user_agent VARCHAR(160) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_used_at DATETIME NULL,
  UNIQUE KEY uq_admin_session (token_hash),
  KEY ix_admin_sessions_admin (admin_id),
  CONSTRAINT fk_admin_sessions_admin FOREIGN KEY (admin_id) REFERENCES admin_users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE admin_audit_logs (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  admin_id BIGINT UNSIGNED NULL,
  action VARCHAR(60) NOT NULL,
  target_type VARCHAR(30) NULL,
  target_id VARCHAR(40) NULL,
  details JSON NULL,
  ip VARCHAR(45) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_audit_created (created_at),
  KEY ix_audit_admin (admin_id)
) ENGINE=InnoDB;

CREATE TABLE account_recovery_requests (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  normalized_mobile VARCHAR(16) NOT NULL,
  user_id BIGINT UNSIGNED NULL,
  reason VARCHAR(300) NOT NULL,
  status ENUM('pending','approved','rejected','used') NOT NULL DEFAULT 'pending',
  recovery_code_hash CHAR(64) NULL,               -- one-time code the admin hands to the user
  code_expires_at DATETIME NULL,
  admin_id BIGINT UNSIGNED NULL,
  reviewed_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY ix_rec_status (status),
  KEY ix_rec_mobile (normalized_mobile)
) ENGINE=InnoDB;

CREATE TABLE rate_limits (
  bucket VARCHAR(120) PRIMARY KEY,
  hits INT NOT NULL DEFAULT 0,
  window_start DATETIME NOT NULL
) ENGINE=InnoDB;

CREATE TABLE webhook_logs (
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

-- ---------- seed data ----------
-- No plans are seeded: add them in the admin panel (Plans).


INSERT INTO app_settings (k,v) VALUES
 ('app_name','RidePro'),
 ('support_email','support@example.com'),
 ('support_phone',''),
 ('maintenance_mode','0'),
 ('min_supported_version','1'),
 ('referral_reward_amount','30.00'),
 ('referral_qualify_on','matched_rides'),   -- matched_rides | paid_subscription | registration
 ('referral_rides_required','10'),
 ('referral_link_base',''),
 ('ride_stale_seconds','20'),
 ('engine_requires_plan','1'),
 ('ride_platform_rapido','1'),('ride_platform_uber','1'),
 ('feature_flags','{"referrals":true,"subscriptions":true}'),
 ('gateway_razorpay_enabled','1'),('gateway_cashfree_enabled','1'),
 ('default_gateway','razorpay'),('allow_gateway_choice','1');

-- No default admin: the first visit to the admin panel asks you to create the admin username and password.

