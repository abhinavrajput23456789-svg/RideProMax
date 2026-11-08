# RidePro Max backend (PHP 8 + MySQL 8)

## Layout
- `schema.sql` – full schema (21 tables) + seed plans, settings, first admin.
- `public/index.php` – REST API front controller (`/api/v1/...`). Point the web root HERE.
- `src/` – Core (env, DB, mobile normalisation, rate limiting, referral logic), Api (routes). Not web-accessible.
- `tests/run.php` – `php tests/run.php` (18 pure-PHP tests).
- `../admin/` – separate admin panel (own domain/folder). Reads this folder's `.env` and `src/`.

## Deploy (shared hosting / VPS)
1. Create MySQL db + user. `mysql -u USER -p DB < schema.sql` (empty db only).
2. `cp .env.example .env`, fill DB_*; keep `.env` out of the web root and out of git.
3. Web root of the API domain -> `backend/public`. HTTPS only. Admin on a different domain/folder -> `admin/` (set `RPM_BACKEND_DIR` if the backend is elsewhere).
4. Visit the admin panel, log in, change the password (forced on first login).
5. Payments: put Razorpay keys in `.env`; set the webhook URL to `https://API/api/v1/payments/webhook` (event `payment.captured`) with the same secret as `RAZORPAY_WEBHOOK_SECRET`. Until then checkout returns 503 `payments_not_configured`.
6. Backup: `mysqldump --single-transaction DB > backup-$(date +%F).sql` daily via cron; test a restore.

## First admin
Username `admin`, initial password `Abhinav@123` (bcrypt hash in DB, never plain). It is weak and publicly written here -> panel forces a change at first login. Do it immediately.

## API (all JSON; `Authorization: Bearer <token>` unless noted)
Response: `{ok:true,data}` or `{ok:false,error:{code,message}}`.
| Method | Path | Notes |
|---|---|---|
| GET | app-config | public: maintenance, min version, flags |
| POST | auth/register | full_name, mobile, email, install_id, device_secret(32+ chars, random, keep in Keystore), device_label?, referral_code? |
| POST | auth/login | mobile, email, install_id, device_secret (only the bound device works) |
| POST | account-recovery | mobile, reason (public, same reply for unknown numbers) |
| POST | auth/recover | mobile, recovery_code (from admin), install_id, device_secret |
| POST | auth/logout | |
| GET/PUT | profile | |
| GET | device-status | |
| POST | delete-account-request | |
| GET | referrals/me, referrals/history | |
| POST | referrals/validate | referral_code |
| GET/PUT | ride-rules | |
| POST | ride-events | client_event_id, platform, outcome, reason, ride{}, eval_micros (idempotent) |
| GET | ride-history | |
| GET/POST | automation-status | |
| GET | subscription-plans (public), subscription, payment-history | |
| GET | payment-gateways | public: which gateways admin enabled + whether server keys exist |
| POST | subscription/checkout | plan_id, gateway -> Razorpay order. Errors: 422 gateway_disabled, 503 payments_not_configured, Cashfree supported |
| POST | payments/webhook | Razorpay: HMAC-SHA256 signature checked on raw body |
| POST | payments/webhook/cashfree | Cashfree: base64 HMAC-SHA256(timestamp+body); then the server re-checks the order with Cashfree Get Order (must be PAID, amount must match) |
| POST | subscription/verify | Razorpay: razorpay_order_id, razorpay_payment_id, razorpay_signature. Cashfree: gateway=cashfree, order_id (server asks Cashfree) |
| GET, POST | notifications, notifications/{id}/read | |
| GET/POST | support-tickets, support-tickets/{id}/messages | |

## Security notes
PDO prepared statements; bearer tokens stored as SHA-256 only; one active device per account (DB unique key); rate limits on register/login/recovery/referral-validate/user API; payment status changes only via verified webhook with amount check and idempotency; reward duplicates blocked by unique key; every reward change in `reward_ledger`; admin actions in `admin_audit_logs`.

## Known limits (be honest)
- Email is picked from a Google account signed in on the phone (no permission needed) but the server only stores it as `unverified`. For verified email add Google Sign-In ID-token verification (needs your Google OAuth client id) or an email OTP.
- Login persists: sessions last 10 years, ended only by manual logout or admin action.
- No SMS OTP: phone numbers are `unverified`. Login is bound to the device secret; new phone = admin-approved recovery. Add an OTP provider before relying on phone ownership.
- Not tested against a live MySQL here (no MySQL in the build sandbox). Only `php -l` and `tests/run.php` were run. Import the schema and click through the admin panel + curl the API on your host first.
- The server stores simulation events only. It does not and cannot control Rapido/Uber/Ola/Porter.

## Updating an already-imported database
Run `migrations/001_gateways_webhooklog.sql` (safe to repeat) to add webhook logs and gateway settings. The `users.email` columns exist only in the current `schema.sql`; on a database imported before email was added, either re-import into an empty DB or run: `ALTER TABLE users ADD COLUMN email VARCHAR(190) NOT NULL DEFAULT '', ADD COLUMN email_verification_status ENUM('unverified','verified') NOT NULL DEFAULT 'unverified', ADD UNIQUE KEY uq_users_email (email);` (only if the table has no rows).
