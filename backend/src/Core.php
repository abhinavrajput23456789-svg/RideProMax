<?php
declare(strict_types=1);

final class Env {
    private static array $v = [];
    public static function load(string $file): void {
        if (!is_file($file)) return;
        foreach (file($file, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES) as $l) {
            $l = trim($l);
            if ($l === '' || $l[0] === '#' || !str_contains($l, '=')) continue;
            [$k, $val] = explode('=', $l, 2);
            self::$v[trim($k)] = trim($val, " \t\"'");
        }
    }
    public static function get(string $k, string $d = ''): string {
        if (isset(self::$v[$k])) return self::$v[$k];
        $e = getenv($k);
        return $e === false ? $d : (string)$e;
    }
}

/** Encrypted key store (AES-256-GCM). Keys entered in the admin panel live in app_settings as sec_*; .env is the fallback. */
final class Secrets {
    private static array $cache = [];
    private static function key(): string {
        $k = Env::get('APP_KEY');
        if ($k === '') {
            $dir = dirname(__DIR__) . '/storage';
            $f = $dir . '/app.key';
            if (!is_file($f)) {
                @mkdir($dir, 0700, true);
                @file_put_contents($f, bin2hex(random_bytes(32)));
                @file_put_contents($dir . '/.htaccess', "Require all denied\nDeny from all\n");
                @chmod($f, 0600);
            }
            $k = is_file($f) ? trim((string)file_get_contents($f)) : '';
        }
        if ($k === '') throw new RuntimeException('Cannot store keys: backend/storage is not writable. Set APP_KEY in .env instead.');
        return hash('sha256', $k, true);
    }
    public static function encrypt(string $plain, string $key): string {
        $iv = random_bytes(12);
        $c = openssl_encrypt($plain, 'aes-256-gcm', $key, OPENSSL_RAW_DATA, $iv, $tag);
        return base64_encode($iv . $tag . $c);
    }
    public static function decrypt(string $blob, string $key): string {
        $raw = base64_decode($blob, true);
        if ($raw === false || strlen($raw) < 29) return '';
        $p = openssl_decrypt(substr($raw, 28), 'aes-256-gcm', $key, OPENSSL_RAW_DATA, substr($raw, 0, 12), substr($raw, 12, 16));
        return $p === false ? '' : $p;
    }
    public static function set(string $name, string $value): void {
        $v = $value === '' ? '' : self::encrypt($value, self::key());
        Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', ['sec_' . $name, $v]);
        unset(self::$cache[$name]);
    }
    /** Value saved in the admin panel, else the .env value. */
    public static function get(string $name, string $default = ''): string {
        if (isset(self::$cache[$name])) return self::$cache[$name];
        $v = '';
        try {
            $blob = (string)Db::val('SELECT v FROM app_settings WHERE k=?', ['sec_' . $name]);
            if ($blob !== '') $v = self::decrypt($blob, self::key());
        } catch (Throwable $e) { $v = ''; }
        if ($v === '') $v = Env::get($name, $default);
        return self::$cache[$name] = $v;
    }
    public static function has(string $name): bool { return self::get($name) !== ''; }
    public static function mask(string $v): string { return $v === '' ? '' : (strlen($v) <= 8 ? '••••' : substr($v, 0, 3) . '••••' . substr($v, -3)); }
}

/** Draft legal texts shown in the app until the admin edits them. Have a lawyer review before launch. */
final class Legal {
    public const TERMS = "Terms & Conditions\n\n1. RidePro helps ride partners by alerting them when a ride offer matches rules they set. It does not accept, tap or control any other app. You accept rides yourself.\n2. You are responsible for following the terms of every ride app you use with RidePro.\n3. One account per mobile number, linked to one phone. Do not share your account.\n4. Plans and prices are shown in the app. A plan starts only after payment is confirmed. Refunds follow the Refund policy.\n5. Referral rewards are set by RidePro, may change, and are paid only when the stated conditions are met. Fake or self referrals are not rewarded.\n6. We may suspend accounts that misuse the service.\n7. The service is provided as is. We are not responsible for rides missed or earnings lost.\n8. Contact support from the Help screen for any issue.";
    public const PRIVACY = "Privacy Policy\n\nWhat we collect: name, mobile number, email, phone model, your ride rules, the result of each ride check (fare, distances, category, matched or not), and payment status.\n\nPermissions: Location is used to show your position. Accessibility and Notification access are used only to read ride offers from the Rapido and Uber driver apps. Text from the screen or notifications is not stored or uploaded; only the numbers needed for your rules and the decision are kept. Notifications from other apps are ignored.\n\nWe do not sell your data. Payments are handled by Razorpay / Cashfree; we do not see your card or UPI details.\n\nYou can switch any permission off in Android settings, and request deletion of your account from Profile.";
    public const REFUND = "Refund Policy\n\nSubscription payments are generally non-refundable once a plan is active. If you were charged but the plan did not activate, contact support with your payment reference and we will fix or refund it.";
}

