<?php
declare(strict_types=1);
// RidePro Max admin panel. Deploy on its own (sub)domain/folder; it reads the backend's .env and src/.
$BACKEND = getenv('RPM_BACKEND_DIR') ?: __DIR__ . '/../backend';
require $BACKEND . '/src/Core.php';
Env::load($BACKEND . '/.env');
date_default_timezone_set('UTC');

const LIFETIME = 315360000; // ~10 years: admin stays logged in until Logout
$secure = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off');
session_name('rpm_admin');
ini_set('session.gc_maxlifetime', (string)LIFETIME);
session_set_cookie_params(['lifetime' => LIFETIME, 'path' => '/', 'secure' => $secure, 'httponly' => true, 'samesite' => 'Lax']);
session_start();
header('X-Frame-Options: DENY');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: no-referrer');
header("Content-Security-Policy: default-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'unsafe-inline'; form-action 'self'");
header('Cache-Control: no-store');

function h($s): string { return htmlspecialchars((string)$s, ENT_QUOTES, 'UTF-8'); }
function csrf(): string { return $_SESSION['csrf'] ??= bin2hex(random_bytes(24)); }
function field(): string { return '<input type="hidden" name="_c" value="' . h(csrf()) . '">'; }
function flash(string $t, string $m): void { $_SESSION['flash'] = [$t, $m]; }
function go(string $p, array $q = []): never { header('Location: ?' . http_build_query(['p' => $p] + $q)); exit; }
function admin(): ?array { return $_SESSION['admin'] ?? null; }
function can(string ...$roles): bool { $a = admin(); return $a && ($a['role'] === 'superadmin' || in_array($a['role'], $roles, true)); }
function need(string ...$roles): void { if (!can(...$roles)) { http_response_code(403); page('Forbidden', '<div class="card">You do not have permission for this page.</div>'); exit; } }
function post(): bool {
    if ($_SERVER['REQUEST_METHOD'] !== 'POST') return false;
    if (!hash_equals(csrf(), (string)($_POST['_c'] ?? ''))) { http_response_code(400); exit('Bad CSRF token'); }
    return true;
}
function remember_set(int $adminId): void {
    global $secure;
    $t = bin2hex(random_bytes(32));
    Db::run('INSERT INTO admin_sessions (admin_id,token_hash,user_agent,last_used_at) VALUES (?,?,?,NOW())', [$adminId, hash('sha256', $t), mb_substr((string)($_SERVER['HTTP_USER_AGENT'] ?? ''), 0, 160)]);
    setcookie('rpm_admin_t', $t, ['expires' => time() + LIFETIME, 'path' => '/', 'secure' => $secure, 'httponly' => true, 'samesite' => 'Lax']);
}
function remember_clear(): void {
    global $secure;
    if (!empty($_COOKIE['rpm_admin_t'])) Db::run('DELETE FROM admin_sessions WHERE token_hash=?', [hash('sha256', (string)$_COOKIE['rpm_admin_t'])]);
    setcookie('rpm_admin_t', '', ['expires' => time() - 3600, 'path' => '/', 'secure' => $secure, 'httponly' => true, 'samesite' => 'Lax']);
}
function pill(string $s): string {
    $c = in_array($s, ['active', 'verified', 'approved', 'paid', 'qualified', 'answered', 'used'], true) ? 'ok' : (in_array($s, ['suspended', 'rejected', 'failed', 'revoked'], true) ? 'bad' : 'warn');
    return '<span class="pill ' . $c . '">' . h($s) . '</span>';
}

function page(string $title, string $body): void {
    $a = admin();
    // [key => [label, roles]] grouped; roles [] = everyone, 'super' = superadmin only
    $groups = [
        'Overview' => ['dashboard' => ['Dashboard', []]],
        'Settings' => ['settings' => ['App settings', 'super'], 'apikeys' => ['API keys', ['finance']], 'gateways' => ['Payment gateways', ['finance']],
            'refsettings' => ['Referral settings', ['finance']], 'ridesettings' => ['Ride settings', 'super'], 'plans' => ['Plans', ['finance']], 'legal' => ['Legal pages', 'super']],
        'Manage' => ['users' => ['Users', ['support']], 'referrals' => ['Referral rewards', ['finance']], 'payments' => ['Payments', ['finance']],
            'recovery' => ['Recovery requests', ['support']], 'tickets' => ['Support tickets', ['support']], 'broadcast' => ['Notifications', ['support']],
            'rides' => ['Ride history', ['support']], 'webhooks' => ['Webhook logs', ['finance']]],
        'Admin' => ['admins' => ['Admins', 'super'], 'audit' => ['Audit log', 'super'], 'password' => ['Change password', []]],
    ];
    echo '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>' . h($title) . ' · RidePro Admin</title><link rel="stylesheet" href="style.css"></head><body>';
    if (!$a) { echo $body . '</body></html>'; return; }
    $cur = $_GET['p'] ?? 'dashboard';
    echo '<input type="checkbox" id="mt" hidden><label for="mt" class="scrim"></label><nav class="side"><div class="brand">Ride<b>Pro</b> <span>Admin</span></div>';
    foreach ($groups as $g => $items) {
        $out = '';
        foreach ($items as $k => [$label, $roles]) {
            if ($roles === 'super' ? $a['role'] !== 'superadmin' : ($roles && !can(...$roles))) continue;
            $out .= '<a class="' . ($cur === $k ? 'on' : '') . '" href="?p=' . $k . '">' . h($label) . '</a>';
        }
        if ($out) echo '<div class="grp">' . h($g) . '</div>' . $out;
    }
    echo '<a href="?p=logout" class="out">Logout (' . h($a['username']) . ')</a></nav><main class="main"><header class="top"><label for="mt" class="menu" aria-label="Menu"><i></i><i></i><i></i></label><h1>' . h($title) . '</h1><span class="pill">' . h($a['role']) . '</span></header>';
    if (!empty($_SESSION['flash'])) { [$t, $m] = $_SESSION['flash']; unset($_SESSION['flash']); echo '<div class="flash ' . ($t === 'ok' ? 'ok' : 'err') . '">' . h($m) . '</div>'; }
    echo $body . '</main></body></html>';
}

$p = $_GET['p'] ?? 'dashboard';

// ---------------- first-run setup / login / logout ----------------
if ($p === 'logout') { remember_clear(); session_destroy(); header('Location: ?p=login'); exit; }

