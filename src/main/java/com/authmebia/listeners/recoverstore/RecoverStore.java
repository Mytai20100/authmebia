package com.authmebia.listeners.recoverstore;

import com.authmebia.AuthMeBia;
import com.authmebia.data.PlayerDataStore;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public final class RecoverStore {

    private final AuthMeBia plugin;
    private final PlayerDataStore store;
    // uuid -> epoch millis when /bia recover was requested. A flag without a
    // readable timestamp is treated as expired (see load()).
    private final Map<UUID, Long> requestedAt = new ConcurrentHashMap<>();

    public RecoverStore(AuthMeBia plugin, PlayerDataStore store) {
        this.plugin = plugin;
        this.store = store;
        load();
    }

    private long ttlMillis() {
        long minutes = plugin.cfg().recoverFlagTtlMinutes();
        if (minutes <= 0) return 0L;
        return minutes * 60_000L;
    }

    private boolean isExpired(long requestedMillis) {
        long ttl = ttlMillis();
        if (ttl <= 0) return false;
        return System.currentTimeMillis() - requestedMillis > ttl;
    }

    private void load() {
        File[] dirs = store.listPlayerDirs();
        if (dirs == null) return;
        for (File dir : dirs) {
            try {
                UUID uuid = UUID.fromString(dir.getName());
                YamlConfiguration yaml = store.load(uuid);
                if (!yaml.getBoolean("recover", false)) continue;

                Long requested = readRequestedAt(yaml);
                if (requested == null) {
                    // Flags written before the TTL existed carry no readable
                    // timestamp, so their age cannot be proven. Treat them as
                    // expired instead of leaving them armed forever.
                    plugin.getLogger().info("Dropping recover flag for " + uuid
                            + ": no recover_requested timestamp stored. Re-run /bia recover if it is still needed.");
                    clear(uuid);
                    continue;
                }
                if (isExpired(requested)) {
                    plugin.getLogger().info("Dropping recover flag for " + uuid
                            + ": requested at " + Instant.ofEpochMilli(requested)
                            + ", older than recover.flag_ttl_minutes.");
                    clear(uuid);
                    continue;
                }
                requestedAt.put(uuid, requested);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping recover entry with invalid folder name: " + dir.getName());
            }
        }
    }

    private static Long readRequestedAt(YamlConfiguration yaml) {
        String raw = yaml.getString("recover_requested");
        if (raw == null || raw.isBlank()) return null;
        try {
            return Instant.parse(raw.trim()).toEpochMilli();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public boolean isFlagged(UUID uuid) {
        if (uuid == null) return false;
        Long requested = requestedAt.get(uuid);
        if (requested == null) return false;
        if (!isExpired(requested)) return true;

        requestedAt.remove(uuid);
        plugin.getLogger().info("Recover flag for " + uuid + " expired; the next login will use the normal dialog.");
        clear(uuid);
        return false;
    }

    public boolean flag(UUID uuid, String name) {
        long now = System.currentTimeMillis();
        ReentrantLock lock = store.lockFor(uuid);
        lock.lock();
        try {
            YamlConfiguration yaml = store.load(uuid);
            if (name != null) yaml.set("name", name);
            yaml.set("uuid", uuid.toString());
            yaml.set("recover", true);
            yaml.set("recover_requested", Instant.ofEpochMilli(now).toString());

            if (!store.save(uuid, yaml)) {
                plugin.getLogger().warning("Failed to flag " + uuid + " for recovery");
                return false;
            }
        } finally {
            lock.unlock();
        }
        requestedAt.put(uuid, now);
        return true;
    }

    public void clear(UUID uuid) {
        requestedAt.remove(uuid);

        ReentrantLock lock = store.lockFor(uuid);
        lock.lock();
        try {
            File file = store.fileFor(uuid);
            YamlConfiguration yaml = store.load(uuid);
            boolean hadAnyData = file.exists() || yaml.contains("recover");
            if (!hadAnyData) return;

            yaml.set("recover", null);
            yaml.set("recover_requested", null);

            boolean stillHasData = yaml.getBoolean("bypass", false)
                    || yaml.contains("toasts_shown") || yaml.contains("dismissed");
            if (stillHasData) {
                if (!store.save(uuid, yaml)) {
                    plugin.getLogger().warning("Failed to clear recover flag for " + uuid);
                }
                return;
            }

            if (!store.deleteIfEmpty(file)) {
                plugin.getLogger().warning("Failed to clear recover flag for " + uuid);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Drops every expired in-memory flag. Called on join so a flag that
     * expired while the server was running is cleaned up even if the player
     * never triggers a recover check.
     */
    public void sweepExpired() {
        if (requestedAt.isEmpty()) return;
        Iterator<Map.Entry<UUID, Long>> it = requestedAt.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (isExpired(entry.getValue())) {
                UUID uuid = entry.getKey();
                it.remove();
                plugin.getLogger().info("Recover flag for " + uuid
                        + " expired; clearing it and using the normal login dialog next time.");
                clear(uuid);
            }
        }
    }
}