final class Db {
    private static ?PDO $p = null;
    public static function pdo(): PDO {
        if (self::$p) return self::$p;
        $dsn = 'mysql:host=' . Env::get('DB_HOST', '127.0.0.1') . ';port=' . (int)Env::get('DB_PORT', '3306') . ';dbname=' . Env::get('DB_NAME') . ';charset=utf8mb4';
        $pass = Env::get('DB_PASSWORD', Env::get('DB_PASS'));
        self::$p = new PDO($dsn, Env::get('DB_USER'), $pass, [
            PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
            PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
            PDO::ATTR_EMULATE_PREPARES => false,
        ]);
        self::$p->exec("SET time_zone = '+00:00'");
        return self::$p;
    }
    public static function all(string $sql, array $a = []): array { $s = self::pdo()->prepare($sql); $s->execute($a); return $s->fetchAll(); }
    public static function one(string $sql, array $a = []): ?array { $s = self::pdo()->prepare($sql); $s->execute($a); $r = $s->fetch(); return $r === false ? null : $r; }
    public static function run(string $sql, array $a = []): int { $s = self::pdo()->prepare($sql); $s->execute($a); return $s->rowCount(); }
    public static function insert(string $sql, array $a = []): int { self::run($sql, $a); return (int)self::pdo()->lastInsertId(); }
    public static function val(string $sql, array $a = []) { $r = self::one($sql, $a); return $r ? reset($r) : null; }
}

final class Mobile {
    /** Indian mobile -> +91XXXXXXXXXX, or null if invalid. Same rule as the Android app. */
    public static function normalize(string $raw): ?string {
        $d = preg_replace('/[^0-9]/', '', $raw) ?? '';
        if (strlen($d) === 12 && str_starts_with($d, '91')) $d = substr($d, 2);
        elseif (strlen($d) === 11 && $d[0] === '0') $d = substr($d, 1);
        if (!preg_match('/^[6-9][0-9]{9}$/', $d)) return null;
        return '+91' . $d;
    }
}

final class Email {
    /** Lower-cased email if syntactically valid, else null. */
    public static function normalize(string $raw): ?string {
        $e = strtolower(trim($raw));
        if (strlen($e) > 190 || !filter_var($e, FILTER_VALIDATE_EMAIL)) return null;
        return $e;
    }
}

final class Rate {
    /** Returns true if the call is allowed. Atomic via a single upsert. */
    public static function allow(string $bucket, int $max, int $windowSec): bool {
        $b = substr($bucket, 0, 120);
        Db::run('INSERT INTO rate_limits (bucket,hits,window_start) VALUES (?,1,UTC_TIMESTAMP())
                 ON DUPLICATE KEY UPDATE
                   hits = IF(window_start < UTC_TIMESTAMP() - INTERVAL ? SECOND, 1, hits + 1),
                   window_start = IF(window_start < UTC_TIMESTAMP() - INTERVAL ? SECOND, UTC_TIMESTAMP(), window_start)',
            [$b, $windowSec, $windowSec]);
        return (int)Db::val('SELECT hits FROM rate_limits WHERE bucket=?', [$b]) <= $max;
    }
}

