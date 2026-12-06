package com.authmebia.dialog.shared;

import com.authmebia.AuthMeBia;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared logging for the {@code <custom_screen:...>} / {@code <custom_menu:...>}
 * button tags.
 *
 * <p>A custom screen is re-parsed on every join, so a broken reference would
 * otherwise log on every login. Each distinct problem is reported once per
 * reload instead; {@link #reset()} runs on reload so a config edit is reported
 * again at the point where it is picked up.</p>
 */
public final class DialogTags {

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private DialogTags() {}

    public static void reset() {
        WARNED.clear();
    }

    public static void warnOnce(String dedupeKey, String message) {
        if (!WARNED.add(dedupeKey)) return;
        AuthMeBia plugin = AuthMeBia.get();
        if (plugin != null) {
            plugin.getLogger().warning(message);
        } else {
            System.err.println("[AuthMeBia] " + message);
        }
    }
}
