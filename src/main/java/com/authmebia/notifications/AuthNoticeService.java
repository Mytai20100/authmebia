package com.authmebia.notifications;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;

public final class AuthNoticeService {

    private static final long KEEP_TICKS = 20L * 60L * 60L;

    private final AuthMeBia plugin;

    public AuthNoticeService(AuthMeBia plugin) {
        this.plugin = plugin;
    }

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
