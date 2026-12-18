package com.decentphone.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Our own website list. The family DNS service (see FilterVpn) blocks many more adult sites. */
final class Domains {
    private static final Set<String> SITES = new HashSet<>(Arrays.asList(
            "onlyfans.com", "fansly.com", "fanvue.com", "fancentro.com", "manyvids.com", "chaturbate.com",
            "stripchat.com", "bongacams.com", "livejasmin.com", "cam4.com", "myfreecams.com", "omegle.com",
            "ome.tv", "chatroulette.com", "tinder.com", "gotinder.com", "badoo.com", "bumble.com",
            "hinge.co", "okcupid.com", "pof.com", "adultfriendfinder.com", "ashleymadison.com",
            "flirt.com", "tantanapp.com", "mocospace.com", "xhamster.com", "redtube.com", "youjizz.com",
            "spankbang.com", "dns.google", "dns.google.com", "cloudflare-dns.com", "one.one.one.one",
            "dns.quad9.net", "doh.opendns.com", "dns.adguard.com", "dns.adguard-dns.com", "dns.nextdns.io",
            "doh.dns.sb", "dns.alidns.com", "doh.pub", "dns.mullvad.net", "brazzers.com", "rule34.xxx", "nhentai.net", "erome.com", "literotica.com"));
    private static final Set<String> ENDINGS = new HashSet<>(Arrays.asList(
            "xxx", "porn", "sex", "sexy", "adult", "dating", "cam"));
    private static final String[] PARTS = {
            "porn", "xvideos", "xnxx", "hentai", "onlyfans", "xhamster", "sexcam", "sexchat", "sexvideo",
            "freesex", "camgirl", "livesex", "hookup", "escortgirl", "nudegirl", "fuck"};

    /** Google and YouTube addresses that keep their own adult filter switched on. */
    static final byte[] GOOGLE_SAFE = {(byte) 216, (byte) 239, 38, 120};
    static final byte[] YOUTUBE_MODERATE = {(byte) 216, (byte) 239, 38, 119};
    private static final Set<String> YOUTUBE = new HashSet<>(Arrays.asList(
            "www.youtube.com", "m.youtube.com", "youtube.com", "youtubei.googleapis.com",
            "youtube.googleapis.com", "www.youtube-nocookie.com"));

    /** Downloaded list (see Updates). */
    static volatile Set<String> extra = new HashSet<>();

    private Domains() {}

    static boolean blocked(String host) {
        String h = clean(host);
        if (ENDINGS.contains(h.substring(h.lastIndexOf('.') + 1))) return true;
        for (String d = h; ; d = d.substring(d.indexOf('.') + 1)) {
            if (SITES.contains(d) || extra.contains(d)) return true;
            if (d.indexOf('.') < 0) break;
        }
        for (String p : PARTS) if (h.contains(p)) return true;
        return false;
    }

    /** Fixed address for a safe version of the site, or null for normal lookup. */
    static byte[] safeAddress(String host) {
        String h = clean(host);
        if (YOUTUBE.contains(h)) return YOUTUBE_MODERATE;
        if (h.matches("www\\.google\\.(com|[a-z]{2}|com?\\.[a-z]{2})")) return GOOGLE_SAFE;
        return null;
    }

    private static String clean(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        return h.endsWith(".") ? h.substring(0, h.length() - 1) : h;
    }
}
