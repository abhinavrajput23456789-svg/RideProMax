# RidePro on Firebase - setup (project ridepro-af8a6)

Everything (login, users, plans, referrals, tickets, settings) now lives in Firebase. No PHP and no MySQL are needed.
The old PHP/MySQL files are kept in `legacy_php/` only for reference.

## 1. Console settings (one time)
1. **Authentication -> Sign-in method:** turn ON **Email/Password**. (The app signs riders in with their mobile + email. The admin panel uses the same method.)
2. **Firestore Database:** create it (production mode). Open the **Rules** tab, paste the whole of `firebase/firestore.rules`, press **Publish**.
3. **Realtime Database -> Rules:** paste `firebase/database.rules.json` and Publish (the app does not use it, so it stays locked).

## 2. First admin
Upload the `admin/` folder (only `index.html`) to your website (InfinityFree is fine - it is a static page) and open it.
The first visit shows **Create admin account**. Choose a username and password. After that the page is a normal login and stays logged in until you press Logout.
If your host shows a Firebase "unauthorized domain" error, add the domain in **Authentication -> Settings -> Authorized domains**.

## 3. Fill the admin panel
Settings (app name, how riders pay), Referral settings (reward and rides needed), Plans (add at least one), Legal pages.
**Referral settings must be saved once**, because the security rules read the reward amount from there.

## 4. How things work
- **Login:** mobile + email only (no OTP). The Firebase password is derived from the mobile number inside the app.
- **Buying a plan:** online payment needs a server (Firebase "Blaze" plan + Cloud Functions), so for now the rider pays you (UPI), enters the payment reference, and you press **Approve** under *Plan requests*. The plan switches on at once.
- **Referral reward:** counted when the referred rider gets real matched rides (not test rides). When the count is reached the reward shows under *Referrals*; you pay it and press **Mark paid**.
- **Security:** riders can never change their own plan, status or referral rewards - the rules block it. Only admins (users listed in `admins`) can.
- The Firebase `google-services.json` is in `app/`. Its API key is a normal client key (safe to be in the app).

## 5. Known limits
- No OTP, so anyone who knows a rider's mobile number and email could log in as that rider.
- Matched-ride counting for referrals is sent by the rider's phone; rules limit it to +1 at a time, but a modified app could cheat. Check unusual payouts before paying.
- Payment gateways (Razorpay/Cashfree) were removed from the app until a server is available.
