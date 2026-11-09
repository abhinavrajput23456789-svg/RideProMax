package com.ridepromax.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;

import androidx.core.content.FileProvider;

import com.ridepromax.R;

import java.io.File;
import java.io.FileOutputStream;

/** Referral invite: a picture with the rider's own code, plus a message with a link that opens the download page with the code. */
final class InviteShare {
    private InviteShare() {}

    /** Used when the admin has not set a referral link. The page shows the code and the download button. */
    static final String DEFAULT_BASE = "https://ridepro.site.je/?ref=";

    /** Where the code goes on the picture (share of the picture height), matching res/drawable-nodpi/invite_template.png. */
    private static final float CODE_CENTER_Y = 0.670f;

    /** Builds https://domain/?ref=CODE from whatever the admin typed ({code} placeholder, "...?ref=", a plain domain...). */
    static String link(String base, String code) {
        if (code == null || code.isEmpty()) return "";
        String b = base == null ? "" : base.trim();
        if (b.isEmpty()) b = DEFAULT_BASE;
        if (b.contains("{code}")) return b.replace("{code}", code);
        if (b.endsWith("=")) return b + code;
        if (b.contains("?")) return b + (b.endsWith("?") || b.endsWith("&") ? "" : "&") + "ref=" + code;
        int s = b.indexOf("//");
        String rest = s >= 0 ? b.substring(s + 2) : b;
        if (rest.indexOf('/') < 0) b = b + "/";
        return b + "?ref=" + code;
    }

    static String message(String code, String link) {
        return "Join Ride Pro. Set your rules once and let matching rides come to you.\nUse my invite code " + code
                + (link.isEmpty() ? "" : "\n\nDownload here:\n" + link);
    }

    static void share(Activity a, String code, String base) {
        String link = link(base, code);
        Uri uri = null;
        try { uri = makeImage(a, code); } catch (Throwable ignored) { }
        Intent i = new Intent(Intent.ACTION_SEND);
        if (uri != null) {
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.setClipData(ClipData.newRawUri("invite", uri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.setType("text/plain");
        }
        i.putExtra(Intent.EXTRA_TEXT, message(code, link));
        a.startActivity(Intent.createChooser(i, "Share invite"));
    }

    private static Uri makeImage(Context c, String code) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        o.inScaled = false;
        Bitmap bmp = BitmapFactory.decodeResource(c.getResources(), R.drawable.invite_template, o);
        Canvas cv = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF111111);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        p.setLetterSpacing(0.12f);
        p.setTextSize(bmp.getWidth() * 0.105f);
        Rect r = new Rect();
        p.getTextBounds(code, 0, code.length(), r);
        cv.drawText(code, bmp.getWidth() / 2f, bmp.getHeight() * CODE_CENTER_Y - r.exactCenterY(), p);
        File dir = new File(c.getCacheDir(), "invite");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File f = new File(dir, "ridepro_invite.png");
        try (FileOutputStream fo = new FileOutputStream(f)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, fo); }
        return FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", f);
    }
}
