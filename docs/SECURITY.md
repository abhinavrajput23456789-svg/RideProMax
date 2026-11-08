# Security notes (read before going to production)

* **Demo login is not secure.** Name + mobile number + referral code are not secrets. The demo build only checks them against accounts stored on the same phone. The production backend (Part 2) must authenticate with a server-issued, revocable, device-bound token stored in the Android Keystore.
* **No OTP means the mobile number is unverified.** The app and server never label it as verified (`phone_verification_status = 'unverified'`).
* **Reinstall / clear data / factory reset is not proof of ownership.** A second device must go through admin-reviewed account recovery.
* **Referral codes identify a referrer only.** They never grant access to an account.
* **Real Rapido/Uber auto-accept is NOT implemented.** No documented, permitted API exists for it and this project does not read or tap other apps (no AccessibilityService). Only the simulator and rule engine exist.
* No secrets are committed. Backend credentials belong in server environment variables only.
