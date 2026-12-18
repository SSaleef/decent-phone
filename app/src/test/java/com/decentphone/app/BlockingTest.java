package com.decentphone.app;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class BlockingTest {
    @Test public void wordsAreWholeWords() {
        assertNotNull(Words.find("Hot SEX video!!"));
        assertNotNull(Words.find("Click here to meet someone"));
        assertNotNull(Words.find("#onlyfans link in bio"));
        assertNotNull(Words.find("لڑکیوں سے بات کریں"));
        assertNull(Words.find("Essex and Middlesex weather"));
        assertNull(Words.find("Nice to meet you"));
        assertNull(Words.find("Cricket highlights"));
        assertNull(Words.find(null));
    }

    @Test public void manyLanguages() {
        for (String bad : new String[]{"Nangi larki ki video", "gandi videos dekho", "ننگی تصویر", "ننگي تصوير",
                "सेक्सी वीडियो", "लड़कियों से बात करो", "अश्लील", "s3x chat", "P0RN", "p*rn", "seeeexy", "s.e.x", "n u d e"}) {
            assertNotNull(bad, Words.find(bad));
        }
        for (String ok : new String[]{"Nanga Parbat trek", "ننگا پربت کی چوٹی", "नंगा पर्वत", "U S A", "2024 cricket",
                "Win 100 rupees!!!", "opposite sex", "5 star hotel", "***", "mehndi design", "bachon ki kahani",
                "बच्चों की कहानी", "بچوں کی کہانی", "Sussex", "kangaroo"}) {
            assertNull(ok, Words.find(ok, true));
        }
    }

    @Test public void swearsAreSeparate() {
        for (String s : new String[]{"you bitch", "f*ck", "behenchod", "حرامی", "चूतिया"}) {
            assertNull(s, Words.find(s, false));
            assertNotNull(s, Words.find(s, true));
        }
    }

    @Test public void downloadedList() {
        java.util.Set<String> s = Updates.parse("# note\nBadSite.COM\n0.0.0.0 tracker.example.net\nnot a site\n\nx.y");
        assertTrue(s.contains("badsite.com"));
        assertTrue(s.contains("tracker.example.net"));
        assertEquals(2, s.size());
        Domains.extra = s;
        assertTrue(Domains.blocked("www.badsite.com"));
        assertFalse(Domains.blocked("goodsite.com"));
        Domains.extra = new java.util.HashSet<>();
    }

    @Test public void versions() {
        assertTrue(Updates.newer("0.5", "0.4"));
        assertTrue(Updates.newer("0.10", "0.9"));
        assertTrue(Updates.newer("1.0.1", "1.0"));
        assertFalse(Updates.newer("0.4", "0.4"));
        assertFalse(Updates.newer(null, "0.4"));
    }

    @Test public void privateDnsServicesBlocked() {
        assertTrue(Domains.blocked("dns.google"));
        assertTrue(Domains.blocked("mozilla.cloudflare-dns.com"));
        assertFalse(Domains.blocked("www.cloudflare.com"));
        assertFalse(Domains.blocked("www.google.com"));
    }

    @Test public void settingsScreens() {
        String n = "Decent Phone";
        assertTrue(Guarded.dangerous(java.util.Arrays.asList("App info", "Decent Phone", "Uninstall", "Force stop"), n));
        assertTrue(Guarded.dangerous(java.util.Arrays.asList("Decent Phone", "Use Decent Phone"), n));
        assertTrue(Guarded.dangerous(java.util.Arrays.asList("Do you want to uninstall this app?", "Decent Phone"), n));
        assertFalse(Guarded.dangerous(java.util.Arrays.asList("Do you want to update this app?", "Decent Phone", "Update"), n));
        assertFalse(Guarded.dangerous(java.util.Arrays.asList("App info", "TikTok", "Uninstall"), n));
        assertFalse(Guarded.dangerous(java.util.Arrays.asList("Wi-Fi", "Bluetooth", "On"), n));
    }

    @Test public void sites() {
        for (String bad : new String[]{"onlyfans.com", "www.OnlyFans.com", "api.tinder.com", "x.pornsite.net",
                "anything.xxx", "pornhub.com."}) assertTrue(bad, Domains.blocked(bad));
        for (String ok : new String[]{"www.google.com", "essex.gov.uk", "notonly.com", "whatsapp.net",
                "nottinder.com.pk", "localhost", "instagram.com"}) assertFalse(ok, Domains.blocked(ok));
    }

    @Test public void safeSearch() {
        assertArrayEquals(Domains.GOOGLE_SAFE, Domains.safeAddress("www.google.com"));
        assertArrayEquals(Domains.GOOGLE_SAFE, Domains.safeAddress("www.google.com.pk"));
        assertArrayEquals(Domains.YOUTUBE_MODERATE, Domains.safeAddress("m.youtube.com"));
        assertNull(Domains.safeAddress("mail.google.com"));
    }

    private static byte[] lookup(String host, int type) {
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        m.writeBytes(new byte[]{0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0});
        for (String l : host.split("\\.")) { m.write(l.length()); m.writeBytes(l.getBytes()); }
        m.writeBytes(new byte[]{0, 0, (byte) type, 0, 1});
        byte[] d = m.toByteArray(), p = new byte[28 + d.length];
        p[0] = 0x45; p[3] = (byte) p.length; p[9] = 17;
        System.arraycopy(new byte[]{10, 111, (byte) 222, 1, 10, 111, (byte) 222, 2}, 0, p, 12, 8);
        p[20] = (byte) 0x9C; p[21] = 0x40; p[23] = 53; p[25] = (byte) (8 + d.length);
        System.arraycopy(d, 0, p, 28, d.length);
        return p;
    }

    @Test public void dnsReplies() {
        byte[] raw = lookup("www.google.com", 1);
        Dns.Query q = Dns.parse(raw, raw.length);
        assertEquals("www.google.com", q.host);
        assertEquals(1, q.type);
        byte[] p = Dns.wrap(q, Dns.address(q, Domains.GOOGLE_SAFE));
        assertEquals(0, Dns.checksum(p, 20));
        assertEquals(p.length, Dns.u16(p, 2));
        assertEquals(40000, Dns.u16(p, 22));
        assertArrayEquals(new byte[]{10, 111, (byte) 222, 2, 10, 111, (byte) 222, 1}, Arrays.copyOfRange(p, 12, 20));
        assertArrayEquals(Domains.GOOGLE_SAFE, Arrays.copyOfRange(p, p.length - 4, p.length));
        assertEquals(3, Dns.notFound(q)[3] & 15);
    }

    @Test public void brokenPacketsAreIgnored() {
        byte[] raw = lookup("example.com", 1);
        for (int n = 0; n < raw.length; n++) Dns.parse(Arrays.copyOf(raw, n), n);
        raw[28 + 12] = (byte) 200;
        assertNull(Dns.parse(raw, raw.length));
    }
}
