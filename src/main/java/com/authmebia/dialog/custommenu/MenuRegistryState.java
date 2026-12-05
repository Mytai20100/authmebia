package com.authmebia.dialog.custommenu;

/**
 * Bootstrap-to-plugin hand-off. Kept free of any dialog API reference so the
 * plugin can read it on servers that do not have the dialog registry at all.
 */
public final class MenuRegistryState {

    private static volatile boolean dialogApiPresent;
    private static volatile int registeredMenus;
    private static volatile String failure;

    private MenuRegistryState() {}

    public static void markApiPresent(boolean present) {
        dialogApiPresent = present;
    }

    public static boolean dialogApiPresent() {
        return dialogApiPresent;
    }

    public static void markRegistered(int menus) {
        registeredMenus = menus;
        failure = null;
    }

    public static int registeredMenus() {
        return registeredMenus;
    }

    public static void markFailed(String reason) {
        failure = reason;
    }

    public static String failure() {
        return failure;
    }
}
