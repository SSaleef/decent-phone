package com.decentphone.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Words and phrases that get a screen covered, in English, Roman Urdu / Hindi, Urdu and Hindi.
 * Whole words only: "Essex" is not "sex". Tricks such as "s3x", "p*rn" and "s.e.x" are caught too.
 */
final class Words {
    private static final String[] SEXUAL = clean(
            "sex", "sexy", "sexual", "porn", "porno", "pornhub", "xxx", "xnxx", "xvideos", "nude", "nudes",
            "nudity", "naked", "topless", "boobs", "boob", "hentai", "onlyfans", "only fans", "hookup",
            "hookups", "escort girl", "escort girls", "escort service", "call girl", "call girls",
            "strip club", "stripper", "striptease", "blowjob", "handjob", "masturbation", "orgasm",
            "dick pic", "dick pics", "pussy", "milf", "camgirl", "cam girls", "horny", "hot girls",
            "hot bhabhi", "hot aunty", "desi bhabhi", "desi aunty", "adult video", "adult videos",
            "blue film", "blue films", "click here to meet", "tap here to meet", "click to meet",
            "meet girls", "meet hot", "meet singles", "singles near you", "girls near you",
            "women near you", "chat with girls", "girls waiting", "private video call", "video call girls",
            // Roman Urdu and Hindi
            "larkiyon se baat", "larkion se baat", "ladkiyon se baat", "larkiyon se milo", "ladkiyon se milo",
            "larkiyon ke number", "ladkiyon ke number", "nangi", "nangay", "nange", "nanga", "nangi larki",
            "gandi video", "gandi videos", "gandi film", "gandi baat", "gandi baatein", "fahash", "fahashi",
            "ashleel", "sexi", "seksi", "chudai", "chudayi", "boobies",
            // Urdu
            "سیکس", "سیکسی", "ننگی", "ننگے", "ننگا", "برہنہ", "گندی ویڈیو", "گندی ویڈیوز", "گندی فلم", "بلیو فلم",
            "فحش", "فحاشی", "پورن", "چدائی", "لڑکیوں سے بات", "لڑکیوں سے ملیں", "لڑکیوں کے نمبر",
            // Hindi
            "सेक्स", "सेक्सी", "पोर्न", "नंगी", "नंगे", "नंगा", "अश्लील", "गंदी वीडियो", "गंदी फिल्म", "ब्लू फिल्म",
            "देसी भाभी", "हॉट भाभी", "चुदाई", "लड़कियों से बात", "लड़कियों से मिलें", "लड़कियों के नंबर");

    /** Abuse. The parent can allow these separately. */
    private static final String[] SWEARS = clean(
            "fuck", "fucked", "fucker", "fucking", "motherfucker", "bitch", "bitches", "slut", "sluts", "whore",
            "whores", "asshole", "bastard", "cunt",
            "randi", "kanjri", "kanjar", "chutiya", "chutia", "chutya", "choot", "madarchod", "maderchod",
            "madarchood", "bhenchod", "behenchod", "behnchod", "banchod", "bhosdike", "bhosdi", "bhosri",
            "gandu", "gaandu", "haramzada", "haramzadi", "haramkhor", "harami",
            "رنڈی", "کنجری", "کنجر", "چوتیا", "مادرچود", "مادر چود", "بہن چود", "بھین چود", "گانڈو", "حرامزادہ",
            "حرامزادی", "حرامی",
            "रंडी", "चूतिया", "मादरचोद", "बहनचोद", "भोसड़ी", "भोसड़ीके", "गांडू", "हरामी", "हरामजादा");

    /** Innocent phrases that contain a listed word. Removed before checking. */
    private static final String[] FINE = clean("nanga parbat", "ننگا پربت", "नंगा पर्वत", "nange paon", "nangay paon",
            "ننگے پاؤں", "नंगे पांव", "sexual harassment", "same sex", "opposite sex", "sex education");

    private static final Pattern ODD = Pattern.compile("[\\p{L}0-9@$!*]{3,20}");

    private Words() {}

    /** The sexual or "meet girls" phrase that matched, or null. */
    static String find(CharSequence text) { return find(text, false); }

    static String find(CharSequence text, boolean swearsToo) {
        if (text == null || text.length() < 3) return null;
        String s = " " + normalise(text.toString()) + undisguise(text) + " ";
        for (String f : FINE) s = s.replace(" " + f + " ", " ");
        String hit = first(s, SEXUAL);
        return hit != null || !swearsToo ? hit : first(s, SWEARS);
    }

    private static String first(String s, String[] list) {
        for (String b : list) if (s.contains(" " + b + " ")) return b;
        return null;
    }

    static String normalise(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک').replace('ه', 'ہ')
                .replaceAll("[\\u200B-\\u200F\\u2060\\uFE0F]", "")
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    /** Plain spellings of disguised words, to be checked as well. */
    private static String undisguise(CharSequence text) {
        StringBuilder out = new StringBuilder();
        String lower = text.toString().toLowerCase(Locale.ROOT);
        Matcher m = ODD.matcher(lower);
        while (m.find()) {
            String w = m.group();
            if (!w.matches(".*\\p{L}.*")) continue;
            String plain = w.replace('3', 'e').replace('0', 'o').replace('1', 'i').replace('!', 'i')
                    .replace('4', 'a').replace('@', 'a').replace('5', 's').replace('$', 's');
            plain = plain.replaceAll("(\\p{L})\\1{2,}", "$1"); // seeeex -> sex
            int stars = plain.length() - plain.replace("*", "").length();
            if (stars == 0) {
                if (!plain.equals(w)) out.append(' ').append(plain);
            } else if (stars < plain.length() - 1) {
                Pattern p = Pattern.compile(plain.replace("*", "."));
                for (String[] list : new String[][]{SEXUAL, SWEARS}) {
                    for (String b : list) if (b.length() == plain.length() && p.matcher(b).matches()) out.append(' ').append(b);
                }
            }
        }
        // s.e.x or s e x
        Matcher spaced = Pattern.compile("(?<![\\p{L}\\p{N}])(?:[a-z][ ._-]){2,9}[a-z](?![\\p{L}\\p{N}])").matcher(lower);
        while (spaced.find()) out.append(' ').append(spaced.group().replaceAll("[ ._-]", ""));
        return out.toString();
    }

    private static String[] clean(String... list) {
        List<String> out = new ArrayList<>();
        for (String s : list) out.add(normalise(s));
        return out.toArray(new String[0]);
    }
}
