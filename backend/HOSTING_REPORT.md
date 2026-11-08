# Hosting compatibility report (InfinityFree) — what is known vs not tested

I could not connect to your InfinityFree MySQL from the build environment (their MySQL host is normally reachable only from InfinityFree's own web servers), so nothing below was tested against your account.

| Need | InfinityFree free hosting | Source / status |
|---|---|---|
| Browser website + admin panel | Works (normal page loads) | expected |
| Android app calling the REST API | Likely BLOCKED: the "browser security system" serves a JavaScript cookie challenge to non-browser clients, so app requests get an HTML page, not JSON | InfinityFree forum threads on API requests blocked by the security challenge. Do not try to bypass it. |
| Razorpay / Cashfree webhooks (server-to-server POST to you) | Likely BLOCKED for the same reason | same |
| Outbound calls from PHP to Razorpay/Cashfree | Often restricted on free hosting; unverified | test with a tiny curl script |
| Cron / background jobs | Not available | expected |
| Remote MySQL from another host | Not allowed | so API and DB must live on the same host |

## Recommendation
1. Keep your website where it is.
2. Run API + admin + MySQL on PHP hosting that allows API clients, webhooks and outbound HTTPS (any cheap shared PHP hosting or a small VPS) under an `api.` subdomain.
3. Move the data: phpMyAdmin → Export (SQL) on InfinityFree, Import on the new host. Don't delete the old database until the new one is verified.
4. DNS: add an `A` (or `CNAME`) record `api` → new host; enable HTTPS (Let's Encrypt).

## Local import on InfinityFree for checking the schema only
phpMyAdmin → select `if0_43350444_Ridepro` → Import → choose `schema.sql` → Go. (Needs MariaDB 10.2+/MySQL 5.7+. Not tested here.)

## Webhooks: what they are and what to do
A webhook is the payment company calling YOUR server ("payment 123 succeeded"). It is the safety net for when the user closes the app right after paying. In RidePro the normal path does not depend on it: after checkout the app asks your server to verify, and the server checks the payment itself (Razorpay signature / Cashfree Get Order). Without a working webhook the only gap is "paid, then app closed before verifying" — that user would need to reopen the app (or you grant the plan from the admin panel's user page).

To receive webhooks your host must accept plain server-to-server POST requests without a browser/JavaScript challenge. InfinityFree's challenge usually blocks this, so use one of:
1. **Low-cost shared PHP hosting** (check current price; usually a few hundred rupees per month or less) that offers PHP 8, MySQL, HTTPS and outbound cURL. Before paying, ask support: "Can an API client or payment webhook POST to my PHP script without a bot/JavaScript challenge?"
2. **A small VPS** (more setup work, full control).
Keep your website on InfinityFree if you like; point `api.yourdomain.com` to the new host. API + admin + MySQL must be on the same host.
Webhook URLs: Razorpay `https://api.yourdomain.com/api/v1/payments/webhook`, Cashfree `https://api.yourdomain.com/api/v1/payments/webhook/cashfree`.

## Gateway fallback
Checkout tries the customer's/default gateway first and automatically switches to the other one if it errors, as long as both are enabled in Admin → Payment gateways and their keys exist in `.env`.
