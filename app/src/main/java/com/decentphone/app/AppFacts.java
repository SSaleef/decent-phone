package com.decentphone.app;

/** What the scanner learned about one installed app. No Android types, so it can be unit tested. */
final class AppFacts {
    String packageName = "";
    String label = "";
    boolean fromStore;
    boolean hasIcon = true;
    boolean overlayAllowed;
    boolean overlayRequested;
    boolean fullScreen;
    boolean startsAtBoot;
    boolean readsCalls;
    boolean installsApps;
    boolean accessibilityOn;
    boolean deviceAdmin;
    boolean vpn;
}
