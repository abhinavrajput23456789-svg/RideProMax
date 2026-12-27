package com.ridepromax.ui;
import android.content.Intent;
import android.provider.Settings;
final class Consent {
 static boolean showing;
 static void accessibility(ScreenActivity a) {
  if (a.store.consent("a11y_disclosure")) { open(a, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; }
  if (showing) return;
  showing = true;
  Sheet.show(a, "Accessibility permission", "RidePro uses Android's AccessibilityService API to read ride offer screens in the Rapido, Uber, Ola and Porter driver apps. When an offer matches the rules you set, RidePro presses or swipes Accept for you. The offer text is processed on your phone and is not uploaded. You can turn this off any time in Android Settings.", new String[]{"I agree", "No thanks"}, false, i -> {
   if (i != 0) return;
   a.store.setConsent("a11y_disclosure", true);
   if (!com.ridepromax.assist.PermissionStatus.accessibility(a)) open(a, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
  }).setOnDismissListener(d -> showing = false);
 }
 static void terms(ScreenActivity a) {
  if (showing) return;
  showing = true;
  Sheet.show(a, "Terms & Privacy", "Please read and accept the Terms & Conditions and the Privacy Policy to use RidePro.",
    new String[]{"I agree", "Read Terms", "Read Privacy Policy"}, false, i -> {
   if (i == 0) { a.store.setConsent("terms_ok", true); showing = false; PermissionPopup.refresh(a); }
   else a.go(i == 1 ? 57 : 58);
  }).setOnDismissListener(d -> showing = false);
 }
 static void battery(ScreenActivity a) {
  open(a, com.ridepromax.BuildConfig.PLAY ? new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
   : new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + a.getPackageName())));
 }
 private static void open(ScreenActivity a, Intent i) { try { a.startActivity(i); } catch (Exception e) { Ui.toast(a, "Open Android Settings."); } }
}
