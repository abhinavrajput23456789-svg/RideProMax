package com.ridepromax.ui;

import android.widget.LinearLayout;

/** Screen registry: titles, groups and dispatch to the builders. Ids follow the 60-screen spec. */
public final class Screens {
    private Screens() {}

    private static final String[] TITLES = {
            "",
            "Splash", "Welcome", "Features", "Platforms", "Privacy & Permissions",
            "Get Started", "Create Account", "Login", "Account Status", "Home",
            "Ride Monitor", "Automation Status", "Emergency Stop", "Ride Rules", "Advanced Filters",
            "Platform Settings", "Operating Schedule", "Test Rules", "Ride Details", "Evaluation Result",
            "Matched Rides", "Rejected Rides", "Skipped Rides", "Last Matched Ride", "Ride History",
            "History Filters", "Map View", "Automation Events", "Performance", "Earnings Overview",
            "Earnings Details", "Wallet", "Transactions", "Referral Dashboard", "My Referral Code",
            "Share Invitation", "Referral History", "Referral Rewards", "Subscription Plans", "Subscription Details",
            "Edit Profile", "Device Binding", "Account Recovery", "Notifications", "Help & FAQ",
            "Contact Support", "Support Ticket", "Profile", "Language", "Theme",
            "Checkout", "Payment Success", "Payment Failed", "Subscription Expired", "Manage Subscription",
            "About", "Terms & Conditions", "Privacy Policy", "Logout", "Delete Account"
    };

    public static String title(int id) {
        return id >= 1 && id <= 60 ? TITLES[id] : "Unknown";
    }

    public static String group(int id) {
        if (id <= 10) return "A · Launch & Account";
        if (id <= 20) return "B · Ride Assistant";
        if (id <= 30) return "C · Ride Management";
        if (id <= 40) return "D · Referrals & Money";
        if (id <= 50) return "E · Account & Support";
        return "F · Commercial & System";
    }

    public static void build(ScreenActivity a, int id, LinearLayout root) {
        if (ScreensMain.handles(id)) { ScreensMain.build(a, id, root); return; }
        if (id <= 10) ScreensA.build(a, id, root);
        else if (id <= 20) ScreensB.build(a, id, root);
        else if (id <= 30) ScreensC.build(a, id, root);
        else if (id <= 40) ScreensD.build(a, id, root);
        else if (id <= 50) ScreensE.build(a, id, root);
        else ScreensF.build(a, id, root);
    }
}
