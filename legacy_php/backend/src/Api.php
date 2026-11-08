<?php
declare(strict_types=1);

final class ApiError extends Exception {
    public function __construct(public int $status, public string $codeName, string $msg) { parent::__construct($msg); }
}

final class Api {
    public static array $ctx = [];
    public static string $raw = '';

    public static function json(int $status, array $data): void {
        http_response_code($status);
        header('Content-Type: application/json; charset=utf-8');
        header('X-Content-Type-Options: nosniff');
        header('Cache-Control: no-store');
        echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
        exit;
    }
    public static function ok($data = [], int $status = 200): void { self::json($status, ['ok' => true, 'data' => $data]); }
    public static function fail(int $status, string $code, string $msg): never {
        throw new ApiError($status, $code, $msg);
    }
    public static function body(): array {
        if (self::$raw === '') return [];
        $j = json_decode(self::$raw, true);
        if (!is_array($j)) self::fail(400, 'bad_json', 'Body must be a JSON object');
        return $j;
    }
    private static function str(array $b, string $k, int $min, int $max, bool $req = true): ?string {
        $v = $b[$k] ?? null;
        if ($v === null || $v === '') { if ($req) self::fail(422, 'invalid_' . $k, "$k is required"); return null; }
        if (!is_string($v)) self::fail(422, 'invalid_' . $k, "$k must be text");
        $v = trim($v);
        $l = mb_strlen($v);
        if ($l < $min || $l > $max) self::fail(422, 'invalid_' . $k, "$k must be $min-$max characters");
        return $v;
    }

