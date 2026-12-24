package com.ridepromax.engine;

import java.util.Locale;

/**
 * Sound-alike matching of place names, so "Vidyadhar Nagar", "Vidhyadhar nagar" and "विद्याधर नगर" are the same place.
 * Both texts are reduced to a consonant skeleton (Devanagari is turned into the same letters first).
 */
public final class PlaceMatch {
    private PlaceMatch() {}

    /** True when the place the rider typed (rulePlace) is found inside the text of the ride (placeText). */
    public static boolean matches(String placeText, String rulePlace) {
        if (placeText == null || rulePlace == null) return false;
        String rp = rulePlace.trim();
        if (rp.isEmpty()) return false;
        String wanted = key(rp), hay = key(placeText);
        if (rp.matches("(?s).*[\\u0B80-\\u0BFF].*")) { wanted = tamil(wanted); hay = tamil(hay); }
        if (wanted.length() >= 3) return hay.contains(wanted);
        // very short names: ordinary text search
        return placeText.toLowerCase(Locale.ROOT).contains(rp.toLowerCase(Locale.ROOT));
    }

    /** Tamil writes k/g, t/d, p/b and c/j/s with one letter each, so those are treated as equal. */
    private static String tamil(String k) {
        return k.replace('g', 'k').replace('d', 't').replace('b', 'p').replace('j', 'c').replace('s', 'c').replaceAll("(.)\\1+", "$1");
    }

    static String key(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            // Bengali to Malayalam blocks share the Devanagari letter layout
            if (c >= 0x0980 && c <= 0x0D7F) c = c == 0x0A5C ? 0x0930 : c == 0x09DF ? 0x092F : c == 0x09CE ? 0x0924 : (char) (0x0900 + (c % 0x80));
            String d = devanagari(c);
            if (d != null) sb.append(d);
            else if (c >= 'a' && c <= 'z') sb.append(c);
            // digits, spaces, punctuation and other scripts are ignored
        }
        String r = sb.toString()
                .replace("ch", "c").replace("sh", "s").replace("kh", "k").replace("gh", "g")
                .replace("th", "t").replace("dh", "d").replace("ph", "p").replace("bh", "b").replace("jh", "j")
                .replace('w', 'v').replace('z', 'j').replace('q', 'k').replace('x', 'k');
        StringBuilder out = new StringBuilder(r.length());
        char last = 0;
        for (int i = 0; i < r.length(); i++) {
            char c = r.charAt(i);
            if ("aeiouyh".indexOf(c) >= 0) continue;   // vowels and weak letters carry the spelling differences
            if (c == last) continue;                   // double letters
            out.append(c);
            last = c;
        }
        return out.toString();
    }

    /** Consonants of the Devanagari block as plain letters; vowels, signs and other characters give "". Null = not Devanagari. */
    private static String devanagari(char c) {
        if (c < 0x0900 || c > 0x097F) return null;
        switch (c) {
            case 0x0915: case 0x0916: return "k";
            case 0x0917: case 0x0918: return "g";
            case 0x0919: case 0x091E: case 0x0923: case 0x0928: return "n";
            case 0x091A: case 0x091B: return "c";
            case 0x091C: case 0x091D: return "j";
            case 0x091F: case 0x0920: case 0x0924: case 0x0925: return "t";
            case 0x0921: case 0x0922: case 0x0926: case 0x0927: return "d";
            case 0x092A: case 0x092B: return "p";
            case 0x092C: case 0x092D: return "b";
            case 0x092E: return "m";
            case 0x092F: return "y";
            case 0x0930: return "r";
            case 0x0932: case 0x0933: return "l";
            case 0x0935: return "v";
            case 0x0936: case 0x0937: case 0x0938: return "s";
            case 0x0939: return "h";
            default: return "";
        }
    }
}