final class Util {
    public static function token(): string { return bin2hex(random_bytes(32)); }
    public static function hash(string $s): string { return hash('sha256', $s); }
    public static function ip(): string { return substr($_SERVER['REMOTE_ADDR'] ?? '', 0, 45); }
    public static function refCode(): string {
        $a = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
        $c = 'RP';
        for ($i = 0; $i < 6; $i++) $c .= $a[random_int(0, strlen($a) - 1)];
        return $c;
    }
    /** Razorpay-style webhook check: hex HMAC-SHA256 of the RAW body. Constant-time compare. */
    public static function verifySignature(string $rawBody, string $signature, string $secret): bool {
        if ($secret === '' || $signature === '') return false;
        return hash_equals(hash_hmac('sha256', $rawBody, $secret), $signature);
    }
    /** Razorpay Checkout signature (official formula): hex HMAC-SHA256 of "order_id|payment_id" with the key secret. */
    public static function verifyCheckoutSignature(string $orderId, string $paymentId, string $signature, string $secret): bool {
        if ($secret === '' || $orderId === '' || $paymentId === '' || $signature === '') return false;
        return hash_equals(hash_hmac('sha256', $orderId . '|' . $paymentId, $secret), $signature);
    }
    /** Cashfree webhook signature (official): base64( HMAC-SHA256( timestamp . rawBody, clientSecret ) ). */
    public static function verifyCashfreeSignature(string $timestamp, string $rawBody, string $signature, string $secret): bool {
        if ($secret === '' || $timestamp === '' || $signature === '') return false;
        return hash_equals(base64_encode(hash_hmac('sha256', $timestamp . $rawBody, $secret, true)), $signature);
    }
    public static function setting(string $k, string $d = ''): string {
        $v = Db::val('SELECT v FROM app_settings WHERE k=?', [$k]);
        return $v === null ? $d : (string)$v;
    }
    public static function audit(?int $adminId, string $action, ?string $type = null, $id = null, array $details = []): void {
        Db::run('INSERT INTO admin_audit_logs (admin_id,action,target_type,target_id,details,ip) VALUES (?,?,?,?,?,?)',
            [$adminId, $action, $type, $id === null ? null : (string)$id, json_encode($details), self::ip()]);
    }
    public static function notify(int $uid, string $cat, string $title, string $body): void {
        Db::run('INSERT INTO user_notifications (user_id,category,title,body) VALUES (?,?,?,?)', [$uid, $cat, $title, $body]);
    }
}

/** Referral + reward logic, shared by API and admin. */
final class Referral {
    public static function qualify(int $referredUserId, string $trigger): void {
        $mode = Util::setting('referral_qualify_on', 'paid_subscription');
        if ($mode !== $trigger) return;
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        try {
            $r = Db::one("SELECT * FROM referrals WHERE referred_user_id=? AND status='registered' FOR UPDATE", [$referredUserId]);
            if ($r) {
                Db::run("UPDATE referrals SET status='qualified', qualified_at=NOW() WHERE id=?", [$r['id']]);
                $amt = number_format((float)Util::setting('referral_reward_amount', '0'), 2, '.', '');
                if ((float)$amt > 0) {
                    // UNIQUE(referral_id) makes a duplicate claim impossible
                    $rid = Db::insert('INSERT IGNORE INTO referral_rewards (referral_id,user_id,amount) VALUES (?,?,?)', [$r['id'], $r['referrer_user_id'], $amt]);
                    if ($rid > 0) {
                        Db::run("INSERT INTO reward_ledger (reward_id,user_id,entry_type,amount,actor) VALUES (?,?,'created',?, 'system')", [$rid, $r['referrer_user_id'], $amt]);
                        Util::notify((int)$r['referrer_user_id'], 'referral', 'Referral qualified', 'Your referral reward is pending admin approval.');
                    }
                }
            }
            $pdo->commit();
        } catch (Throwable $e) { $pdo->rollBack(); throw $e; }
    }
    /** Called after a real MATCHED ride is stored: qualifies the referral once the referred user has enough matched rides. */
    public static function checkRides(int $userId): void {
        if (Util::setting('referral_qualify_on', 'matched_rides') !== 'matched_rides') return;
        $need = max(1, (int)Util::setting('referral_rides_required', '10'));
        if (!Db::val("SELECT 1 FROM referrals WHERE referred_user_id=? AND status='registered'", [$userId])) return;
        $n = (int)Db::val("SELECT COUNT(*) FROM ride_events e JOIN ride_evaluations v ON v.ride_event_id=e.id WHERE e.user_id=? AND e.simulated=0 AND v.outcome IN ('MATCHED','ACCEPT_SIM')", [$userId]);
        if ($n >= $need) self::qualify($userId, 'matched_rides');
    }
    public static function review(int $rewardId, string $to, int $adminId, string $note = ''): bool {
        if (!in_array($to, ['approved', 'rejected', 'paid'], true)) return false;
        $allowed = ['approved' => ['pending'], 'rejected' => ['pending', 'approved'], 'paid' => ['approved']];
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        try {
            $r = Db::one('SELECT * FROM referral_rewards WHERE id=? FOR UPDATE', [$rewardId]);
            if (!$r || !in_array($r['status'], $allowed[$to], true)) { $pdo->rollBack(); return false; }
            Db::run('UPDATE referral_rewards SET status=?, reviewed_by_admin_id=?, reviewed_at=NOW() WHERE id=?', [$to, $adminId, $rewardId]);
            Db::run('INSERT INTO reward_ledger (reward_id,user_id,entry_type,amount,actor,note) VALUES (?,?,?,?,?,?)',
                [$rewardId, $r['user_id'], $to, $r['amount'], 'admin:' . $adminId, $note ?: null]);
            Util::audit($adminId, 'reward_' . $to, 'reward', $rewardId, ['amount' => $r['amount']]);
            $pdo->commit();
            return true;
        } catch (Throwable $e) { $pdo->rollBack(); throw $e; }
    }
}

