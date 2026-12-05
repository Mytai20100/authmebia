package com.authmebia.listeners.emailguard;

import com.authmebia.AuthMeBia;
import com.authmebia.data.PlayerDataStore;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Tracks how many times a player has run out of wrong-code attempts and
 * escalates the penalty from a kick to a temporary ban.
 *
 * <p>Each exhausted code session (registration email, forgot password, unreg
 * verification) is one offense and always kicks the player. Once the offense
 * count reaches {@code attempts.email.ban_after_offenses} the offending IP is
 * temporarily banned instead, and every further offense keeps escalating
 * through {@code attempts.email.ban_durations_seconds}. A correct code clears
 * the counter, and offenses older than
 * {@code attempts.email.offense_reset_minutes} are forgotten.</p>
 *
 * <p>The counter is stored in {@code data/<uuid>/data.yml}, so a restart or
 * reload cannot be used to reset the escalation.</p>
 */
public final class EmailAttemptGuard {

    private final AuthMeBia plugin;
    private final PlayerDataStore store;
    private final Map<UUID, Integer> offenses = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastOffense = new ConcurrentHashMap<>();

    public EmailAttemptGuard(AuthMeBia plugin, PlayerDataStore store) {
        this.plugin = plugin;
        this.store = store;
        load();
    }

    private long resetMillis() {
        return Math.max(1, plugin.cfg().emailOffenseResetMinutes()) * 60_000L;
    }

    private void load() {
        File[] dirs = store.listPlayerDirs();
        if (dirs == null) return;
        for (File dir : dirs) {
            UUID uuid;
            try {
                uuid = UUID.fromString(dir.getName());
            } catch (IllegalArgumentException e) {
                continue;
            }
            YamlConfiguration yaml = store.load(uuid);
            int count = yaml.getInt("email_offenses", 0);
            if (count <= 0) continue;

            Long last = readInstant(yaml, "email_last_offense");
            if (last == null || System.currentTimeMillis() - last > resetMillis()) {
                reset(uuid);
                continue;
            }
            offenses.put(uuid, count);
            lastOffense.put(uuid, last);
        }
    }

    private static Long readInstant(YamlConfiguration yaml, String key) {
        String raw = yaml.getString(key);
        if (raw == null || raw.isBlank()) return null;
        try {
            return Instant.parse(raw.trim()).toEpochMilli();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public int maxTries() {
        return plugin.cfg().emailMaxTries();
    }

    /**
     * Records one exhausted code session and returns the message the caller
     * should disconnect the player with.
     */
    public Component registerOffense(UUID uuid, String name, String ip) {
        long now = System.currentTimeMillis();
        int level = 1;
        if (uuid != null) {
            Long last = lastOffense.get(uuid);
            if (last != null && now - last > resetMillis()) {
                offenses.remove(uuid);
            }
            level = offenses.merge(uuid, 1, Integer::sum);
            lastOffense.put(uuid, now);
            persist(uuid, name, level, now);
        }

        int banAfter = plugin.cfg().emailBanAfterOffenses();
        if (banAfter > 0 && level >= banAfter) {
            long seconds = plugin.cfg().emailBanDurationSeconds(level - banAfter + 1);
            if (ip != null && !ip.isBlank() && seconds > 0) {
                plugin.ipGuard().ban(ip, seconds, plugin.lang().emailBanReason(ip));
                return plugin.lang().disconnectEmailBanned(name, ip);
            }
        }
        return plugin.lang().disconnectTooManyAttempts(name, ip);
    }

    /**
     * Clears the offense counter after a code was entered correctly.
     */
    public void clear(UUID uuid) {
        if (uuid == null) return;
        offenses.remove(uuid);
        lastOffense.remove(uuid);
        reset(uuid);
    }

    private void persist(UUID uuid, String name, int level, long lastMillis) {
        ReentrantLock lock = store.lockFor(uuid);
        lock.lock();
        try {
            YamlConfiguration yaml = store.load(uuid);
            if (name != null) yaml.set("name", name);
            yaml.set("uuid", uuid.toString());
            yaml.set("email_offenses", level);
            yaml.set("email_last_offense", Instant.ofEpochMilli(lastMillis).toString());
            if (!store.save(uuid, yaml)) {
                plugin.getLogger().warning("Failed to save email attempt state for " + uuid);
            }
        } finally {
            lock.unlock();
        }
    }

    private void reset(UUID uuid) {
        offenses.remove(uuid);
        lastOffense.remove(uuid);
        ReentrantLock lock = store.lockFor(uuid);
        lock.lock();
        try {
            File file = store.fileFor(uuid);
            if (!file.exists()) return;
            YamlConfiguration yaml = store.load(uuid);
            if (!yaml.contains("email_offenses") && !yaml.contains("email_last_offense")) {
                return;
            }
            yaml.set("email_offenses", null);
            yaml.set("email_last_offense", null);
            boolean stillHasData = yaml.getBoolean("bypass", false)
                    || yaml.getBoolean("recover", false)
                    || yaml.contains("toasts_shown") || yaml.contains("dismissed");
            if (stillHasData) {
                store.save(uuid, yaml);
            } else {
                store.deleteIfEmpty(file);
            }
        } finally {
            lock.unlock();
        }
    }
}
