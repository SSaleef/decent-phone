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
