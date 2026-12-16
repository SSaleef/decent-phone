package com.decentphone.app;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Just enough IPv4 / UDP / DNS to answer website lookups on the phone itself. */
final class Dns {
    static final int TYPE_A = 1;

    /** One lookup taken from the VPN tunnel. */
    static final class Query {
        byte[] packet;      // whole IP packet
        int ipHeader;       // length of the IP header
        byte[] message;     // DNS message
        int questionEnd;    // offset in message just after the question
        String host;
        int type;
    }

    private Dns() {}

    /** Returns null for anything that is not a normal single-question DNS lookup. */
    static Query parse(byte[] buf, int len) {
        if (len < 40 || (buf[0] >> 4 & 15) != 4 || buf[9] != 17) return null;
        int ip = (buf[0] & 15) * 4;
        if (ip < 20 || len < ip + 8 + 17 || u16(buf, ip + 2) != 53) return null;
        int end = Math.min(len, ip + u16(buf, ip + 4));
        if (end < ip + 8 + 17) return null;
        Query q = new Query();
        q.packet = Arrays.copyOf(buf, len);
        q.ipHeader = ip;
        q.message = Arrays.copyOfRange(buf, ip + 8, end);
        byte[] m = q.message;
        if ((m[2] & 0x80) != 0 || u16(m, 4) != 1) return null;
        StringBuilder host = new StringBuilder();
        int i = 12;
        while (i < m.length && m[i] != 0) {
            int n = m[i] & 255;
            if (n > 63 || i + 1 + n >= m.length) return null;
            if (host.length() > 0) host.append('.');
            host.append(new String(m, i + 1, n, StandardCharsets.ISO_8859_1));
            i += n + 1;
        }
        if (i + 5 > m.length) return null;
        q.host = host.toString();
        q.type = u16(m, i + 1);
        q.questionEnd = i + 5;
        return q;
    }

    /** "This site does not exist." */
    static byte[] notFound(Query q) { return reply(q, 3, null); }

    /** "Site exists but has nothing of this type", so the phone uses the A answer instead. */
    static byte[] empty(Query q) { return reply(q, 0, null); }

    static byte[] address(Query q, byte[] ipv4) { return reply(q, 0, ipv4); }

    private static byte[] reply(Query q, int code, byte[] ipv4) {
        byte[] m = Arrays.copyOf(q.message, q.questionEnd + (ipv4 == null ? 0 : 16));
        m[2] = (byte) (0x80 | (q.message[2] & 0x01)); // answer, keep "recursion desired"
        m[3] = (byte) (0x80 | code);                  // recursion available + result
        m[6] = 0; m[7] = (byte) (ipv4 == null ? 0 : 1);
        m[8] = m[9] = m[10] = m[11] = 0;
        if (ipv4 != null) {
            byte[] record = {(byte) 0xC0, 12, 0, 1, 0, 1, 0, 0, 1, 44, 0, 4,
                    ipv4[0], ipv4[1], ipv4[2], ipv4[3]};
            System.arraycopy(record, 0, m, q.questionEnd, 16);
        }
        return m;
    }

    /** Wraps a DNS answer in an IP packet going back to the app that asked. */
    static byte[] wrap(Query q, byte[] answer) {
        byte[] p = new byte[28 + answer.length];
        p[0] = 0x45;
        put16(p, 2, p.length);
        p[6] = 0x40; // do not fragment
        p[8] = 64;
        p[9] = 17;
        System.arraycopy(q.packet, 16, p, 12, 4);
        System.arraycopy(q.packet, 12, p, 16, 4);
        put16(p, 10, checksum(p, 20));
        put16(p, 20, 53);
        put16(p, 22, u16(q.packet, q.ipHeader));
        put16(p, 24, 8 + answer.length);
        System.arraycopy(answer, 0, p, 28, answer.length); // UDP checksum 0 = not used
        return p;
    }

    static int checksum(byte[] b, int len) {
        int sum = 0;
        for (int i = 0; i < len; i += 2) sum += u16(b, i);
        while (sum >> 16 != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        return ~sum & 0xFFFF;
    }

    static int u16(byte[] b, int i) { return (b[i] & 255) << 8 | (b[i + 1] & 255); }

    private static void put16(byte[] b, int i, int v) { b[i] = (byte) (v >> 8); b[i + 1] = (byte) v; }
}
