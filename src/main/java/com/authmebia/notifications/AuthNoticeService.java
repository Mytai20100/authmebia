package com.authmebia.notifications;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;

/**
 * Shows the configurable "you are not authenticated yet" title/subtitle while a
 * player still has to log in or register, and clears it once the flow ends
 * (login, register, logout, unregister, quit).
 *
 * The notice is independent of {@code dialog.enabled}: it is shown whether the
 * register/login screen is a dialog, an inventory, or AuthMe's chat commands.
 * It is only sent while the player is in the world, because a title cannot be
 * rendered during the configuration phase (the pre-spawn blocking dialog).
 */
public final class AuthNoticeService {

    // Vanilla caps the stay duration well below this; anything larger simply
    // means "stay until cleared", which is what stay_ticks: 0 asks for.
    private static final long KEEP_TICKS = 20L * 60L * 60L;

    private final AuthMeBia plugin;

    public AuthNoticeService(AuthMeBia plugin) {
        this.plugin = plugin;
    }

    /**
     * Shows the notice for the flow the player is about to go through.
     *
     * @param register true for the register notice, false for the login notice
     */
    public void show(Player player, Cfg cfg, boolean register) {
        if (player == null || !player.isOnline()) return;
        AuthNotice notice = resolve(cfg, register, player.getName());
        if (notice == null) return;

        Component title = notice.title() == null ? Component.empty() : notice.title();
        Component subtitle = notice.subtitle() == null ? Component.empty() : notice.subtitle();
        long stay = notice.stayTicks() <= 0 ? KEEP_TICKS : notice.stayTicks();
        Title.Times times = Title.Times.times(
                Duration.ofMillis(notice.fadeInTicks() * 50L),
                Duration.ofMillis(stay * 50L),
                Duration.ofMillis(notice.fadeOutTicks() * 50L));
        try {
            player.showTitle(Title.title(title, subtitle, times));
        } catch (Throwable ignored) {
        }
    }

    /**
     * Removes the notice from the player's screen.
     */
    public void clear(Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            player.clearTitle();
        } catch (Throwable ignored) {
        }
    }

    private AuthNotice resolve(Cfg cfg, boolean register, String playerName) {
        try {
            return cfg.authNotice(register, playerName);
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not build the auth notice: " + t.getMessage());
            return null;
        }
    }
}
