package com.decentphone.app;

import java.util.Locale;

/** Words and phrases that get a screen covered. Whole words only: "Essex" is not "sex". */
final class Words {
    private static final String[] BAD = {
            "sex", "sexy", "sexual", "porn", "porno", "pornhub", "xxx", "xnxx", "xvideos", "nude", "nudes",
            "nudity", "naked", "topless", "boobs", "boob", "hentai", "onlyfans", "only fans", "hookup",
            "hookups", "escort girl", "escort girls", "call girl", "call girls", "strip club", "stripper",
            "hot girls", "hot bhabhi", "desi bhabhi", "adult video", "adult videos",
            "click here to meet", "tap here to meet", "meet girls", "meet hot", "meet singles",
            "singles near you", "girls near you", "women near you", "chat with girls", "girls waiting",
            "larkiyon se", "larkion se", "ladkiyon se", "nangi", "nanga", "gandi video", "gandi videos",
            "سیکس", "سیکسی", "ننگی", "ننگا", "گندی ویڈیو", "فحش", "پورن", "لڑکیوں سے بات", "لڑکیوں سے ملیں"
    };

    private Words() {}

    /** The phrase that matched, or null. */
    static String find(CharSequence text) {
        if (text == null || text.length() < 3) return null;
        String s = " " + normalise(text.toString()) + " ";
        for (String b : BAD) if (s.contains(" " + b + " ")) return b;
        return null;
    }

    static String normalise(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }
}
