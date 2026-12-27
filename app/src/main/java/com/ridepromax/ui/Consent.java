package com.ridepromax.ui;
import android.content.Intent;
import android.provider.Settings;
final class Consent {
 static boolean showing;
 static void accessibility(ScreenActivity a) {
  if (a.store.consent("a11y_disclosure")) { open(a, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; }
  if (showing) return;
  showing = true;
  new android.app.AlertDialog.Builder(a).setTitle("Accessibility permission")
   .setMessage("RidePro uses Android's AccessibilityService API to read ride offer screens in the Rapido, Uber, Ola and Porter driver apps. When an offer matches the rules you set, RidePro presses or swipes Accept for you. The offer text is processed on your phone and is not uploaded. You can turn this off any time in Android Settings.")
   .setNegativeButton("No thanks", null)
   .setPositiveButton("I agree", (d, w) -> { a.store.setConsent("a11y_disclosure", true); if (!com.ridepromax.assist.PermissionStatus.accessibility(a)) open(a, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); })
   .setOnDismissListener(d -> showing = false)
   .show();
 }
 static void battery(ScreenActivity a) {
  open(a, com.ridepromax.BuildConfig.PLAY ? new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
   : new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + a.getPackageName())));
 }
 private static void open(ScreenActivity a, Intent i) { try { a.startActivity(i); } catch (Exception e) { Ui.toast(a, "Open Android Settings."); } }
}
