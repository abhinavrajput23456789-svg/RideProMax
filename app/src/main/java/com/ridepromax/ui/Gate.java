package com.ridepromax.ui;
import android.content.Context;
import com.ridepromax.assist.PermissionStatus;
import com.ridepromax.data.DemoStore;
import java.util.ArrayList;
import java.util.List;
/** What still has to be fixed before the engine may be turned on. */
final class Gate {
 static boolean permissions(Context c) { return missing(c).isEmpty(); }
 static List<String> missing(Context c) {
  List<String> m = new ArrayList<>();
  if (!PermissionStatus.location(c)) m.add("Allow Location");
  if (!PermissionStatus.accessibility(c)) m.add("Allow Accessibility");
  if (!PermissionStatus.notificationAccess(c)) m.add("Allow Notification access");
  if (!PermissionStatus.appNotifications(c)) m.add("Allow Notifications");
  if (!PermissionStatus.batteryUnrestricted(c)) m.add("Allow Battery");
  if (!PermissionStatus.overlay(c)) m.add("Allow Floating icon");
  return m;
 }
 static List<String> issues(Context c) {
  List<String> m = missing(c);
  if (!com.ridepromax.data.FreeRides.canRun(c, new DemoStore(c))) m.add("Buy a plan");
  return m;
 }
}
