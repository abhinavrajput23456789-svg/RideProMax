> **Backend is now Firebase.** Read `docs/FIREBASE_SETUP.md` first (rules, admin panel, plans). `legacy_php/` is the old PHP/MySQL version and is not used.

# RidePro Max — Auto Ride Assistant (Part 1: Android demo)

**Status of this part:** Android project + rule engine + 60 routed demo screens + GitHub Actions workflow.
**Not included yet (Part 2):** PHP backend, MySQL schema, admin panel, API docs, deployment guide.

## What was and was not tested
| Item | Status |
|---|---|
| Rule engine (`engine/`) — 12 unit tests | Compiled and run on a JVM: 12/12 pass |
| Android UI code, Gradle build, APK | **Not built or run.** No Android SDK was available. First GitHub Actions run is the real test; fix any compile error it reports. |
| Real Rapido/Uber integration | **Not implemented, unavailable.** Simulation only. |
| Payments, backend, referrals rewards | Simulated / not connected in this part |

## Upload from your phone (no computer)
1. Install the **Termux** app, or use github.com in a mobile browser (desktop-site mode).
2. Create a new empty GitHub repository (private is fine).
3. **Browser:** unzip `RideProMax.zip` on your phone (Files app), then in the repo tap *Add file → Upload files* and upload the folders (include the hidden `.github` folder — if your file manager hides it, use Termux).
   **Termux:**
   ```
   pkg install git unzip
   unzip RideProMax.zip && cd RideProMax
   git init && git add -A && git commit -m "RidePro Max part 1"
   git branch -M main
   git remote add origin https://github.com/<you>/<repo>.git
   git push -u origin main      # use a GitHub personal access token as the password
   ```

## Build the APK
1. Repo → **Actions** tab → *Android Build* (runs on every push; or *Run workflow*).
2. Wait for it to finish. Red = a compile or test error; open the failed step and send me the log text.
3. Green: open the run → **Artifacts → RideProMax-debug-apk** → download, unzip, install `app-debug.apk` (allow "install unknown apps" for your browser/Files app).

## Signed release APK (later)
Create a keystore (`keytool` in Termux), store it and its passwords as GitHub *Secrets*, and add a signing step to the workflow. Never commit the keystore.

## Try it
Login screen → "Fill the demo account details" (or create an account). Home → Start → *Simulate a ride* → *Evaluate*. Change Ride Rules and watch decisions change. Theme and Language are under Home quick actions.

## Layout
`engine/` pure-Java rule engine · `data/DemoStore` local demo storage · `ui/` shared components + `ScreensA…F` (screens 1-60, one routed `ScreenActivity` instance per screen).

## Ride matching mode (current)
No official Rapido/Uber/Ola/Porter acceptance API has been verified (API keys alone, without documentation, are not an integration), so the app runs in **driver-assistance mode**: when a ride matches your rules it vibrates and posts a high-priority notification; you accept in the ride app yourself. It never taps another app. Duplicate and expired offers are blocked (`OfferGuard`), and rule-check speed (median/p95/p99) is shown from real measurements. JVM tests: 17 pass (RuleEngineTest + GuardStatsTest). Android build still untested.

## Connecting the app to your server
1. Deploy `backend/` + `admin/` (see `backend/README.md`, `backend/HOSTING_REPORT.md`).
2. Edit `app/src/main/res/values/config.xml` -> `api_base_url` = `https://api.yourdomain.com/api/v1` (HTTPS only), commit, let GitHub Actions build.
3. With the URL empty the app says "Server not set up" and only the clearly labelled offline test mode works.
What is server-connected: register, login, logout, account recovery, plans, subscription status, checkout (errors honestly while no gateway keys), notifications (+ 15-minute background check), support tickets, rules sync, ride events, delete request. Floating icon: Automation Status screen. Razorpay checkout uses the official SDK; the app only asks the server to verify and shows success only after the server confirms. NOT done: Cashfree, FCM push, charts from server data. See docs/AUDIT.md. Android build is untested.