if ((int)Db::val('SELECT COUNT(*) FROM admin_users') === 0) {
    // First visit: create the admin username + password. This page disappears once an admin exists.
    $err = '';
    if (post()) {
        $u = trim((string)($_POST['username'] ?? '')); $pw = (string)($_POST['password'] ?? '');
        if (!preg_match('/^[A-Za-z0-9_.-]{3,40}$/', $u)) $err = 'Username: 3-40 letters, digits, . _ -';
        elseif (strlen($pw) < 8) $err = 'Password must be at least 8 characters.';
        elseif ($pw !== (string)($_POST['password2'] ?? '')) $err = 'Passwords do not match.';
        else {
            $id = Db::insert("INSERT INTO admin_users (username,password_hash,role,must_change_password) VALUES (?,?, 'superadmin', 0)", [$u, password_hash($pw, PASSWORD_DEFAULT)]);
            Util::audit($id, 'admin_created_first_run');
            session_regenerate_id(true);
            $_SESSION['admin'] = ['id' => $id, 'username' => $u, 'role' => 'superadmin', 'must_change_password' => 0];
            unset($_SESSION['csrf']);
            remember_set($id);
            go('dashboard');
        }
    }
    page('Create admin', '<div class="login"><div class="brand" style="font-size:26px">Ride<b>Pro</b> <span>Admin</span></div><div class="card"><h2>Create your admin account</h2><p class="mut">This is shown only once. You will stay logged in on this device until you press Logout.</p>' . ($err ? '<div class="flash err">' . h($err) . '</div>' : '') .
        '<form method="post">' . field() . '<label>Username</label><input name="username" autocomplete="username" required autofocus><label>Password (min 8)</label><input type="password" name="password" autocomplete="new-password" required><label>Repeat password</label><input type="password" name="password2" autocomplete="new-password" required><p><button class="btn" style="width:100%">Create admin</button></p></form></div></div>');
    exit;
}

// restore a lifetime login from the long-life cookie
if (!admin() && !empty($_COOKIE['rpm_admin_t'])) {
    $r = Db::one('SELECT a.id,a.username,a.role,a.must_change_password FROM admin_sessions s JOIN admin_users a ON a.id=s.admin_id WHERE s.token_hash=?', [hash('sha256', (string)$_COOKIE['rpm_admin_t'])]);
    if ($r) { session_regenerate_id(true); $_SESSION['admin'] = $r; Db::run('UPDATE admin_sessions SET last_used_at=NOW() WHERE token_hash=?', [hash('sha256', (string)$_COOKIE['rpm_admin_t'])]); }
}
if (!admin() && $p !== 'login') go('login');
if (admin()) {
    // re-check the admin still exists (deleted admins lose access immediately)
    $live = Db::one('SELECT id,username,role,must_change_password FROM admin_users WHERE id=?', [admin()['id']]);
    if (!$live) { remember_clear(); session_destroy(); header('Location: ?p=login'); exit; }
    $_SESSION['admin'] = $live;
    if ($live['must_change_password'] && $p !== 'password') go('password');
    if ($p === 'login') go('dashboard');
}

if ($p === 'login') {
    $err = '';
    if (post()) {
        $u = trim((string)($_POST['username'] ?? '')); $pw = (string)($_POST['password'] ?? '');
        $ip = Util::ip();
        if (!Rate::allow("adm:$ip", 20, 900)) { $err = 'Too many attempts from this network. Wait 15 minutes.'; }
        else {
            $row = Db::one('SELECT * FROM admin_users WHERE username=?', [$u]);
            if ($row && $row['locked_until'] && strtotime($row['locked_until'] . ' UTC') > time()) { $err = 'Account temporarily locked. Try again later.'; }
            elseif ($row && password_verify($pw, $row['password_hash'])) {
                Db::run('UPDATE admin_users SET failed_attempts=0, locked_until=NULL, last_login_at=NOW() WHERE id=?', [$row['id']]);
                if (password_needs_rehash($row['password_hash'], PASSWORD_DEFAULT)) Db::run('UPDATE admin_users SET password_hash=? WHERE id=?', [password_hash($pw, PASSWORD_DEFAULT), $row['id']]);
                session_regenerate_id(true);
                $_SESSION['admin'] = ['id' => (int)$row['id'], 'username' => $row['username'], 'role' => $row['role'], 'must_change_password' => $row['must_change_password']];
                unset($_SESSION['csrf']);
                Util::audit((int)$row['id'], 'admin_login');
                remember_set((int)$row['id']);
                go('dashboard');
            } else {
                if ($row) Db::run('UPDATE admin_users SET failed_attempts=failed_attempts+1, locked_until=IF(failed_attempts+1>=5, UTC_TIMESTAMP()+INTERVAL 15 MINUTE, locked_until) WHERE id=?', [$row['id']]);
                Util::audit($row ? (int)$row['id'] : null, 'admin_login_failed', null, null, ['username' => mb_substr($u, 0, 40)]);
                $err = 'Wrong username or password.';
            }
        }
    }
    $f = '';
    if (!empty($_SESSION['flash'])) { $f = '<div class="flash err">' . h($_SESSION['flash'][1]) . '</div>'; unset($_SESSION['flash']); }
    page('Login', '<div class="login"><div class="brand" style="font-size:26px">Ride<b>Pro</b> <span>Admin</span></div><div class="card">' . $f . ($err ? '<div class="flash err">' . h($err) . '</div>' : '') .
        '<form method="post">' . field() . '<label>Username</label><input name="username" autocomplete="username" required autofocus><label>Password</label><input type="password" name="password" autocomplete="current-password" required><p><button class="btn" style="width:100%">Sign in</button></p></form></div></div>');
    exit;
}

// ---------------- change password ----------------
if ($p === 'password') {
    if (post()) {
        $row = Db::one('SELECT * FROM admin_users WHERE id=?', [admin()['id']]);
        $n = (string)($_POST['new'] ?? '');
        if (!password_verify((string)($_POST['old'] ?? ''), $row['password_hash'])) flash('err', 'Current password is wrong.');
        elseif (strlen($n) < 8) flash('err', 'New password must be at least 8 characters.');
        elseif ($n !== ($_POST['new2'] ?? '')) flash('err', 'New passwords do not match.');
        elseif (password_verify($n, $row['password_hash'])) flash('err', 'Choose a different password.');
        else {
            Db::run('UPDATE admin_users SET password_hash=?, must_change_password=0 WHERE id=?', [password_hash($n, PASSWORD_DEFAULT), $row['id']]);
            Util::audit((int)$row['id'], 'admin_password_changed');
            flash('ok', 'Password changed.'); go('dashboard');
        }
        go('password');
    }
    page('Change password', '<div class="card" style="max-width:420px"><form method="post">' . field() . '<label>Current password</label><input type="password" name="old" required><label>New password (min 8)</label><input type="password" name="new" required><label>Repeat new password</label><input type="password" name="new2" required><p><button class="btn">Save</button></p></form></div>');
    exit;
}

