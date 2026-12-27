package com.ridepromax.ui;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import com.ridepromax.R;
/** RidePro's own dialog, used in place of the plain Android one. */
final class Sheet {
 interface Pick { void on(int i); }
 static Dialog show(Activity a, String title, String message, String[] options, boolean cancelable, Pick pick) {
  Dialog d = new Dialog(a);
  d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
  LinearLayout box = new LinearLayout(a);
  box.setOrientation(LinearLayout.VERTICAL);
  int p = Ui.dp(a, 20);
  box.setPadding(p, p, p, p);
  GradientDrawable bg = new GradientDrawable();
  bg.setColor(a.getColor(R.color.card));
  bg.setCornerRadius(Ui.dp(a, 22));
  bg.setStroke(Ui.dp(a, 1), a.getColor(R.color.stroke));
  box.setBackground(bg);
  box.addView(Ui.title(a, title));
  if (!message.isEmpty()) for (String part : message.split("\n\n")) Ui.add(box, Ui.body(a, part), 16);
  boolean full = options[0].equals("I agree");
  if (full) { bg.setCornerRadius(0); bg.setStroke(0, 0); box.setPadding(p, p * 2, p, p); }
  for (int i = 0; i < options.length; i++) {
   final int n = i;
   Runnable r = () -> { d.dismiss(); pick.on(n); };
   Ui.add(box, i == 0 ? Ui.primary(a, options[i], r) : Ui.secondary(a, options[i], r), i == 0 ? 18 : 8);
  }
  ScrollView sv = new ScrollView(a);
  sv.setFillViewport(true);
  sv.addView(box);
  Lang.translate(a, sv);
  d.setContentView(sv);
  d.setCancelable(cancelable);
  if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
  d.show();
  if (d.getWindow() != null) d.getWindow().setLayout(full ? -1 : (int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f), full ? -1 : -2);
  return d;
 }
}
