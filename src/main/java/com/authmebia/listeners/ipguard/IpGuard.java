package com.authmebia.listeners.ipguard;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.lang.Lang;
import org.bukkit.BanList;
import org.bukkit.Bukkit;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class IpGuard {

    /**
     * How long a recorded ban level keeps counting towards escalation. Without
     * this an IP that once reached level 4 would stay there for the lifetime of
     * the server process, so a single bad day would make every later ban the
     * maximum length.
     */
    private static final long BAN_LEVEL_RESET_MS = java.util.concurrent.TimeUnit.HOURS.toMillis(24);

    private final Map<String, AtomicInteger> failuresByIp = new ConcurrentHashMap<>();
    private final Map<String, BanLevel> banLevelByIp = new ConcurrentHashMap<>();

    private record BanLevel(int level, long recordedAt) {}

    public void recordFailure(String ip, Cfg cfg, Lang lang) {
        if (ip == null || ip.isBlank()) return;
        if (!cfg.ipBanEnabled()) return;

        int count = failuresByIp.computeIfAbsent(ip, k -> new AtomicInteger(0)).incrementAndGet();
        int threshold = cfg.ipBanThreshold();
        if (threshold <= 0 || count < threshold) return;

        failuresByIp.remove(ip);
        int level = nextBanLevel(ip);
        long seconds = cfg.ipBanDurationSeconds(level);
        applyBan(ip, seconds, lang);
    }

    /**
     * Records one ban for this IP and returns the new escalation level. The
     * whole read-modify-write runs under {@code compute}, so two concurrent
     * failures cannot both observe the same level and issue the same ban twice.
     */
    private int nextBanLevel(String ip) {
        long now = System.currentTimeMillis();
        BanLevel updated = banLevelByIp.compute(ip, (key, previous) -> {
            int level = previous == null || now - previous.recordedAt() > BAN_LEVEL_RESET_MS
                    ? 1 : previous.level() + 1;
            return new BanLevel(level, now);
        });
        return updated == null ? 1 : updated.level();
    }

    public void clearFailures(String ip) {
        if (ip == null) return;
        failuresByIp.remove(ip);
    }

    /**
     * Drops all in-memory state for this IP. Called when the address is no
     * longer relevant (successful login) so neither the counter nor the
     * escalation level grows without bound.
     */
    public void forget(String ip) {
        if (ip == null) return;
        failuresByIp.remove(ip);
        banLevelByIp.remove(ip);
    }

    /**
     * Applies a temporary IP ban without touching the failure counter. Used by
     * the email attempt guard when an offense escalates to a ban.
     */
    public void ban(String ip, long seconds, String reason) {
        if (ip == null || ip.isBlank()) return;
        applyBan(ip, seconds, reason);
    }

    private void applyBan(String ip, long seconds, Lang lang) {
        applyBan(ip, seconds, lang.ipBanReason(ip));
    }

    private void applyBan(String ip, long seconds, String reason) {
        AuthMeBia plugin = AuthMeBia.get();
        if (plugin == null) {
            try {
                BanList<String> banList = Bukkit.getBanList(BanList.Type.IP);
                Duration duration = seconds > 0 ? Duration.ofSeconds(seconds) : null;
                banList.addBan(ip, reason, duration, "AuthMeBia");
            } catch (Exception e) {
            }
            return;
        }
        plugin.scheduler().runGlobal(() -> {
            try {
                BanList<String> banList = Bukkit.getBanList(BanList.Type.IP);
                Duration duration = seconds > 0 ? Duration.ofSeconds(seconds) : null;
                banList.addBan(ip, reason, duration, "AuthMeBia");
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to apply IP ban for " + ip + ": " + e.getMessage());
            }
        });
    }

    public static String resolveIp(io.papermc.paper.connection.PlayerConfigurationConnection conn) {
        if (conn == null) return null;
        return resolveIp(conn.getClientAddress());
    }

    public static String resolveIp(java.net.InetSocketAddress address) {
        if (address == null || address.getAddress() == null) return null;
        return address.getAddress().getHostAddress();
    }
}
