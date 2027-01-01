package com.ridepromax.ui;

import java.time.LocalDate;

/** Picks the look for today from the phone's date. No settings, no internet. */
enum Season {
    NEW_YEAR("Happy New Year", 0xFFFFD60A, 0xFF1B1040, Season.BURST),
    SANKRANTI("Happy Makar Sankranti", 0xFFFFB020, 0xFF0B3A6E, Season.KITE),
    REPUBLIC("Happy Republic Day", 0xFFFF9933, 0xFF06381F, Season.FALL),
    HOLI("Happy Holi", 0xFFFF7AC6, 0xFF3A0F4D, Season.SPLASH),
    INDEPENDENCE("Happy Independence Day", 0xFFFF9933, 0xFF06381F, Season.FALL),
    GANDHI("Gandhi Jayanti", 0xFFE8D8B0, 0xFF2E2A1F, Season.CHARKHA),
    DIWALI("Happy Diwali", 0xFFFFB300, 0xFF3A1400, Season.BURST),
    CHRISTMAS("Merry Christmas", 0xFFFF8A80, 0xFF0B3D25, Season.FALL),
    WINTER("Winter rides", 0xFF8FD3FF, 0xFF0C2547, Season.FALL),
    SUMMER("Summer rides", 0xFFFFC233, 0xFF4A2200, Season.SUN),
    MONSOON("Monsoon rides", 0xFF4FD8C4, 0xFF06303A, Season.RAIN),
    AUTUMN("Autumn rides", 0xFFFFA25C, 0xFF3B1F0C, Season.FALL);

    static final int BURST = 0, KITE = 1, FALL = 2, SPLASH = 3, CHARKHA = 4, SUN = 5, RAIN = 6;

    final String greeting;
    final int accent, sky, effect;

    Season(String greeting, int accent, int sky, int effect) {
        this.greeting = greeting;
        this.accent = accent;
        this.sky = sky;
        this.effect = effect;
    }

    /** Holi and Diwali follow the lunar calendar: {year, Holi month, day, Diwali month, day}. */
    private static final int[][] LUNAR = {
            {2027, 3, 22, 10, 29},
            {2028, 3, 11, 10, 17},
            {2029, 3, 1, 11, 5},
            {2030, 3, 20, 10, 26},
    };

    static Season today() {
        return of(LocalDate.now());
    }

    static Season of(LocalDate d) {
        int m = d.getMonthValue(), day = d.getDayOfMonth();
        if ((m == 12 && day == 31) || (m == 1 && day <= 2)) return NEW_YEAR;
        if (m == 1 && day >= 13 && day <= 15) return SANKRANTI;
        if (m == 1 && day == 26) return REPUBLIC;
        if (m == 8 && day == 15) return INDEPENDENCE;
        if (m == 10 && day == 2) return GANDHI;
        if (m == 12 && day >= 24 && day <= 26) return CHRISTMAS;
        for (int[] y : LUNAR) {
            if (y[0] != d.getYear()) continue;
            if (near(d, LocalDate.of(y[0], y[1], y[2]))) return HOLI;
            if (near(d, LocalDate.of(y[0], y[3], y[4]))) return DIWALI;
        }
        if (m >= 11 || m <= 2) return WINTER;
        if (m <= 6) return SUMMER;
        if (m <= 9) return MONSOON;
        return AUTUMN;
    }

    private static boolean near(LocalDate d, LocalDate festival) {
        return !d.isBefore(festival.minusDays(1)) && !d.isAfter(festival.plusDays(1));
    }
}
