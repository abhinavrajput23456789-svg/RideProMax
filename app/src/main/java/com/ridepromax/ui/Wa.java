package com.ridepromax.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** Opens the RidePro support chat in WhatsApp. */
final class Wa {
    private Wa() {}
    static void open(Context c) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/917597909735?text=" + Uri.encode("Hi RidePro Support"))));
        } catch (Exception e) {
            Toast.makeText(c, "WhatsApp: +91 75979 09735", Toast.LENGTH_LONG).show();
        }
    }
}
