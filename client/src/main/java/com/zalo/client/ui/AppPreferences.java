package com.zalo.client.ui;

import java.util.prefs.Preferences;

public final class AppPreferences {
    private static final Preferences PREFS = Preferences.userNodeForPackage(AppPreferences.class);

    private AppPreferences() { }

    public static boolean inAppNotifications() {
        return PREFS.getBoolean("notifications.inApp", true);
    }

    public static void setInAppNotifications(boolean enabled) {
        PREFS.putBoolean("notifications.inApp", enabled);
    }

    public static boolean soundNotifications() {
        return PREFS.getBoolean("notifications.sound", true);
    }

    public static void setSoundNotifications(boolean enabled) {
        PREFS.putBoolean("notifications.sound", enabled);
    }

    public static boolean desktopNotifications() {
        return PREFS.getBoolean("notifications.desktop", true);
    }

    public static void setDesktopNotifications(boolean enabled) {
        PREFS.putBoolean("notifications.desktop", enabled);
    }
}
