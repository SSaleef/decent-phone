package com.decentphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RiskScorerTest {
    private static AppFacts app(String label, String pkg, boolean store) {
        AppFacts f = new AppFacts();
        f.label = label;
        f.packageName = pkg;
        f.fromStore = store;
        return f;
    }

    private static RiskScorer.Level level(AppFacts f) { return RiskScorer.score(f).level; }

    @Test public void ordinaryStoreAppIsGreen() {
        AppFacts f = app("Notes", "com.example.notes", true);
        f.startsAtBoot = true;
        assertEquals(RiskScorer.Level.GREEN, level(f));
    }

    @Test public void realWhatsAppIsGreenEvenWithOverlay() {
        AppFacts f = app("WhatsApp", "com.whatsapp", true);
        f.overlayAllowed = f.overlayRequested = f.readsCalls = f.fullScreen = true;
        assertEquals(RiskScorer.Level.GREEN, level(f));
    }

    @Test public void fakeWhatsAppIsRed() {
        assertEquals(RiskScorer.Level.RED, level(app("WhatsApp", "com.gbwhatsapp", false)));
        assertEquals(RiskScorer.Level.RED, level(app("WhatsApp", "com.whatsappx.free", true)));
    }

    @Test public void aftercallAdwareFromPlayStoreIsRed() {
        AppFacts f = app("Easy Calendar", "com.example.cal", true);
        f.overlayAllowed = f.overlayRequested = f.readsCalls = f.fullScreen = f.startsAtBoot = true;
        assertEquals(RiskScorer.Level.RED, level(f));
    }

    @Test public void hiddenLinkInstallWithOverlayIsRed() {
        AppFacts f = app("Update", "com.x.y", false);
        f.hasIcon = false;
        f.overlayAllowed = true;
        assertEquals(RiskScorer.Level.RED, level(f));
    }

    @Test public void linkInstallAloneIsNotFlagged() {
        assertEquals(RiskScorer.Level.GREEN, level(app("School App", "pk.school.app", false)));
    }

    @Test public void linkInstallWithOverlayIsYellow() {
        AppFacts f = app("My Tool", "com.my.tool", false);
        f.overlayAllowed = true;
        assertEquals(RiskScorer.Level.YELLOW, level(f));
    }

    @Test public void vpnAppFromLinkIsFlagged() {
        AppFacts f = app("Free VPN", "com.free.vpn", false);
        f.vpn = true;
        assertEquals(RiskScorer.Level.YELLOW, level(f));
    }

    @Test public void adultNamesUseWholeWords() {
        assertTrue(RiskScorer.isAdult(app("Meet Girls - Live", "a.b", true)));
        assertTrue(RiskScorer.isAdult(app("Puzzle", "com.sex.puzzle", true)));
        assertFalse(RiskScorer.isAdult(app("Essex News", "uk.essex.news", true)));
        assertFalse(RiskScorer.isAdult(app("Middlesex Bank", "com.middlesex", true)));
    }
}
