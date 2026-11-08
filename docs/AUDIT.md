# Project audit (2026-11-05) — honest status

Legend: tested = actually run here. "Written, not run" = code exists but could not be executed in the build sandbox (no Android SDK, no MySQL, no outbound access to hosting).

## Fully completed AND tested here
- Rule engine, OfferGuard, LatencyStats (17 JVM tests pass with a JUnit stand-in; real Gradle never run).
- PHP helpers: mobile/email normalisation, webhook + checkout signature verification, referral code format, seeded admin hash (25 PHP tests pass; `php -l` clean on all PHP files).

## Written, NOT run (needs your build / hosting)
- Android app compiles? **Unknown.** Only a syntax-level parse was possible (no syntax errors); type checks against the Android SDK never ran.
- All PHP API endpoints and the admin panel against a real MySQL (schema never imported in a live database).
- Razorpay: server order creation, official Android Checkout SDK (1.6.40), server-side signature verification (`subscription/verify`) and webhook, idempotent activation, subscription shown in app/admin. Needs your Razorpay keys + a host that accepts webhooks.
- Floating icon, notification polling (WorkManager), account recovery, support tickets, rules/ride-event sync.

- Cashfree: server order creation, Get Order verification, webhook signature, Android web checkout (SDK com.cashfree.pg:api:2.6.1) are written from Cashfree's published docs; never run. The webhook payload field path (`data.order.order_id`) could not be confirmed from the docs I could reach, so the webhook only trusts Cashfree's own Get Order answer.

## Partially done
- Offline "test mode" (DemoStore + RideSimulator) still exists, clearly labelled, only reachable from Login/Register buttons. Many of the 60 screens (earnings, wallet, history lists, filters) still read local demo data and say so.
- Admin panel: users, subscriptions, plans, gateways on/off, broadcast, recovery, referrals/rewards, tickets, webhook logs, ride records, settings, admins, audit. Missing: DB backup/export button, monitoring-rules management, device list page.

## Missing
- Real Rapido/Uber/Ola/Porter ride detection or acceptance (no authorised API/partner access shown).
- Verified phone/email ownership (no SMS/email OTP provider). Push notifications (no FCM project). Skeleton loaders, chart animations, bottom navigation, premium animation pass, profile edit screen wired to server, session refresh tokens, subscription-expiry reminder job (needs a cron or a hosting scheduler).

## Security problems / risks (not fixed)
1. **Number/email squatting:** with no OTP, anyone can register someone else's mobile or email first. Login is protected only by the device secret. Needs OTP before going public.
2. Google account picker is NOT proof of email ownership (server stores it `unverified`).
3. InfinityFree free hosting probably blocks API/webhook traffic (see backend/HOSTING_REPORT.md).
4. Admin initial password is documented (`Abhinav@123`); change it at first login (forced).
5. No refresh tokens: sessions last 10 years until logout/revoke.

## Build errors
Unknown until GitHub Actions runs `./gradlew assembleDebug`. Send me the log if it fails and I will fix it.

## Update (2026-11-05, later)
- Gateway auto-fallback Razorpay <-> Cashfree implemented in `Api::checkout` (written, not run against live gateways).
- Offline test mode buttons removed from Login/Register. The old "Generate simulated ride" is now a Rule Tester where the rider types the numbers; it is labelled as a test, never as a real ride.
- Permissions & consent screen (screen 5, also from Automation Status): notifications, ride match alerts and floating icon are off until the user switches them on; alerts/notifications do nothing without consent.
- Referral screens read from the server. Entrance + press animations added (alpha/translate/scale only, skipped if system animations are off).
- NOT built, deliberately: reading other apps' screens and automatic acceptance. User consent does not make that allowed by the ride platforms; it needs an official platform integration.
- Still local-only screens: earnings/wallet/history lists/analytics (no server data source for real earnings yet).

## Update: permissions & real-time assistance (read-only)

Built: permission dashboard (screen 5) with 7 real Android status checks (Location, Background location, Accessibility, Notification access, Display over apps, App notifications, Battery optimisation) + Enable/Settings/Recheck; read-only `RideAccessibilityService` (limited to com.rapido.rider and com.ubercab.driver, no gestures/actions); `RideNotificationListener` (only those two packages); `RidePipeline` (extract → validate → duplicate guard (20 s TTL) → rules → alert → history with event→alert latency); `AlertNotifier` whose tap opens the official driver app so the rider presses Accept; new rules: max fare, min/max trip km; real rides stored with `simulated=false`; privacy policy updated.