/** Marks a gateway order paid and activates the subscription exactly once (idempotent, row-locked). */
final class Billing {
    /** @return string processed | duplicate | unknown_order | amount_mismatch | wrong_user */
    public static function activate(string $orderId, string $payId, ?int $amountPaise, ?string $eventId, ?int $userId = null, string $provider = 'razorpay'): string {
        $pdo = Db::pdo();
        $pdo->beginTransaction();
        try {
            $t = Db::one("SELECT * FROM payment_transactions WHERE provider=? AND provider_order_id=? FOR UPDATE", [$provider, $orderId]);
            if (!$t) { $pdo->rollBack(); return 'unknown_order'; }
            if ($userId !== null && (int)$t['user_id'] !== $userId) { $pdo->rollBack(); return 'wrong_user'; }
            if ($t['status'] === 'verified') { $pdo->rollBack(); return 'duplicate'; }
            if ($amountPaise !== null && (int)round((float)$t['amount'] * 100) !== $amountPaise) { $pdo->rollBack(); return 'amount_mismatch'; }
            $plan = Db::one('SELECT * FROM subscription_plans WHERE id=?', [$t['plan_id']]);
            Db::run("UPDATE payment_transactions SET status='verified', provider_payment_id=?, webhook_event_id=?, verified_at=NOW() WHERE id=?", [$payId, $eventId, $t['id']]);
            // extend from the end of a still-active subscription, otherwise from now
            $start = Db::val("SELECT GREATEST(UTC_TIMESTAMP(), COALESCE(MAX(ends_at), UTC_TIMESTAMP())) FROM user_subscriptions WHERE user_id=? AND status='active'", [$t['user_id']]);
            Db::run('INSERT INTO user_subscriptions (user_id,plan_id,starts_at,ends_at,source_txn_id) VALUES (?,?,?, ? + INTERVAL ? DAY,?)',
                [$t['user_id'], $t['plan_id'], $start, $start, (int)$plan['duration_days'], $t['id']]);
            $pdo->commit();
        } catch (Throwable $e) { if ($pdo->inTransaction()) $pdo->rollBack(); throw $e; }
        Util::notify((int)$t['user_id'], 'subscription', 'Subscription active', $plan['name'] . ' is now active.');
        Referral::qualify((int)$t['user_id'], 'paid_subscription');
        return 'processed';
    }
}

/** Cashfree PG REST calls (endpoints and headers per Cashfree's current docs). */
final class Cashfree {
    public static function base(): string {
        return Secrets::get('CASHFREE_ENV', 'sandbox') === 'production' ? 'https://api.cashfree.com/pg' : 'https://sandbox.cashfree.com/pg';
    }
    public static function secretForWebhook(): string {
        $w = Secrets::get('CASHFREE_WEBHOOK_SECRET');
        return $w !== '' ? $w : Secrets::get('CASHFREE_SECRET_KEY');
    }
    /** @return array{0:int,1:?array} [httpStatus, decodedJson] */
    public static function request(string $method, string $path, ?array $body = null): array {
        $ch = curl_init(self::base() . $path);
        $h = ['Content-Type: application/json', 'Accept: application/json',
            'x-client-id: ' . Secrets::get('CASHFREE_APP_ID'), 'x-client-secret: ' . Secrets::get('CASHFREE_SECRET_KEY'),
            'x-api-version: ' . Secrets::get('CASHFREE_API_VERSION')];
        curl_setopt_array($ch, [CURLOPT_CUSTOMREQUEST => $method, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 15, CURLOPT_HTTPHEADER => $h]);
        if ($body !== null) curl_setopt($ch, CURLOPT_POSTFIELDS, json_encode($body));
        $res = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);
        $j = is_string($res) ? json_decode($res, true) : null;
        return [$code, is_array($j) ? $j : null];
    }
}
