package com.authmebia.listeners.fastlogin;

import org.bukkit.Bukkit;

/**
 * Presence check for FastLogin and its fork FastLoginPlus.
 *
 * <p>AuthMeBia does not call into either plugin. When {@code auto.fastlogin} is
 * on they are the ones that verify a premium or Bedrock identity and log the
 * player in through AuthMe, so AuthMeBia only has to know whether one of them
 * is installed and then wait for AuthMe to report the login.</p>
 */
public final class FastLogin {

    private FastLogin() {}

    public static boolean isPresent() {
        return pluginEnabled("FastLogin") || pluginEnabled("FastLoginPlus");
    }

    public static String name() {
        if (pluginEnabled("FastLogin")) return "FastLogin";
        if (pluginEnabled("FastLoginPlus")) return "FastLoginPlus";
        return null;
    }

    private static boolean pluginEnabled(String name) {
        try {
            org.bukkit.plugin.Plugin plugin = Bukkit.getPluginManager().getPlugin(name);
            return plugin != null && plugin.isEnabled();
        } catch (Throwable t) {
            return false;
        }
    }
}