Deliberately NOT built: any code that clicks/taps/accepts in Rapido, Uber or any other app, hidden taps, anti-detection. Rapido/Uber terms may restrict screen-reading tools; use at the rider's own risk.

Not verified: Android compile/run (no SDK in the build sandbox). JVM tests pass (RuleEngine 12, Guard/Parser/rules 10); PHP tests pass (30). The parser's regexes are generic guesses at text format and MUST be checked against real Rapido/Uber notification/screen text on a device; fields it cannot read stay "not provided" and the ride is not matched. Latency measured is on-device event→alert only, not platform-to-phone.

## Update 3 (final-upgrade pass)

Done: outcome renamed ACCEPT_SIM → MATCHED everywhere (DB migration 002; server accepts both); destination-preference filter; max fare / trip distance filters; parser v2 (₹/Rs/INR/रु, Hindi labels, ride id, confidence, missing fields, promo/wallet rejection); pipeline stage timings (event→parser, parse, parser→rules, rules, event→alert), stale-event expiry (20 s), duplicate guard keyed on ride id, alert withdrawn when the source notification is removed; read-only notification listener ignores group summaries; accessibility service connection state + error containment; live GPS (`LocationMonitor`, 10 s / 15 m) in a location-type foreground `MonitorService` that stops itself when monitoring is off or permission is revoked and re-syncs on app open; floating bubble expand panel (engine state, GPS, accessibility, notification access, last match, Pause/Resume/Emergency STOP); permission dashboard shows live GPS fix and age.

Test results actually run: JVM engine tests 35 pass (12 RuleEngine + 23 guard/parser/per-filter); PHP tests 30 pass; javac syntax parse of all Java OK; manifest/XML well-formed; PHP lint OK.

NOT done / not possible here:
- Debug/Release/Signed APK: Android SDK download is blocked in this sandbox (403), so nothing was compiled against Android classes. Build with the GitHub Actions workflow and send the log.
- Pickup distance from GPS: Rapido/Uber text carries no pickup coordinates, so pickup km comes only from the app's own text. `LocationMonitor.distanceKm` exists for sources that give coordinates; it is not used otherwise.
- Package names com.rapido.rider / com.ubercab.driver are UNVERIFIED; check on a real device (`adb shell pm list packages | grep -i -E "rapido|uber"`) and change in `RidePipeline`, `accessibility_config.xml`, manifest `<queries>`.
- No verified real Rapido/Uber text samples exist, so parser tests use synthetic text only (they are labelled synthetic, not platform samples).
- Auto-accept: no official acceptance API available to us; not built. Alert + open driver app only.
- Not built this pass: OTP integration, push (FCM), loading skeletons/charts/splash polish, DB backup/export in admin, boot-time restart of monitoring (Android 14+ forbids starting location FGS from boot; monitoring restarts when the app is opened), WorkManager network-reconnect sync beyond the existing 15-min poll.
- Backend/gateway flows never run against a live MySQL or live Razorpay/Cashfree sandbox.

## Update 4 - RidePro customer app restructure
- New screens in `ui/ScreensMain.java`: Splash, Welcome, Auth, Register (device-check: already-registered phone shows masked mobile/email hints and hides the form), Login ("I don't have an account"), Home (Buy a plan vs Engine ON/OFF), Rules (vehicle, ride/parcel, pickup/drop min-max, earning range, avoid/prefer places), Wallet, Refer, Plans, Profile, legal (text from admin via app-config).
- Top bar = logo + RidePro + bell; top strip Home|Rules|Plans; bottom nav Home, Refer, Wallet, Rules, Profile; all icons are vectors, no emoji.
- `PermissionPopup` (auto-closes when all allowed), `GuideOverlay` (10 steps, only after Register).
- Floating panel: logo, ON/OFF and Fix position only.
- Still unverified: real Android compile (only GitHub Actions can do it), Rapido/Uber package names and offer text, MySQL run of backend/admin.
- Setup: run `backend/migrations/003_admin_setup_referral_rides.sql` (or re-import schema.sql); open `/admin/` once to create the admin; set secrets in admin > API keys; set `api_base_url` in `app/src/main/res/values/config.xml` to the live API; InfinityFree may block API/remote DB access.