    // ---------- auth helpers ----------
    private static function newSession(int $uid, int $deviceId): string {
        $t = Util::token();
        $days = max(1, (int)Env::get('SESSION_DAYS', '3650'));
        Db::run('INSERT INTO user_sessions (user_id,device_id,token_hash,ip,expires_at) VALUES (?,?,?,?, UTC_TIMESTAMP() + INTERVAL ? DAY)',
            [$uid, $deviceId, Util::hash($t), Util::ip(), $days]);
        Db::run('UPDATE users SET last_login_at=NOW() WHERE id=?', [$uid]);
        return $t;
    }
    private static function requireUser(): array {
        $h = $_SERVER['HTTP_AUTHORIZATION'] ?? ($_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? '');
        if (!preg_match('/^Bearer\s+([a-f0-9]{64})$/i', $h, $m)) self::fail(401, 'unauthorized', 'Login required');
        $row = Db::one("SELECT s.id sid, s.device_id, u.*, d.status dstatus
            FROM user_sessions s JOIN users u ON u.id=s.user_id JOIN user_devices d ON d.id=s.device_id
            WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at > UTC_TIMESTAMP()", [Util::hash($m[1])]);
        if (!$row) self::fail(401, 'unauthorized', 'Session expired or invalid');
        if ($row['dstatus'] !== 'active') self::fail(401, 'device_revoked', 'This device was signed out. Log in again or request recovery.');
        if ($row['account_status'] !== 'active') self::fail(403, 'account_' . $row['account_status'], 'Account is ' . $row['account_status']);
        if (!Rate::allow('u:' . $row['id'], 300, 60)) self::fail(429, 'rate_limited', 'Too many requests');
        if (empty($row['last_seen_at']) || strtotime($row['last_seen_at'] . ' UTC') < time() - 300) Db::run('UPDATE users SET last_seen_at=UTC_TIMESTAMP() WHERE id=?', [$row['id']]);
        return $row;
    }
    private static function userPublic(array $u): array {
        return ['id' => (int)$u['id'], 'full_name' => $u['full_name'], 'mobile' => $u['normalized_mobile_number'], 'email' => $u['email'], 'email_verification' => $u['email_verification_status'],
            'referral_code' => $u['referral_code'], 'account_status' => $u['account_status'],
            'phone_verification' => $u['phone_verification_status'], 'created_at' => $u['created_at']];
    }
    private static function deviceInput(array $b): array {
        $install = self::str($b, 'install_id', 8, 64);
        $secret = self::str($b, 'device_secret', 32, 128);
        $label = self::str($b, 'device_label', 1, 80, false);
        return [$install, Util::hash($secret), $label];
    }

    // ---------- public ----------
    public static function appConfig(): void {
        self::ok([
            'app_name' => Util::setting('app_name', 'RidePro'),
            'maintenance_mode' => Util::setting('maintenance_mode', '0') === '1',
            'min_supported_version' => (int)Util::setting('min_supported_version', '1'),
            'support_email' => Util::setting('support_email'),
            'support_phone' => Util::setting('support_phone'),
            'feature_flags' => json_decode(Util::setting('feature_flags', '{}'), true) ?: new stdClass(),
            'referral' => ['reward_amount' => Util::setting('referral_reward_amount', '0'), 'rides_required' => (int)Util::setting('referral_rides_required', '10'),
                'link_base' => Util::setting('referral_link_base', '')],
            'ride' => ['stale_seconds' => (int)Util::setting('ride_stale_seconds', '20'), 'engine_requires_plan' => Util::setting('engine_requires_plan', '1') === '1',
                'platforms' => ['Rapido' => Util::setting('ride_platform_rapido', '1') === '1', 'Uber' => Util::setting('ride_platform_uber', '1') === '1']],
            'legal' => ['terms' => Util::setting('legal_terms', Legal::TERMS), 'privacy' => Util::setting('legal_privacy', Legal::PRIVACY), 'refund' => Util::setting('legal_refund', Legal::REFUND)],
        ]);
    }
    public static function register(): void {
        if (Util::setting('maintenance_mode', '0') === '1') self::fail(503, 'maintenance', 'App is under maintenance');
        $ip = Util::ip();
        if (!Rate::allow("reg:$ip", 10, 3600)) self::fail(429, 'rate_limited', 'Too many registrations from this network');
        $b = self::body();
        $name = self::str($b, 'full_name', 2, 80);
        $mobile = Mobile::normalize((string)($b['mobile'] ?? ''));
        if (!$mobile) self::fail(422, 'invalid_mobile', 'Enter a valid 10-digit Indian mobile number');
        $email = Email::normalize((string)($b['email'] ?? ''));
        if (!$email) self::fail(422, 'invalid_email', 'Enter a valid email');
        [$install, $dhash, $label] = self::deviceInput($b);
        $code = isset($b['referral_code']) && $b['referral_code'] !== '' ? strtoupper(self::str($b, 'referral_code', 4, 12)) : null;

        $referrer = null;
        if ($code) {
            $referrer = Db::one("SELECT id FROM users WHERE referral_code=? AND account_status='active'", [$code]);
            if (!$referrer) self::fail(422, 'invalid_referral_code', 'Referral code not found');
        }
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        try {
            if (Db::val('SELECT 1 FROM users WHERE normalized_mobile_number=?', [$mobile])) {
                $pdo->rollBack();
                self::fail(409, 'mobile_exists', 'This number is already registered. Log in on your original device or request account recovery.');
            }
            if (Db::val('SELECT 1 FROM users WHERE email=?', [$email])) {
                $pdo->rollBack();
                self::fail(409, 'email_exists', 'This email is already registered.');
            }
            $rc = '';
            for ($i = 0; $i < 8; $i++) { $rc = Util::refCode(); if (!Db::val('SELECT 1 FROM users WHERE referral_code=?', [$rc])) break; }
            $uid = Db::insert('INSERT INTO users (full_name,mobile_number,normalized_mobile_number,email,referral_code,referred_by_user_id) VALUES (?,?,?,?,?,?)',
                [$name, (string)$b['mobile'], $mobile, $email, $rc, $referrer['id'] ?? null]);
            $did = Db::insert('INSERT INTO user_devices (user_id,install_id,device_token_hash,device_label) VALUES (?,?,?,?)', [$uid, $install, $dhash, $label]);
            if ($referrer) {
                // abuse guard: the referrer's own active device cannot be reused to farm referrals
                $same = Db::val("SELECT 1 FROM user_devices WHERE user_id=? AND install_id=? AND status='active'", [$referrer['id'], $install]);
                Db::run('INSERT INTO referrals (referrer_user_id,referred_user_id,code_used,status) VALUES (?,?,?,?)',
                    [$referrer['id'], $uid, $code, $same ? 'rejected' : 'registered']);
            }
            Db::run('INSERT INTO ride_rules (user_id,rules_json) VALUES (?,?)', [$uid, json_encode(self::defaultRules())]);
            $pdo->commit();
        } catch (ApiError $e) { throw $e; }
        catch (PDOException $e) { if ($pdo->inTransaction()) $pdo->rollBack(); if ($e->getCode() === '23000') self::fail(409, 'already_exists', 'This mobile or email is already registered.'); throw $e; }
        if ($referrer) Referral::qualify($uid, 'registration');
        $user = Db::one('SELECT * FROM users WHERE id=?', [$uid]);
        self::ok(['token' => self::newSession($uid, $did), 'user' => self::userPublic($user)], 201);
    }
    /** Is THIS phone already registered? Returns masked hints only (last 4 digits of mobile, first 4 letters of email). */
    public static function deviceCheck(): void {
        $b = self::body();
        [$install, $dhash] = self::deviceInput($b);
        if (!Rate::allow('dchk:' . Util::ip(), 40, 900)) self::fail(429, 'rate_limited', 'Too many attempts. Try later.');
        $r = Db::one("SELECT u.normalized_mobile_number m, u.email e FROM user_devices d JOIN users u ON u.id=d.user_id WHERE d.status='active' AND d.device_token_hash=?", [$dhash]);
        if (!$r) self::ok(['registered' => false]);
        self::ok(['registered' => true, 'mobile_hint' => str_repeat('•', max(0, strlen($r['m']) - 4)) . substr($r['m'], -4),
            'email_hint' => substr($r['e'], 0, 4) . '••••@••••']);
    }
    public static function login(): void {
        $b = self::body();
        $mobile = Mobile::normalize((string)($b['mobile'] ?? ''));
        if (!$mobile) self::fail(422, 'invalid_mobile', 'Enter a valid mobile number');
        $email = Email::normalize((string)($b['email'] ?? ''));
        if (!$email) self::fail(422, 'invalid_email', 'Enter a valid email');
        [$install, $dhash] = self::deviceInput($b);
        $ip = Util::ip();
        if (!Rate::allow("login:$ip", 20, 900) || !Rate::allow("loginm:$mobile", 10, 900)) self::fail(429, 'rate_limited', 'Too many attempts. Try later.');
        $u = Db::one('SELECT * FROM users WHERE normalized_mobile_number=?', [$mobile]);
        // same message for unknown number and wrong device: no account enumeration through login
        $d = $u ? Db::one("SELECT * FROM user_devices WHERE user_id=? AND status='active' AND device_token_hash=?", [$u['id'], $dhash]) : null;
        if (!$u || !$d || !hash_equals($u['email'], $email)) self::fail(401, 'login_failed', 'Login failed. If you changed phone, request account recovery.');
        if ($u['account_status'] === 'suspended') self::fail(403, 'account_suspended', 'Account suspended. Contact support.');
        if ($u['deletion_requested_at']) self::fail(403, 'deletion_pending', 'Account deletion is pending.');
        self::ok(['token' => self::newSession((int)$u['id'], (int)$d['id']), 'user' => self::userPublic($u)]);
    }
    public static function recoveryRequest(): void {
        $b = self::body();
        $mobile = Mobile::normalize((string)($b['mobile'] ?? ''));
        if (!$mobile) self::fail(422, 'invalid_mobile', 'Enter a valid mobile number');
        $reason = self::str($b, 'reason', 5, 300);
        if (!Rate::allow('rec:' . Util::ip(), 5, 3600) || !Rate::allow("recm:$mobile", 3, 86400)) self::fail(429, 'rate_limited', 'Too many requests');
        $uid = Db::val('SELECT id FROM users WHERE normalized_mobile_number=?', [$mobile]);
        Db::run('INSERT INTO account_recovery_requests (normalized_mobile,user_id,reason) VALUES (?,?,?)', [$mobile, $uid, $reason]);
        // identical response whether or not the number exists
        self::ok(['message' => 'Request received. Support will contact you to verify your identity.'], 202);
    }
    public static function recover(): void {
        $b = self::body();
        $mobile = Mobile::normalize((string)($b['mobile'] ?? ''));
        if (!$mobile) self::fail(422, 'invalid_mobile', 'Enter a valid mobile number');
        $code = self::str($b, 'recovery_code', 6, 32);
        [$install, $dhash, $label] = self::deviceInput($b);
        if (!Rate::allow('recov:' . Util::ip(), 10, 900) || !Rate::allow("recovm:$mobile", 5, 900)) self::fail(429, 'rate_limited', 'Too many attempts');
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        $req = Db::one("SELECT * FROM account_recovery_requests WHERE normalized_mobile=? AND status='approved'
            AND code_expires_at > UTC_TIMESTAMP() AND recovery_code_hash=? ORDER BY id DESC LIMIT 1 FOR UPDATE", [$mobile, Util::hash(strtoupper($code))]);
        if (!$req || !$req['user_id']) { $pdo->rollBack(); self::fail(401, 'recovery_failed', 'Invalid or expired recovery code'); }
        $uid = (int)$req['user_id'];
        Db::run("UPDATE account_recovery_requests SET status='used' WHERE id=?", [$req['id']]);
        Db::run("UPDATE user_devices SET status='revoked', active_slot=NULL, revoked_at=NOW() WHERE user_id=? AND status='active'", [$uid]);
        Db::run('UPDATE user_sessions SET revoked_at=NOW() WHERE user_id=? AND revoked_at IS NULL', [$uid]);
        $did = Db::insert('INSERT INTO user_devices (user_id,install_id,device_token_hash,device_label) VALUES (?,?,?,?)', [$uid, $install, $dhash, $label]);
        Db::run("UPDATE users SET account_status='active' WHERE id=? AND account_status='recovery_required'", [$uid]);
        $pdo->commit();
        $u = Db::one('SELECT * FROM users WHERE id=?', [$uid]);
        self::ok(['token' => self::newSession($uid, $did), 'user' => self::userPublic($u)]);
    }

    // ---------- authenticated ----------
    public static function logout(): void {
        $u = self::requireUser();
        Db::run('UPDATE user_sessions SET revoked_at=NOW() WHERE id=?', [$u['sid']]);
        self::ok();
    }
    public static function profileGet(): void { self::ok(self::userPublic(self::requireUser())); }
    public static function profilePut(): void {
        $u = self::requireUser();
        $name = self::str(self::body(), 'full_name', 2, 80);
        Db::run('UPDATE users SET full_name=? WHERE id=?', [$name, $u['id']]);
        self::ok(['full_name' => $name]);
    }
    public static function deviceStatus(): void {
        $u = self::requireUser();
        $d = Db::one('SELECT device_label,status,created_at FROM user_devices WHERE id=?', [$u['device_id']]);
        self::ok(['bound' => true, 'device' => $d, 'account_status' => $u['account_status']]);
    }
    public static function deleteRequest(): void {
        $u = self::requireUser();
        Db::run('UPDATE users SET deletion_requested_at=NOW() WHERE id=? AND deletion_requested_at IS NULL', [$u['id']]);
        Util::notify((int)$u['id'], 'system', 'Deletion requested', 'Your account will be reviewed for deletion by support.');
        self::ok(['message' => 'Deletion request recorded. Support will confirm.'], 202);
    }

    private static function referralLink(string $code): string {
        $base = Util::setting('referral_link_base', '');
        if ($base === '') return '';
        return str_contains($base, '{code}') ? str_replace('{code}', $code, $base) : rtrim($base, '/') . '/' . $code;
    }
    public static function referralsMe(): void {
        $u = self::requireUser();
        $s = Db::one("SELECT COUNT(*) total, SUM(status='qualified') qualified FROM referrals WHERE referrer_user_id=?", [$u['id']]);
        $rw = Db::one("SELECT COALESCE(SUM(CASE WHEN status='pending' THEN amount END),0) pending,
                              COALESCE(SUM(CASE WHEN status='approved' THEN amount END),0) approved,
                              COALESCE(SUM(CASE WHEN status='paid' THEN amount END),0) paid
                       FROM referral_rewards WHERE user_id=?", [$u['id']]);
        self::ok(['referral_code' => $u['referral_code'], 'total' => (int)$s['total'], 'qualified' => (int)$s['qualified'],
            'rewards' => $rw, 'reward_per_referral' => Util::setting('referral_reward_amount', '0'),
            'qualifies_on' => Util::setting('referral_qualify_on', 'matched_rides'), 'rides_required' => (int)Util::setting('referral_rides_required', '10'),
            'link' => self::referralLink((string)$u['referral_code'])]);
    }
    public static function referralsHistory(): void {
        $u = self::requireUser();
        self::ok(Db::all("SELECT r.id, r.status, r.created_at, r.qualified_at, SUBSTRING(x.full_name,1,1) initial, rw.status reward_status, rw.amount reward_amount
            FROM referrals r JOIN users x ON x.id=r.referred_user_id LEFT JOIN referral_rewards rw ON rw.referral_id=r.id
            WHERE r.referrer_user_id=? ORDER BY r.id DESC LIMIT 100", [$u['id']]));
    }
    public static function referralValidate(): void {
        if (!Rate::allow('refv:' . Util::ip(), 30, 600)) self::fail(429, 'rate_limited', 'Too many requests');
        $c = strtoupper((string)(self::body()['referral_code'] ?? ''));
        $ok = preg_match('/^[A-Z0-9]{4,12}$/', $c) && Db::val("SELECT 1 FROM users WHERE referral_code=? AND account_status='active'", [$c]);
        self::ok(['valid' => (bool)$ok]);
    }

    public static function defaultRules(): array {
        return ['minFare' => 60, 'maxPickupKm' => 2, 'maxPickupMin' => 8, 'minFarePerKm' => 8,
            'categories' => ['Bike', 'Parcel'], 'hourFrom' => 0, 'hourTo' => 24, 'minRating' => 0,
            'platforms' => ['Rapido' => true, 'Uber' => true, 'Ola' => false, 'Porter' => false]];
    }
    public static function rulesGet(): void {
        $u = self::requireUser();
        $j = Db::val('SELECT rules_json FROM ride_rules WHERE user_id=?', [$u['id']]);
        self::ok($j ? json_decode($j, true) : self::defaultRules());
    }
    public static function rulesPut(): void {
        $u = self::requireUser();
        $b = self::body();
        $num = function (string $k, float $lo, float $hi, $def) use ($b) {
            $v = $b[$k] ?? $def;
            if (!is_numeric($v) || $v < $lo || $v > $hi) self::fail(422, 'invalid_' . $k, "$k must be between $lo and $hi");
            return $v + 0;
        };
        $d = self::defaultRules();
        $r = ['minFare' => $num('minFare', 0, 100000, $d['minFare']), 'maxPickupKm' => $num('maxPickupKm', 0, 100, $d['maxPickupKm']),
            'maxPickupMin' => $num('maxPickupMin', 0, 240, $d['maxPickupMin']), 'minFarePerKm' => $num('minFarePerKm', 0, 1000, $d['minFarePerKm']),
            'hourFrom' => (int)$num('hourFrom', 0, 24, 0), 'hourTo' => (int)$num('hourTo', 0, 24, 24), 'minRating' => $num('minRating', 0, 5, 0)];
        $cats = $b['categories'] ?? $d['categories'];
        if (!is_array($cats) || count($cats) > 10) self::fail(422, 'invalid_categories', 'categories must be a short list');
        $r['categories'] = array_values(array_map(fn($c) => mb_substr((string)$c, 0, 20), $cats));
        $pl = $b['platforms'] ?? $d['platforms'];
        if (!is_array($pl)) self::fail(422, 'invalid_platforms', 'platforms must be an object');
        $r['platforms'] = [];
        foreach (['Rapido', 'Uber', 'Ola', 'Porter'] as $p) $r['platforms'][$p] = (bool)($pl[$p] ?? false);
        Db::run('INSERT INTO ride_rules (user_id,rules_json) VALUES (?,?) ON DUPLICATE KEY UPDATE rules_json=VALUES(rules_json)', [$u['id'], json_encode($r)]);
        self::ok($r);
    }
    public static function eventPost(): void {
        $u = self::requireUser();
        $b = self::body();
        $cid = self::str($b, 'client_event_id', 8, 64);
        $platform = self::str($b, 'platform', 2, 20);
        $out = $b['outcome'] ?? '';
        if (!in_array($out, ['MATCHED', 'ACCEPT_SIM', 'REJECTED', 'SKIPPED'], true)) self::fail(422, 'invalid_outcome', 'outcome invalid');
        $ride = is_array($b['ride'] ?? null) ? $b['ride'] : [];
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        $id = Db::insert('INSERT IGNORE INTO ride_events (user_id,client_event_id,platform,simulated,payload) VALUES (?,?,?,?,?)',
            [$u['id'], $cid, $platform, !empty($b['simulated']) ? 1 : 0, json_encode($ride)]);
        if ($id > 0) {
            $micros = isset($b['eval_micros']) && is_numeric($b['eval_micros']) ? max(0, (int)$b['eval_micros']) : null;
            Db::run('INSERT INTO ride_evaluations (ride_event_id,outcome,reason,eval_micros) VALUES (?,?,?,?)',
                [$id, $out, mb_substr((string)($b['reason'] ?? ''), 0, 500), $micros]);
        }
        $pdo->commit();
        if ($id > 0 && empty($b['simulated']) && in_array($out, ['MATCHED', 'ACCEPT_SIM'], true)) Referral::checkRides((int)$u['id']);
        self::ok(['stored' => $id > 0], $id > 0 ? 201 : 200);
    }
    public static function rideHistory(): void {
        $u = self::requireUser();
        self::ok(Db::all('SELECT e.id,e.platform,e.simulated,e.payload ride,e.created_at,v.outcome,v.reason,v.eval_micros
            FROM ride_events e JOIN ride_evaluations v ON v.ride_event_id=e.id WHERE e.user_id=? ORDER BY e.id DESC LIMIT ' . (self::hasPremium((int)$u['id']) ? 200 : 20), [$u['id']]));
    }
    public static function automationGet(): void {
        $u = self::requireUser();
        self::ok(['events' => Db::all('SELECT event_text,created_at FROM automation_events WHERE user_id=? ORDER BY id DESC LIMIT 50', [$u['id']]),
            'real_platform_automation' => false,
            'note' => 'Server stores simulation events only. No control of Rapido/Uber/Ola/Porter apps.']);
    }
    public static function automationPost(): void {
        $u = self::requireUser();
        $t = self::str(self::body(), 'event_text', 1, 200);
        Db::run('INSERT INTO automation_events (user_id,event_text) VALUES (?,?)', [$u['id'], $t]);
        self::ok([], 201);
    }

    public static function plans(): void {
        self::ok(Db::all('SELECT id,code,name,price,currency,duration_days,features,trial_days,discount_percent,promo_text
            FROM subscription_plans WHERE is_active=1 ORDER BY sort_order,id'));
    }
    public static function subscription(): void {
        $u = self::requireUser();
        $s = Db::one("SELECT s.status,s.starts_at,s.ends_at,p.code plan_code,p.name plan_name FROM user_subscriptions s JOIN subscription_plans p ON p.id=s.plan_id
            WHERE s.user_id=? AND s.status='active' AND s.ends_at > UTC_TIMESTAMP() ORDER BY s.ends_at DESC LIMIT 1", [$u['id']]);
        self::ok($s ?: ['status' => 'none', 'plan_code' => 'free']);
    }
    public static function gatewayConfigured(string $g): bool {
        return $g === 'razorpay'
            ? Secrets::get('RAZORPAY_KEY_ID') !== '' && Secrets::get('RAZORPAY_KEY_SECRET') !== ''
            : Secrets::get('CASHFREE_APP_ID') !== '' && Secrets::get('CASHFREE_SECRET_KEY') !== '' && Secrets::get('CASHFREE_API_VERSION') !== '';
    }
    public static function gateways(): void {
        $def = Util::setting('default_gateway', 'razorpay');
        $out = [];
        foreach (['razorpay' => 'Razorpay', 'cashfree' => 'Cashfree'] as $c => $n) {
            $out[] = ['code' => $c, 'name' => $n, 'enabled' => Util::setting("gateway_{$c}_enabled", '0') === '1',
                'configured' => self::gatewayConfigured($c), 'is_default' => $def === $c];
        }
        self::ok(['gateways' => $out, 'allow_choice' => Util::setting('allow_gateway_choice', '1') === '1']);
    }
    public static function hasPremium(int $uid): bool {
        return (bool)Db::val("SELECT 1 FROM user_subscriptions s JOIN subscription_plans p ON p.id=s.plan_id
            WHERE s.user_id=? AND s.status='active' AND s.ends_at > UTC_TIMESTAMP() AND p.price > 0 LIMIT 1", [$uid]);
    }
    /** Creates a Cashfree order. Returns the response data, or null if Cashfree could not be reached / refused. */
    private static function createCashfreeOrder(array $u, array $plan): ?array {
        $amount = round((float)$plan['price'] * (1 - (float)$plan['discount_percent'] / 100), 2);
        if ($amount < 1) self::fail(422, 'amount_too_small', 'Amount below the gateway minimum');
        $orderId = 'rpm_' . $u['id'] . '_' . time() . '_' . bin2hex(random_bytes(3));
        $phone = preg_replace('/^\\+91/', '', (string)$u['normalized_mobile_number']);
        [$http, $o] = Cashfree::request('POST', '/orders', [
            'order_id' => $orderId, 'order_amount' => $amount, 'order_currency' => $plan['currency'],
            'customer_details' => ['customer_id' => 'u' . $u['id'], 'customer_phone' => $phone, 'customer_email' => $u['email']],
            'order_note' => 'RidePro ' . $plan['code']]);
        if ($http !== 200 || !is_array($o) || empty($o['payment_session_id'])) { error_log('[cashfree] create order failed http=' . $http); return null; }
        Db::run('INSERT INTO payment_transactions (user_id,plan_id,provider,provider_order_id,amount,currency) VALUES (?,?,?,?,?,?)',
            [$u['id'], $plan['id'], 'cashfree', $orderId, $amount, $plan['currency']]);
        return ['gateway' => 'cashfree', 'order_id' => $orderId, 'payment_session_id' => $o['payment_session_id'],
            'environment' => Secrets::get('CASHFREE_ENV', 'sandbox') === 'production' ? 'production' : 'sandbox'];
    }
    private static function createRazorpayOrder(array $u, array $plan): ?array {
        $kid = Secrets::get('RAZORPAY_KEY_ID'); $ks = Secrets::get('RAZORPAY_KEY_SECRET');
        $amountPaise = (int)round((float)$plan['price'] * 100 * (1 - (float)$plan['discount_percent'] / 100));
        $ch = curl_init('https://api.razorpay.com/v1/orders');
        curl_setopt_array($ch, [CURLOPT_POST => true, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 15, CURLOPT_USERPWD => "$kid:$ks",
            CURLOPT_HTTPHEADER => ['Content-Type: application/json'],
            CURLOPT_POSTFIELDS => json_encode(['amount' => $amountPaise, 'currency' => $plan['currency'], 'receipt' => 'rpm_' . $u['id'] . '_' . time(),
                'notes' => ['user_id' => (string)$u['id'], 'plan_id' => (string)$plan['id']]])]);
        $res = curl_exec($ch); $http = curl_getinfo($ch, CURLINFO_HTTP_CODE); curl_close($ch);
        $o = is_string($res) ? json_decode($res, true) : null;
        if ($http !== 200 || !is_array($o) || empty($o['id'])) { error_log('[razorpay] create order failed http=' . $http); return null; }
        Db::run('INSERT INTO payment_transactions (user_id,plan_id,provider,provider_order_id,amount,currency) VALUES (?,?,?,?,?,?)',
            [$u['id'], $plan['id'], 'razorpay', $o['id'], $amountPaise / 100, $plan['currency']]);
        return ['gateway' => 'razorpay', 'order_id' => $o['id'], 'amount' => $amountPaise, 'currency' => $plan['currency'], 'key_id' => $kid];
    }
    /** Asks Cashfree itself for the order status and activates only if PAID and the amount matches. */
    private static function confirmCashfree(string $orderId, ?int $userId, ?string $eventId): string {
        [$http, $o] = Cashfree::request('GET', '/orders/' . rawurlencode($orderId));
        if ($http !== 200 || !is_array($o)) return 'gateway_unreachable';
        if (($o['order_status'] ?? '') !== 'PAID') return 'pending:' . substr((string)($o['order_status'] ?? 'UNKNOWN'), 0, 30);
        $paise = (int)round((float)($o['order_amount'] ?? 0) * 100);
        return Billing::activate($orderId, 'cf_' . (string)($o['cf_order_id'] ?? $orderId), $paise, $eventId, $userId, 'cashfree');
    }
    public static function webhookCashfree(): void {
        $ts = $_SERVER['HTTP_X_WEBHOOK_TIMESTAMP'] ?? ''; $sig = $_SERVER['HTTP_X_WEBHOOK_SIGNATURE'] ?? '';
        $log = function (string $res, bool $valid, ?string $type = null) {
            Db::run('INSERT INTO webhook_logs (provider,event_id,event_type,signature_valid,result,ip) VALUES (?,?,?,?,?,?)', ['cashfree', null, $type, $valid ? 1 : 0, $res, Util::ip()]);
        };
        if (!Util::verifyCashfreeSignature($ts, self::$raw, $sig, Cashfree::secretForWebhook())) { $log('bad_signature', false); self::fail(400, 'bad_signature', 'Signature verification failed'); }
        $ev = json_decode(self::$raw, true);
        $type = is_array($ev) ? substr((string)($ev['type'] ?? ''), 0, 60) : null;
        // Payload shape per Cashfree's webhook docs is not re-checked here; we only read the order id and
        // then confirm everything (paid, amount) with Cashfree's own Get Order API.
        $orderId = is_array($ev) ? (string)($ev['data']['order']['order_id'] ?? '') : '';
        if ($orderId === '') { $log('no_order_id', true, $type); self::ok(['ignored' => true]); }
        $res = self::confirmCashfree($orderId, null, null);
        $log(substr($res, 0, 40), true, $type);
        self::ok(['result' => $res]);
    }
    /** Tries the customer's/default gateway first and automatically falls back to the other one if it fails. */
    public static function checkout(): void {
        $u = self::requireUser();
        $b = self::body();
        $plan = Db::one('SELECT * FROM subscription_plans WHERE id=? AND is_active=1', [(int)($b['plan_id'] ?? 0)]);
        if (!$plan) self::fail(404, 'plan_not_found', 'Plan not found');
        if ((float)$plan['price'] <= 0) self::fail(422, 'free_plan', 'This plan is free');
        $def = Util::setting('default_gateway', 'razorpay');
        $pref = (string)($b['gateway'] ?? $def);
        if (Util::setting('allow_gateway_choice', '1') !== '1') $pref = $def;
        if (!in_array($pref, ['razorpay', 'cashfree'], true)) self::fail(422, 'invalid_gateway', 'Unknown payment gateway');
        $order = $pref === 'razorpay' ? ['razorpay', 'cashfree'] : ['cashfree', 'razorpay'];
        $enabled = 0; $ready = 0;
        foreach ($order as $gw) {
            if (Util::setting("gateway_{$gw}_enabled", '0') !== '1') continue;
            $enabled++;
            if (!self::gatewayConfigured($gw)) continue;
            $ready++;
            $data = $gw === 'razorpay' ? self::createRazorpayOrder($u, $plan) : self::createCashfreeOrder($u, $plan);
            if ($data) { $data['fallback'] = $gw !== $pref; self::ok($data, 201); }
        }
        if ($enabled === 0) self::fail(422, 'gateway_disabled', 'Online payment is switched off by the admin');
        if ($ready === 0) self::fail(503, 'payments_not_configured', 'Payment gateway is not set up yet. Please try later.');
        self::fail(502, 'gateway_error', 'Payment gateways are not responding right now. Please try again in a few minutes.');
    }
    public static function webhook(): void {
        $secret = Secrets::get('RAZORPAY_WEBHOOK_SECRET');
        $sig = $_SERVER['HTTP_X_RAZORPAY_SIGNATURE'] ?? '';
        $eventId = $_SERVER['HTTP_X_RAZORPAY_EVENT_ID'] ?? '';
        $log = function (string $res, bool $valid, ?string $type = null) use ($eventId) {
            Db::run('INSERT INTO webhook_logs (provider,event_id,event_type,signature_valid,result,ip) VALUES (?,?,?,?,?,?)',
                ['razorpay', $eventId ?: null, $type, $valid ? 1 : 0, $res, Util::ip()]);
        };
        if (!Util::verifySignature(self::$raw, $sig, $secret)) { $log('bad_signature', false); self::fail(400, 'bad_signature', 'Signature verification failed'); }
        $ev = json_decode(self::$raw, true);
        if (!is_array($ev) || ($ev['event'] ?? '') !== 'payment.captured') { $log('ignored', true, is_array($ev) ? substr((string)($ev['event'] ?? ''), 0, 60) : null); self::ok(['ignored' => true]); }
        $pay = $ev['payload']['payment']['entity'] ?? [];
        $orderId = (string)($pay['order_id'] ?? ''); $payId = (string)($pay['id'] ?? ''); $amt = (int)($pay['amount'] ?? 0);
        $res = Billing::activate($orderId, $payId, $amt, $eventId ?: null);
        $log($res, true, 'payment.captured');
        if ($res === 'amount_mismatch') self::fail(400, 'amount_mismatch', 'Amount does not match order');
        self::ok([$res => true]);
    }
    /** App calls this after Razorpay Checkout returns. The server re-computes the signature itself; the app's "success" alone activates nothing. */
    public static function verifyPayment(): void {
        $u = self::requireUser();
        $b = self::body();
        if (($b['gateway'] ?? '') === 'cashfree') {
            if (!Rate::allow('verify:' . $u['id'], 40, 600)) self::fail(429, 'rate_limited', 'Too many attempts');
            $oid = self::str($b, 'order_id', 5, 80);
            if (!Db::val("SELECT 1 FROM payment_transactions WHERE provider='cashfree' AND provider_order_id=? AND user_id=?", [$oid, $u['id']])) self::fail(404, 'order_not_found', 'Order not found');
            $res = self::confirmCashfree($oid, (int)$u['id'], null);
            if ($res === 'processed' || $res === 'duplicate') self::ok(['status' => 'paid']);
            if (str_starts_with($res, 'pending:') || $res === 'gateway_unreachable') self::ok(['status' => 'pending', 'detail' => $res], 202);
            self::fail(400, 'verify_failed', 'Payment could not be confirmed (' . $res . ')');
        }
        $order = self::str($b, 'razorpay_order_id', 5, 80); $pay = self::str($b, 'razorpay_payment_id', 5, 80); $sig = self::str($b, 'razorpay_signature', 20, 200);
        if (!Rate::allow('verify:' . $u['id'], 20, 600)) self::fail(429, 'rate_limited', 'Too many attempts');
        if (!Util::verifyCheckoutSignature($order, $pay, $sig, Secrets::get('RAZORPAY_KEY_SECRET'))) self::fail(400, 'bad_signature', 'Payment signature could not be verified');
        $res = Billing::activate($order, $pay, null, null, (int)$u['id']);
        if ($res === 'unknown_order' || $res === 'wrong_user') self::fail(404, 'order_not_found', 'Order not found');
        self::ok(['status' => $res]);
    }
    public static function payments(): void {
        $u = self::requireUser();
        self::ok(Db::all('SELECT t.id,p.name plan,t.amount,t.currency,t.status,t.created_at,t.verified_at FROM payment_transactions t JOIN subscription_plans p ON p.id=t.plan_id WHERE t.user_id=? ORDER BY t.id DESC LIMIT 100', [$u['id']]));
    }
    public static function notifications(): void {
        $u = self::requireUser();
        self::ok(Db::all('SELECT id,category,title,body,read_at,created_at FROM user_notifications WHERE user_id=? ORDER BY id DESC LIMIT 100', [$u['id']]));
    }
    public static function notificationRead(int $id): void {
        $u = self::requireUser();
        Db::run('UPDATE user_notifications SET read_at=NOW() WHERE id=? AND user_id=? AND read_at IS NULL', [$id, $u['id']]);
        self::ok();
    }
    public static function ticketsGet(): void {
        $u = self::requireUser();
        $t = Db::all('SELECT id,subject,status,created_at,updated_at FROM support_tickets WHERE user_id=? ORDER BY id DESC LIMIT 50', [$u['id']]);
        foreach ($t as &$x) $x['messages'] = Db::all('SELECT sender,body,created_at FROM support_messages WHERE ticket_id=? ORDER BY id', [$x['id']]);
        self::ok($t);
    }
    public static function ticketCreate(): void {
        $u = self::requireUser();
        if (!Rate::allow('tk:' . $u['id'], 10, 3600)) self::fail(429, 'rate_limited', 'Too many tickets');
        $b = self::body();
        $subj = self::str($b, 'subject', 3, 120); $msg = self::str($b, 'message', 5, 2000);
        $id = Db::insert('INSERT INTO support_tickets (user_id,subject) VALUES (?,?)', [$u['id'], $subj]);
        Db::run("INSERT INTO support_messages (ticket_id,sender,body) VALUES (?,'user',?)", [$id, $msg]);
        self::ok(['id' => $id], 201);
    }
    public static function ticketReply(int $id): void {
        $u = self::requireUser();
        $msg = self::str(self::body(), 'message', 1, 2000);
        if (!Db::val('SELECT 1 FROM support_tickets WHERE id=? AND user_id=? AND status<>\'closed\'', [$id, $u['id']])) self::fail(404, 'ticket_not_found', 'Ticket not found or closed');
        Db::run("INSERT INTO support_messages (ticket_id,sender,body) VALUES (?,'user',?)", [$id, $msg]);
        Db::run("UPDATE support_tickets SET status='open' WHERE id=?", [$id]);
        self::ok([], 201);
    }

    // ---------- router ----------
    public static function routes(): array {
        return [
            ['GET', '#^app-config$#', fn() => self::appConfig()],
            ['POST', '#^auth/register$#', fn() => self::register()],
            ['POST', '#^auth/device-check$#', fn() => self::deviceCheck()],
            ['POST', '#^auth/login$#', fn() => self::login()],
            ['POST', '#^auth/recover$#', fn() => self::recover()],
            ['POST', '#^auth/logout$#', fn() => self::logout()],
            ['POST', '#^account-recovery$#', fn() => self::recoveryRequest()],
            ['GET', '#^profile$#', fn() => self::profileGet()],
            ['PUT', '#^profile$#', fn() => self::profilePut()],
            ['GET', '#^device-status$#', fn() => self::deviceStatus()],
            ['POST', '#^delete-account-request$#', fn() => self::deleteRequest()],
            ['GET', '#^referrals/me$#', fn() => self::referralsMe()],
            ['GET', '#^referrals/history$#', fn() => self::referralsHistory()],
            ['POST', '#^referrals/validate$#', fn() => self::referralValidate()],
            ['GET', '#^ride-rules$#', fn() => self::rulesGet()],
            ['PUT', '#^ride-rules$#', fn() => self::rulesPut()],
            ['POST', '#^ride-events$#', fn() => self::eventPost()],
            ['GET', '#^ride-history$#', fn() => self::rideHistory()],
            ['GET', '#^automation-status$#', fn() => self::automationGet()],
            ['POST', '#^automation-status$#', fn() => self::automationPost()],
            ['GET', '#^subscription-plans$#', fn() => self::plans()],
            ['GET', '#^payment-gateways$#', fn() => self::gateways()],
            ['GET', '#^subscription$#', fn() => self::subscription()],
            ['POST', '#^subscription/checkout$#', fn() => self::checkout()],
            ['POST', '#^payments/webhook$#', fn() => self::webhook()],
            ['POST', '#^payments/webhook/cashfree$#', fn() => self::webhookCashfree()],
            ['POST', '#^subscription/verify$#', fn() => self::verifyPayment()],
            ['GET', '#^payment-history$#', fn() => self::payments()],
            ['GET', '#^notifications$#', fn() => self::notifications()],
            ['POST', '#^notifications/(\d+)/read$#', fn($m) => self::notificationRead((int)$m[1])],
            ['GET', '#^support-tickets$#', fn() => self::ticketsGet()],
            ['POST', '#^support-tickets$#', fn() => self::ticketCreate()],
            ['POST', '#^support-tickets/(\d+)/messages$#', fn($m) => self::ticketReply((int)$m[1])],
        ];
    }
    public static function dispatch(string $method, string $path, string $raw): void {
        self::$raw = $raw;
        try {
            if ($method === 'OPTIONS') { http_response_code(204); exit; }
            $path = trim($path, '/');
            foreach (self::routes() as [$m, $re, $fn]) {
                if ($m === $method && preg_match($re, $path, $mm)) { $fn($mm); return; }
            }
            self::fail(404, 'not_found', 'Unknown endpoint');
        } catch (ApiError $e) {
            self::json($e->status, ['ok' => false, 'error' => ['code' => $e->codeName, 'message' => $e->getMessage()]]);
        } catch (Throwable $e) {
            error_log('[api] ' . $e);
            self::json(500, ['ok' => false, 'error' => ['code' => 'server_error', 'message' => 'Something went wrong']]);
        }
    }
}