// ---------------- pages ----------------
$A = admin(); $aid = (int)$A['id'];
switch ($p) {
case 'dashboard':
    $istMidnight = (new DateTime('now', new DateTimeZone('Asia/Kolkata')))->setTime(0, 0)->setTimezone(new DateTimeZone('UTC'))->format('Y-m-d H:i:s');
    $monthStart = (new DateTime('now', new DateTimeZone('Asia/Kolkata')))->modify('first day of this month')->setTime(0, 0)->setTimezone(new DateTimeZone('UTC'))->format('Y-m-d H:i:s');
    $s = Db::one("SELECT (SELECT COUNT(*) FROM users) users,
        (SELECT COUNT(*) FROM users WHERE referred_by_user_id IS NOT NULL) ref_users,
        (SELECT COUNT(*) FROM users WHERE last_seen_at > UTC_TIMESTAMP() - INTERVAL 7 DAY) active_users,
        (SELECT COUNT(DISTINCT user_id) FROM payment_transactions WHERE status='verified') buyers,
        (SELECT COALESCE(SUM(amount),0) FROM payment_transactions WHERE status='verified') revenue,
        (SELECT COALESCE(SUM(amount),0) FROM payment_transactions WHERE status='verified' AND created_at >= ?) today,
        (SELECT COALESCE(SUM(amount),0) FROM payment_transactions WHERE status='verified' AND created_at >= ?) month,
        (SELECT COALESCE(SUM(t.amount),0) FROM payment_transactions t JOIN users u ON u.id=t.user_id WHERE t.status='verified' AND u.referred_by_user_id IS NOT NULL) ref_revenue,
        (SELECT COALESCE(SUM(amount),0) FROM referral_rewards WHERE status IN ('approved','paid')) payouts,
        (SELECT COALESCE(SUM(amount),0) FROM referral_rewards WHERE status='pending') pending_rw,
        (SELECT COUNT(*) FROM account_recovery_requests WHERE status='pending') pend_rec,
        (SELECT COUNT(*) FROM support_tickets WHERE status='open') tickets", [$istMidnight, $monthStart]);
    $inr = fn($v) => '₹' . number_format((float)$v, 2);
    $users = (int)$s['users']; $active = (int)$s['active_users'];
    $rowsD = [
        'Users' => [['Total users', $users], ['Referral users', $s['ref_users']], ['Active users (7 days)', $active], ['Inactive users', max(0, $users - $active)], ['Plan buyers', $s['buyers']]],
        'Earnings' => [['Total earning', $inr($s['revenue'])], ['Today earning', $inr($s['today'])], ['This month', $inr($s['month'])], ['Plan purchase earning', $inr($s['revenue'])], ['Referral earning (from referred users)', $inr($s['ref_revenue'])]],
        'Money' => [['Referral rewards to pay / paid', $inr($s['payouts'])], ['Rewards waiting for approval', $inr($s['pending_rw'])], ['Total money (earning − rewards)', $inr((float)$s['revenue'] - (float)$s['payouts'])]],
        'To do' => [['Recovery requests', $s['pend_rec']], ['Open tickets', $s['tickets']]],
    ];
    $o = '';
    foreach ($rowsD as $g => $cards) { $o .= '<h2 class="gh">' . h($g) . '</h2><div class="grid">'; foreach ($cards as [$l, $v]) $o .= '<div class="card stat"><b>' . h($v) . '</b><span>' . h($l) . '</span></div>'; $o .= '</div>'; }
    $rec = Db::all('SELECT id,full_name,normalized_mobile_number m,account_status,created_at FROM users ORDER BY id DESC LIMIT 8');
    $o .= '<div class="card"><h2>Newest users</h2><div class="wrap"><table><tr><th>ID</th><th>Name</th><th>Mobile</th><th>Status</th><th>Joined</th></tr>';
    foreach ($rec as $r) $o .= '<tr><td><a href="?p=user&id=' . $r['id'] . '">' . $r['id'] . '</a></td><td>' . h($r['full_name']) . '</td><td>' . h($r['m']) . '</td><td>' . pill($r['account_status']) . '</td><td>' . h($r['created_at']) . '</td></tr>';
    page('Dashboard', $o . '</table></div></div>'); break;

case 'users':
    need('support');
    $q = trim((string)($_GET['q'] ?? '')); $st = (string)($_GET['st'] ?? '');
    $w = '1=1'; $a = [];
    if ($q !== '') { $w .= ' AND (full_name LIKE ? OR normalized_mobile_number LIKE ? OR email LIKE ? OR referral_code=?)'; $a = ['%' . $q . '%', '%' . $q . '%', '%' . $q . '%', strtoupper($q)]; }
    if (in_array($st, ['active', 'suspended', 'recovery_required'], true)) { $w .= ' AND account_status=?'; $a[] = $st; }
    $pg = max(1, (int)($_GET['pg'] ?? 1)); $per = 25;
    $total = (int)Db::val("SELECT COUNT(*) FROM users WHERE $w", $a);
    $rows = Db::all("SELECT * FROM users WHERE $w ORDER BY id DESC LIMIT $per OFFSET " . (($pg - 1) * $per), $a);
    $o = '<div class="card"><form class="row"><input type="hidden" name="p" value="users"><div><label>Search name / mobile / email / referral code</label><input name="q" value="' . h($q) . '"></div><div><label>Status</label><select name="st"><option value="">All</option>';
    foreach (['active', 'suspended', 'recovery_required'] as $x) $o .= '<option ' . ($st === $x ? 'selected' : '') . '>' . $x . '</option>';
    $o .= '</select></div><div><button class="btn">Search</button></div></form></div><div class="card wrap"><table><tr><th>ID</th><th>Name</th><th>Mobile</th><th>Email</th><th>Code</th><th>Status</th><th>Joined</th></tr>';
    foreach ($rows as $r) $o .= '<tr><td><a href="?p=user&id=' . $r['id'] . '">' . $r['id'] . '</a></td><td>' . h($r['full_name']) . '</td><td>' . h($r['normalized_mobile_number']) . '</td><td>' . h($r['email']) . '</td><td><code>' . h($r['referral_code']) . '</code></td><td>' . pill($r['account_status']) . '</td><td>' . h($r['created_at']) . '</td></tr>';
    $o .= '</table><p class="mut">' . $total . ' users · ';
    if ($pg > 1) $o .= '<a href="?' . h(http_build_query(['p' => 'users', 'q' => $q, 'st' => $st, 'pg' => $pg - 1])) . '">‹ Prev</a> ';
    if ($pg * $per < $total) $o .= '<a href="?' . h(http_build_query(['p' => 'users', 'q' => $q, 'st' => $st, 'pg' => $pg + 1])) . '">Next ›</a>';
    page('Users', $o . '</p></div>'); break;

case 'user':
    need('support');
    $id = (int)($_GET['id'] ?? 0);
    $u = Db::one('SELECT * FROM users WHERE id=?', [$id]);
    if (!$u) { flash('err', 'User not found'); go('users'); }
    if (post()) {
        $act = (string)($_POST['act'] ?? '');
        if ($act === 'suspend' || $act === 'activate') {
            $to = $act === 'suspend' ? 'suspended' : 'active';
            Db::run('UPDATE users SET account_status=? WHERE id=?', [$to, $id]);
            if ($to === 'suspended') Db::run('UPDATE user_sessions SET revoked_at=NOW() WHERE user_id=? AND revoked_at IS NULL', [$id]);
            Util::audit($aid, 'user_' . $to, 'user', $id, ['reason' => mb_substr((string)($_POST['reason'] ?? ''), 0, 200)]);
            flash('ok', "User $to.");
        } elseif ($act === 'revoke_device') {
            Db::run("UPDATE user_devices SET status='revoked', active_slot=NULL, revoked_at=NOW() WHERE user_id=? AND status='active'", [$id]);
            Db::run('UPDATE user_sessions SET revoked_at=NOW() WHERE user_id=? AND revoked_at IS NULL', [$id]);
            Util::audit($aid, 'device_revoked', 'user', $id); flash('ok', 'Device revoked. User must go through account recovery.');
        } elseif ($act === 'grant') {
            $plan = Db::one('SELECT * FROM subscription_plans WHERE id=?', [(int)($_POST['plan_id'] ?? 0)]);
            $days = (int)($_POST['days'] ?? 0);
            if (!$plan || $days < 1 || $days > 3650) flash('err', 'Choose a plan and 1-3650 days.');
            else {
                Db::run("UPDATE user_subscriptions SET status='cancelled' WHERE user_id=? AND status='active'", [$id]);
                Db::run("INSERT INTO user_subscriptions (user_id,plan_id,starts_at,ends_at) VALUES (?,?,UTC_TIMESTAMP(),UTC_TIMESTAMP()+INTERVAL ? DAY)", [$id, $plan['id'], $days]);
                Util::notify($id, 'subscription', 'Subscription updated', $plan['name'] . ' active for ' . $days . ' days (set by admin).');
                Util::audit($aid, 'subscription_granted', 'user', $id, ['plan' => $plan['code'], 'days' => $days]);
                flash('ok', 'Subscription granted.');
            }
        } elseif ($act === 'cancel_sub') {
            Db::run("UPDATE user_subscriptions SET status='cancelled' WHERE user_id=? AND status='active'", [$id]);
            Util::notify($id, 'subscription', 'Subscription cancelled', 'Your subscription was cancelled by support.');
            Util::audit($aid, 'subscription_cancelled', 'user', $id); flash('ok', 'Active subscription cancelled.');
        } elseif ($act === 'notify') {
            $t = trim((string)($_POST['title'] ?? '')); $b = trim((string)($_POST['body'] ?? ''));
            if ($t === '' || $b === '') flash('err', 'Title and message are required.');
            else { Util::notify($id, 'system', mb_substr($t, 0, 100), mb_substr($b, 0, 500)); Util::audit($aid, 'notify_user', 'user', $id); flash('ok', 'Notification sent.'); }
        } elseif ($act === 'confirm_delete' && can()) {
            Util::audit($aid, 'user_deleted', 'user', $id, ['mobile' => $u['normalized_mobile_number']]);
            Db::run('DELETE FROM users WHERE id=?', [$id]); flash('ok', 'User and related data deleted.'); go('users');
        }
        go('user', ['id' => $id]);
    }
    $dev = Db::all('SELECT device_label,status,created_at,revoked_at FROM user_devices WHERE user_id=? ORDER BY id DESC', [$id]);
    $sub = Db::all('SELECT p.name,s.status,s.starts_at,s.ends_at FROM user_subscriptions s JOIN subscription_plans p ON p.id=s.plan_id WHERE s.user_id=? ORDER BY s.id DESC LIMIT 10', [$id]);
    $refs = Db::all('SELECT r.status,r.created_at,x.full_name FROM referrals r JOIN users x ON x.id=r.referred_user_id WHERE r.referrer_user_id=? ORDER BY r.id DESC LIMIT 20', [$id]);
    $by = $u['referred_by_user_id'] ? Db::val('SELECT full_name FROM users WHERE id=?', [$u['referred_by_user_id']]) : null;
    $o = '<div class="card"><h2>' . h($u['full_name']) . ' ' . pill($u['account_status']) . '</h2><p>Mobile: <b>' . h($u['normalized_mobile_number']) . '</b> (' . h($u['phone_verification_status']) . ')<br>Email: <b>' . h($u['email']) . '</b> (' . h($u['email_verification_status']) . ')<br>Referral code: <code>' . h($u['referral_code']) . '</code>' . ($by ? ' · referred by ' . h($by) : '') .
        '<br>Joined ' . h($u['created_at']) . ' · last login ' . h($u['last_login_at'] ?? '—') . ($u['deletion_requested_at'] ? '<br><span class="pill warn">Deletion requested ' . h($u['deletion_requested_at']) . '</span>' : '') . '</p>';
    $o .= '<form method="post" class="row">' . field() . '<div><label>Reason (audit log)</label><input name="reason" maxlength="200"></div><div>';
    $o .= $u['account_status'] === 'active' ? '<button class="btn r" name="act" value="suspend">Suspend</button> ' : '<button class="btn g" name="act" value="activate">Reactivate</button> ';
    $o .= '<button class="btn s" name="act" value="revoke_device" onclick="return confirm(\'Revoke the bound device?\')">Revoke device</button></div></form>';
    if (can() && $u['deletion_requested_at']) $o .= '<form method="post" onsubmit="return confirm(\'Permanently delete this user and ALL their data?\')">' . field() . '<p><button class="btn r" name="act" value="confirm_delete">Delete account permanently</button></p></form>';
    $o .= '</div><div class="card wrap"><h2>Devices</h2><table><tr><th>Label</th><th>Status</th><th>Bound</th><th>Revoked</th></tr>';
    foreach ($dev as $d) $o .= '<tr><td>' . h($d['device_label'] ?? '—') . '</td><td>' . pill($d['status']) . '</td><td>' . h($d['created_at']) . '</td><td>' . h($d['revoked_at'] ?? '') . '</td></tr>';
    $o .= '</table></div><div class="card"><h2>Edit subscription</h2><form method="post" class="row">' . field() . '<div><label>Plan</label><select name="plan_id">';
    foreach (Db::all('SELECT id,name FROM subscription_plans ORDER BY sort_order,id') as $pl) $o .= '<option value="' . $pl['id'] . '">' . h($pl['name']) . '</option>';
    $o .= '</select></div><div><label>Days</label><input type="number" name="days" min="1" max="3650" value="30"></div><div><button class="btn g" name="act" value="grant">Grant / replace</button> <button class="btn r" name="act" value="cancel_sub">Cancel active</button></div></form></div>';
    $o .= '<div class="card"><h2>Send notification</h2><form method="post">' . field() . '<label>Title</label><input name="title" maxlength="100"><label>Message</label><textarea name="body" rows="2" maxlength="500"></textarea><p><button class="btn" name="act" value="notify">Send</button></p></form></div>';
    $o .= '<div class="card wrap"><h2>Subscriptions</h2><table><tr><th>Plan</th><th>Status</th><th>From</th><th>To</th></tr>';
    foreach ($sub as $d) $o .= '<tr><td>' . h($d['name']) . '</td><td>' . pill($d['status']) . '</td><td>' . h($d['starts_at']) . '</td><td>' . h($d['ends_at']) . '</td></tr>';
    $o .= '</table></div><div class="card wrap"><h2>Referred users</h2><table><tr><th>Name</th><th>Status</th><th>Date</th></tr>';
    foreach ($refs as $d) $o .= '<tr><td>' . h($d['full_name']) . '</td><td>' . pill($d['status']) . '</td><td>' . h($d['created_at']) . '</td></tr>';
    page('User #' . $id, $o . '</table></div>'); break;

case 'recovery':
    need('support');
    if (post()) {
        $rid = (int)($_POST['id'] ?? 0); $act = (string)($_POST['act'] ?? '');
        $r = Db::one("SELECT * FROM account_recovery_requests WHERE id=? AND status='pending'", [$rid]);
        if ($r && $act === 'approve' && $r['user_id']) {
            $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; $code = '';
            for ($i = 0; $i < 10; $i++) $code .= $alphabet[random_int(0, 31)];
            Db::run("UPDATE account_recovery_requests SET status='approved', recovery_code_hash=?, code_expires_at=UTC_TIMESTAMP()+INTERVAL 24 HOUR, admin_id=?, reviewed_at=NOW() WHERE id=?", [Util::hash($code), $aid, $rid]);
            Util::audit($aid, 'recovery_approved', 'recovery', $rid);
            flash('ok', "Approved. One-time code (shown once, valid 24h): $code — give it to the user only after verifying their identity.");
        } elseif ($r && $act === 'reject') {
            Db::run("UPDATE account_recovery_requests SET status='rejected', admin_id=?, reviewed_at=NOW() WHERE id=?", [$aid, $rid]);
            Util::audit($aid, 'recovery_rejected', 'recovery', $rid); flash('ok', 'Rejected.');
        } else flash('err', 'Nothing to do (no account for that number, or already handled).');
        go('recovery');
    }
    $rows = Db::all('SELECT * FROM account_recovery_requests ORDER BY (status=\'pending\') DESC, id DESC LIMIT 100');
    $o = '<div class="card wrap"><p class="mut">Verify the person (e.g. call back the number, ask for details only the owner knows) BEFORE approving. The code lets a new phone take over the account.</p><table><tr><th>ID</th><th>Mobile</th><th>Account?</th><th>Reason</th><th>Status</th><th>Date</th><th></th></tr>';
    foreach ($rows as $r) {
        $o .= '<tr><td>' . $r['id'] . '</td><td>' . h($r['normalized_mobile']) . '</td><td>' . ($r['user_id'] ? '<a href="?p=user&id=' . $r['user_id'] . '">#' . $r['user_id'] . '</a>' : '—') . '</td><td>' . h($r['reason']) . '</td><td>' . pill($r['status']) . '</td><td>' . h($r['created_at']) . '</td><td>';
        if ($r['status'] === 'pending') $o .= '<form method="post" class="inline">' . field() . '<input type="hidden" name="id" value="' . $r['id'] . '"><button class="btn g sm" name="act" value="approve">Approve</button> <button class="btn r sm" name="act" value="reject">Reject</button></form>';
        $o .= '</td></tr>';
    }
    page('Recovery requests', $o . '</table></div>'); break;

case 'referrals':
    need('finance');
    if (post()) {
        $ok = Referral::review((int)($_POST['id'] ?? 0), (string)($_POST['to'] ?? ''), $aid, mb_substr((string)($_POST['note'] ?? ''), 0, 200));
        flash($ok ? 'ok' : 'err', $ok ? 'Reward updated.' : 'That change is not allowed for the reward\'s current status.'); go('referrals');
    }
    $rows = Db::all("SELECT rw.*, a.full_name referrer, b.full_name referred FROM referral_rewards rw JOIN referrals r ON r.id=rw.referral_id JOIN users a ON a.id=rw.user_id JOIN users b ON b.id=r.referred_user_id ORDER BY (rw.status='pending') DESC, rw.id DESC LIMIT 100");
    $o = '<div class="card wrap"><h2>Rewards</h2><table><tr><th>ID</th><th>Referrer</th><th>Referred</th><th>Amount</th><th>Status</th><th>Action</th></tr>';
    foreach ($rows as $r) {
        $o .= '<tr><td>' . $r['id'] . '</td><td>' . h($r['referrer']) . '</td><td>' . h($r['referred']) . '</td><td>₹' . h($r['amount']) . '</td><td>' . pill($r['status']) . '</td><td>';
        $btn = ['pending' => [['approved', 'g', 'Approve'], ['rejected', 'r', 'Reject']], 'approved' => [['paid', 'p', 'Mark paid'], ['rejected', 'r', 'Reject']]][$r['status']] ?? [];
        if ($btn) { $o .= '<form method="post" class="inline">' . field() . '<input type="hidden" name="id" value="' . $r['id'] . '"><input name="note" placeholder="note" style="width:120px;padding:5px"> '; foreach ($btn as [$to, $c, $l]) $o .= '<button class="btn ' . $c . ' sm" name="to" value="' . $to . '">' . $l . '</button> '; $o .= '</form>'; }
        $o .= '</td></tr>';
    }
    $o .= '</table></div>';
    $all = Db::all('SELECT r.id,a.full_name referrer,b.full_name referred,r.code_used,r.status,r.created_at FROM referrals r JOIN users a ON a.id=r.referrer_user_id JOIN users b ON b.id=r.referred_user_id ORDER BY r.id DESC LIMIT 100');
    $o .= '<div class="card wrap"><h2>All referrals</h2><table><tr><th>ID</th><th>Referrer</th><th>Referred</th><th>Code</th><th>Status</th><th>Date</th></tr>';
    foreach ($all as $r) $o .= '<tr><td>' . $r['id'] . '</td><td>' . h($r['referrer']) . '</td><td>' . h($r['referred']) . '</td><td><code>' . h($r['code_used']) . '</code></td><td>' . pill($r['status']) . '</td><td>' . h($r['created_at']) . '</td></tr>';
    page('Referrals & rewards', $o . '</table></div>'); break;

case 'plans':
    need('finance');
    if (post()) {
        $f = fn($k) => trim((string)($_POST[$k] ?? ''));
        $price = (float)$f('price'); $days = (int)$f('duration_days'); $disc = (float)$f('discount_percent');
        if ($price < 0 || $price > 1000000 || $days < 1 || $disc < 0 || $disc > 100 || $f('name') === '' || !preg_match('/^[a-z0-9_]{2,30}$/', $f('code'))) { flash('err', 'Invalid values (code: a-z 0-9 _).'); go('plans'); }
        $feat = json_encode(array_values(array_filter(array_map('trim', explode("\n", $f('features'))))));
        $id = (int)($_POST['id'] ?? 0);
        $vals = [$f('name'), $price, $days, $feat, isset($_POST['is_active']) ? 1 : 0, (int)$f('trial_days'), $disc, mb_substr($f('promo_text'), 0, 120) ?: null, (int)$f('sort_order')];
        if ($id) { Db::run('UPDATE subscription_plans SET name=?,price=?,duration_days=?,features=?,is_active=?,trial_days=?,discount_percent=?,promo_text=?,sort_order=? WHERE id=?', [...$vals, $id]); Util::audit($aid, 'plan_updated', 'plan', $id, ['price' => $price]); }
        else { $id = Db::insert('INSERT INTO subscription_plans (name,price,duration_days,features,is_active,trial_days,discount_percent,promo_text,sort_order,code) VALUES (?,?,?,?,?,?,?,?,?,?)', [...$vals, $f('code')]); Util::audit($aid, 'plan_created', 'plan', $id); }
        flash('ok', 'Plan saved.'); go('plans');
    }
    $o = '<p class="mut">Prices here are what the app shows and what checkout charges. Changing a price does not affect existing subscribers.</p>';
    foreach (array_merge(Db::all('SELECT * FROM subscription_plans ORDER BY sort_order,id'), [['id' => 0, 'code' => '', 'name' => '', 'price' => '0', 'duration_days' => 30, 'features' => '[]', 'is_active' => 1, 'trial_days' => 0, 'discount_percent' => '0', 'promo_text' => '', 'sort_order' => 9]]) as $r) {
        $feat = implode("\n", json_decode((string)$r['features'], true) ?: []);
        $o .= '<div class="card"><h2>' . ($r['id'] ? h($r['name']) . ' <code>' . h($r['code']) . '</code>' : 'Add new plan') . '</h2><form method="post">' . field() . '<input type="hidden" name="id" value="' . $r['id'] . '"><div class="row">';
        $o .= '<div><label>Code</label><input name="code" value="' . h($r['code']) . '" ' . ($r['id'] ? 'readonly' : 'required') . '></div><div><label>Name</label><input name="name" value="' . h($r['name']) . '" required></div>';
        $o .= '<div><label>Price (₹)</label><input name="price" type="number" step="0.01" min="0" value="' . h($r['price']) . '"></div><div><label>Duration (days)</label><input name="duration_days" type="number" min="1" value="' . h($r['duration_days']) . '"></div>';
        $o .= '<div><label>Discount %</label><input name="discount_percent" type="number" step="0.01" min="0" max="100" value="' . h($r['discount_percent']) . '"></div><div><label>Trial days</label><input name="trial_days" type="number" min="0" value="' . h($r['trial_days']) . '"></div><div><label>Sort</label><input name="sort_order" type="number" value="' . h($r['sort_order']) . '"></div></div>';
        $o .= '<label>Promo text</label><input name="promo_text" value="' . h($r['promo_text'] ?? '') . '"><label>Features (one per line)</label><textarea name="features" rows="3">' . h($feat) . '</textarea><p><label style="display:inline"><input type="checkbox" name="is_active" style="width:auto" ' . ($r['is_active'] ? 'checked' : '') . '> Active</label> <button class="btn">Save</button></p></form></div>';
    }
    page('Subscription plans', $o); break;

case 'payments':
    need('finance');
    $rows = Db::all('SELECT t.*,u.full_name,pl.name plan FROM payment_transactions t JOIN users u ON u.id=t.user_id JOIN subscription_plans pl ON pl.id=t.plan_id ORDER BY t.id DESC LIMIT 200');
    $o = '<div class="card wrap"><table><tr><th>ID</th><th>User</th><th>Plan</th><th>Amount</th><th>Status</th><th>Order</th><th>Date</th></tr>';
    foreach ($rows as $r) $o .= '<tr><td>' . $r['id'] . '</td><td><a href="?p=user&id=' . $r['user_id'] . '">' . h($r['full_name']) . '</a></td><td>' . h($r['plan']) . '</td><td>₹' . h($r['amount']) . '</td><td>' . pill($r['status']) . '</td><td><code>' . h($r['provider_order_id']) . '</code></td><td>' . h($r['created_at']) . '</td></tr>';
    page('Payments', $o . '</table><p class="mut">Payments become "verified" only through the signed gateway webhook, never from the app.</p></div>'); break;

case 'tickets':
    need('support');
    $tid = (int)($_GET['id'] ?? 0);
    if (post()) {
        $tid = (int)($_POST['id'] ?? 0);
        if (($_POST['act'] ?? '') === 'close') { Db::run("UPDATE support_tickets SET status='closed' WHERE id=?", [$tid]); Util::audit($aid, 'ticket_closed', 'ticket', $tid); }
        else {
            $m = trim((string)($_POST['body'] ?? ''));
            if ($m !== '' && ($uid = Db::val('SELECT user_id FROM support_tickets WHERE id=?', [$tid]))) {
                Db::run("INSERT INTO support_messages (ticket_id,sender,admin_id,body) VALUES (?,'admin',?,?)", [$tid, $aid, mb_substr($m, 0, 2000)]);
                Db::run("UPDATE support_tickets SET status='answered' WHERE id=?", [$tid]);
                Util::notify((int)$uid, 'system', 'Support replied', 'Open your ticket to read the reply.'); Util::audit($aid, 'ticket_reply', 'ticket', $tid);
            }
        }
        go('tickets', ['id' => $tid]);
    }
    if ($tid && ($t = Db::one('SELECT t.*,u.full_name FROM support_tickets t JOIN users u ON u.id=t.user_id WHERE t.id=?', [$tid]))) {
        $o = '<div class="card"><h2>' . h($t['subject']) . ' ' . pill($t['status']) . '</h2><p class="mut">From ' . h($t['full_name']) . ' · <a href="?p=tickets">‹ all tickets</a></p>';
        foreach (Db::all('SELECT * FROM support_messages WHERE ticket_id=? ORDER BY id', [$tid]) as $m) $o .= '<div class="card" style="background:' . ($m['sender'] === 'admin' ? '#1a2550' : '#0e1530') . '"><b>' . h($m['sender']) . '</b> <span class="mut">' . h($m['created_at']) . '</span><br>' . nl2br(h($m['body'])) . '</div>';
        if ($t['status'] !== 'closed') $o .= '<form method="post">' . field() . '<input type="hidden" name="id" value="' . $tid . '"><textarea name="body" rows="3" required placeholder="Reply…"></textarea><p><button class="btn">Send reply</button> <button class="btn s" name="act" value="close">Close ticket</button></p></form>';
        page('Ticket #' . $tid, $o . '</div>'); break;
    }
    $rows = Db::all('SELECT t.*,u.full_name FROM support_tickets t JOIN users u ON u.id=t.user_id ORDER BY (t.status=\'open\') DESC, t.updated_at DESC LIMIT 100');
    $o = '<div class="card wrap"><table><tr><th>ID</th><th>User</th><th>Subject</th><th>Status</th><th>Updated</th></tr>';
    foreach ($rows as $r) $o .= '<tr><td><a href="?p=tickets&id=' . $r['id'] . '">' . $r['id'] . '</a></td><td>' . h($r['full_name']) . '</td><td>' . h($r['subject']) . '</td><td>' . pill($r['status']) . '</td><td>' . h($r['updated_at']) . '</td></tr>';
    page('Support tickets', $o . '</table></div>'); break;

case 'settings':
    need();
    $defs = ['app_name' => 'App name', 'support_email' => 'Support email', 'support_phone' => 'Support phone', 'maintenance_mode' => 'Maintenance mode (1 = on, blocks new registrations)',
        'min_supported_version' => 'Minimum supported app version code', 'feature_flags' => 'Feature flags (JSON)'];
    if (post()) {
        $err = null; $new = [];
        foreach ($defs as $k => $_) $new[$k] = trim((string)($_POST[$k] ?? ''));
        if ($new['app_name'] === '') $err = 'App name is required.';
        elseif (!in_array($new['maintenance_mode'], ['0', '1'], true)) $err = 'Maintenance mode must be 0 or 1.';
        elseif (!ctype_digit($new['min_supported_version'])) $err = 'Minimum version must be a whole number.';
        elseif (json_decode($new['feature_flags'], true) === null) $err = 'Feature flags must be valid JSON.';
        if ($err) flash('err', $err);
        else { foreach ($new as $k => $v) Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', [$k, $v]); Util::audit($aid, 'settings_updated', 'settings', null, $new); flash('ok', 'Settings saved.'); }
        go('settings');
    }
    $o = '<div class="card" style="max-width:680px"><form method="post">' . field();
    foreach ($defs as $k => $l) $o .= '<label>' . h($l) . '</label><input name="' . $k . '" value="' . h(Util::setting($k)) . '">';
    page('App settings', $o . '<p><button class="btn">Save settings</button></p></form></div>'); break;

case 'apikeys':
    need('finance');
    $fields = ['RAZORPAY_KEY_ID' => ['Razorpay', 'Key ID', 0], 'RAZORPAY_KEY_SECRET' => ['Razorpay', 'Key secret', 1], 'RAZORPAY_WEBHOOK_SECRET' => ['Razorpay', 'Webhook secret (only if you use webhooks)', 1],
        'CASHFREE_APP_ID' => ['Cashfree', 'App ID', 0], 'CASHFREE_SECRET_KEY' => ['Cashfree', 'Secret key', 1], 'CASHFREE_API_VERSION' => ['Cashfree', 'API version (from Cashfree docs, e.g. 2023-08-01)', 0]];
    if (post()) {
        try {
            foreach ($fields as $k => $_) {
                $v = trim((string)($_POST[$k] ?? ''));
                if (isset($_POST['clear_' . $k])) { Secrets::set($k, ''); Util::audit($aid, 'apikey_cleared', 'apikey', $k); }
                elseif ($v !== '') { Secrets::set($k, $v); Util::audit($aid, 'apikey_saved', 'apikey', $k); }
            }
            $env = ($_POST['CASHFREE_ENV'] ?? '') === 'production' ? 'production' : 'sandbox';
            Secrets::set('CASHFREE_ENV', $env);
            flash('ok', 'API keys saved (encrypted).');
        } catch (Throwable $e) { flash('err', $e->getMessage()); }
        go('apikeys');
    }
    $o = '<p class="mut">Keys are stored encrypted on your server and are never shown again in full. Leave a box empty to keep the saved value.</p><div class="card" style="max-width:680px"><form method="post">' . field(); $last = '';
    foreach ($fields as $k => [$grp, $label, $secret]) {
        if ($grp !== $last) { $o .= '<h2 style="margin-top:14px">' . h($grp) . '</h2>'; $last = $grp; }
        $cur = Secrets::get($k);
        $o .= '<label>' . h($label) . ' ' . ($cur !== '' ? pill('verified') . ' saved' : pill('pending') . ' not set') . '</label><input name="' . $k . '" autocomplete="off" placeholder="' . h($cur !== '' ? Secrets::mask($cur) : 'Paste here') . '">';
        if ($cur !== '') $o .= '<label style="display:inline"><input type="checkbox" name="clear_' . $k . '" style="width:auto"> remove saved value</label>';
    }
    $o .= '<label>Cashfree mode</label><select name="CASHFREE_ENV"><option value="sandbox" ' . (Secrets::get('CASHFREE_ENV', 'sandbox') !== 'production' ? 'selected' : '') . '>Sandbox (testing)</option><option value="production" ' . (Secrets::get('CASHFREE_ENV') === 'production' ? 'selected' : '') . '>Production (real money)</option></select>';
    page('API keys', $o . '<p><button class="btn">Save keys</button></p></form></div>'); break;

case 'refsettings':
    need('finance');
    if (post()) {
        $amt = trim((string)($_POST['referral_reward_amount'] ?? '')); $n = trim((string)($_POST['referral_rides_required'] ?? '')); $link = trim((string)($_POST['referral_link_base'] ?? ''));
        $mode = (string)($_POST['referral_qualify_on'] ?? '');
        if (!is_numeric($amt) || (float)$amt < 0 || (float)$amt > 100000) flash('err', 'Reward must be a number between 0 and 100000.');
        elseif (!ctype_digit($n) || (int)$n < 1 || (int)$n > 10000) flash('err', 'Rides required must be a whole number from 1 to 10000.');
        elseif ($link !== '' && !preg_match('#^https://[^\s]+$#', $link)) flash('err', 'Referral link must start with https:// (use {code} where the code goes, or leave it and the code is added at the end).');
        elseif (!in_array($mode, ['matched_rides', 'paid_subscription', 'registration'], true)) flash('err', 'Invalid qualify rule.');
        else { foreach (['referral_reward_amount' => $amt, 'referral_rides_required' => $n, 'referral_link_base' => $link, 'referral_qualify_on' => $mode] as $k => $v) Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', [$k, $v]); Util::audit($aid, 'referral_settings', 'settings', null, compact('amt', 'n', 'link', 'mode')); flash('ok', 'Referral settings saved.'); }
        go('refsettings');
    }
    $m = Util::setting('referral_qualify_on', 'matched_rides');
    $o = '<div class="card" style="max-width:680px"><form method="post">' . field() .
        '<label>Reward (₹) given to the person who referred</label><input name="referral_reward_amount" type="number" step="0.01" min="0" value="' . h(Util::setting('referral_reward_amount', '0')) . '">' .
        '<label>When is the reward earned?</label><select name="referral_qualify_on"><option value="matched_rides" ' . ($m === 'matched_rides' ? 'selected' : '') . '>After the referred user gets N matched rides</option><option value="paid_subscription" ' . ($m === 'paid_subscription' ? 'selected' : '') . '>When the referred user buys a plan</option><option value="registration" ' . ($m === 'registration' ? 'selected' : '') . '>As soon as the referred user registers</option></select>' .
        '<label>N = matched rides required</label><input name="referral_rides_required" type="number" min="1" value="' . h(Util::setting('referral_rides_required', '10')) . '">' .
        '<label>Referral link (shown to users; e.g. https://yoursite.com/join?code={code})</label><input name="referral_link_base" value="' . h(Util::setting('referral_link_base')) . '" placeholder="https://yoursite.com/join?code={code}">' .
        '<p class="mut">"Matched ride" = a ride that matched the user\'s rules and alerted them. The app cannot see whether the ride was then accepted in Rapido/Uber.</p>';
    page('Referral settings', $o . '<p><button class="btn">Save</button></p></form></div>'); break;

case 'ridesettings':
    need();
    if (post()) {
        $stale = trim((string)($_POST['ride_stale_seconds'] ?? ''));
        if (!ctype_digit($stale) || (int)$stale < 5 || (int)$stale > 300) { flash('err', 'Offer expiry must be 5-300 seconds.'); go('ridesettings'); }
        $vals = ['ride_stale_seconds' => $stale, 'engine_requires_plan' => isset($_POST['req_plan']) ? '1' : '0', 'ride_platform_rapido' => isset($_POST['rapido']) ? '1' : '0', 'ride_platform_uber' => isset($_POST['uber']) ? '1' : '0'];
        foreach ($vals as $k => $v) Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', [$k, $v]);
        Util::audit($aid, 'ride_settings', 'settings', null, $vals); flash('ok', 'Ride settings saved.'); go('ridesettings');
    }
    $on = fn($k) => Util::setting($k, '1') === '1' ? 'checked' : '';
    $o = '<div class="card" style="max-width:680px"><form method="post">' . field() .
        '<p><label style="display:inline"><input type="checkbox" name="req_plan" style="width:auto" ' . $on('engine_requires_plan') . '> Engine needs an active plan (users without a plan see "Buy a plan")</label></p>' .
        '<p><label style="display:inline"><input type="checkbox" name="rapido" style="width:auto" ' . $on('ride_platform_rapido') . '> Rapido supported</label></p>' .
        '<p><label style="display:inline"><input type="checkbox" name="uber" style="width:auto" ' . $on('ride_platform_uber') . '> Uber supported</label></p>' .
        '<label>Ignore a ride offer older than (seconds)</label><input name="ride_stale_seconds" type="number" min="5" max="300" value="' . h(Util::setting('ride_stale_seconds', '20')) . '">';
    page('Ride settings', $o . '<p><button class="btn">Save</button></p></form></div>'); break;

case 'legal':
    need();
    $docs = ['legal_terms' => ['Terms & Conditions', Legal::TERMS], 'legal_privacy' => ['Privacy Policy', Legal::PRIVACY], 'legal_refund' => ['Refund Policy', Legal::REFUND]];
    if (post()) {
        foreach ($docs as $k => $_) { $v = trim((string)($_POST[$k] ?? '')); if ($v !== '') Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', [$k, mb_substr($v, 0, 20000)]); }
        Util::audit($aid, 'legal_updated', 'settings'); flash('ok', 'Legal pages saved. The app shows them immediately.'); go('legal');
    }
    $o = '<p class="mut">These texts are shown in the app (Profile → Terms, Privacy, Refund). The starting text is a draft: have a lawyer review it.</p><form method="post">' . field();
    foreach ($docs as $k => [$label, $def]) $o .= '<div class="card"><h2>' . h($label) . '</h2><textarea name="' . $k . '" rows="12">' . h(Util::setting($k, $def)) . '</textarea></div>';
    page('Legal pages', $o . '<p><button class="btn">Save legal pages</button></p></form>'); break;

case 'gateways':
    need('finance');
    if (post()) {
        $en = fn($k) => isset($_POST[$k]) ? '1' : '0';
        $def = in_array($_POST['default_gateway'] ?? '', ['razorpay', 'cashfree'], true) ? $_POST['default_gateway'] : 'razorpay';
        $vals = ['gateway_razorpay_enabled' => $en('rz'), 'gateway_cashfree_enabled' => $en('cf'), 'allow_gateway_choice' => $en('choice'), 'default_gateway' => $def];
        foreach ($vals as $k => $v) Db::run('INSERT INTO app_settings (k,v) VALUES (?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)', [$k, $v]);
        Util::audit($aid, 'gateway_settings', 'settings', null, $vals); flash('ok', 'Gateway settings saved.'); go('gateways');
    }
    $cfg = fn($g) => $g === 'razorpay' ? (Secrets::has('RAZORPAY_KEY_ID') && Secrets::has('RAZORPAY_KEY_SECRET'))
        : (Secrets::has('CASHFREE_APP_ID') && Secrets::has('CASHFREE_SECRET_KEY') && Secrets::has('CASHFREE_API_VERSION'));
    $on = fn($k) => Util::setting($k, '0') === '1';
    $o = '<div class="card" style="max-width:620px"><form method="post">' . field();
    $o .= '<p><label style="display:inline"><input type="checkbox" name="rz" style="width:auto" ' . ($on('gateway_razorpay_enabled') ? 'checked' : '') . '> Razorpay enabled</label> ' . ($cfg('razorpay') ? pill('verified') . ' keys saved' : pill('pending') . ' keys not set (add in API keys)') . '</p>';
    $o .= '<p><label style="display:inline"><input type="checkbox" name="cf" style="width:auto" ' . ($on('gateway_cashfree_enabled') ? 'checked' : '') . '> Cashfree enabled</label> ' . ($cfg('cashfree') ? pill('verified') . ' keys saved' : pill('pending') . ' keys not set (add in API keys)') . ' <span class="mut">(set CASHFREE_API_VERSION too; payment is always re-checked with Cashfree before activating)</span></p>';
    $o .= '<label>Default gateway</label><select name="default_gateway"><option value="razorpay" ' . (Util::setting('default_gateway') === 'razorpay' ? 'selected' : '') . '>Razorpay</option><option value="cashfree" ' . (Util::setting('default_gateway') === 'cashfree' ? 'selected' : '') . '>Cashfree</option></select>';
    $o .= '<p><label style="display:inline"><input type="checkbox" name="choice" style="width:auto" ' . ($on('allow_gateway_choice') ? 'checked' : '') . '> Let customers choose the gateway</label></p><p><button class="btn">Save</button></p></form>';
    page('Payment gateways', $o . '<p class="mut">Add the keys in the API keys page. Until keys exist, customers see "payment gateway is not set up yet" at checkout.</p></div>'); break;

case 'webhooks':
    need('finance');
    $rows = Db::all('SELECT * FROM webhook_logs ORDER BY id DESC LIMIT 200');
    $o = '<div class="card wrap"><table><tr><th>Time (UTC)</th><th>Provider</th><th>Event</th><th>Type</th><th>Signature</th><th>Result</th><th>IP</th></tr>';
    foreach ($rows as $r) $o .= '<tr><td>' . h($r['created_at']) . '</td><td>' . h($r['provider']) . '</td><td><code>' . h($r['event_id'] ?? '') . '</code></td><td>' . h($r['event_type'] ?? '') . '</td><td>' . ($r['signature_valid'] ? pill('verified') : pill('failed')) . '</td><td>' . h($r['result']) . '</td><td>' . h($r['ip']) . '</td></tr>';
    page('Webhook logs', $o . '</table></div>'); break;

default: http_response_code(404); page('Not found', '<div class="card">Page not found.</div>');
}
