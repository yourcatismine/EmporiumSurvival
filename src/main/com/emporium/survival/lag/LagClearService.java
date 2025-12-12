package com.emporium.survival.lag;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Periodically trims entities when configured per-type or world totals are exceeded,
 * and records each clear action for the JSON API.
 */
public class LagClearService {
    private final EmporiumSurvival plugin;
    private BukkitRunnable task;

    private boolean enabled;
    private int checkIntervalTicks;
    private int worldTotalLimit;
    private int defaultPerTypeLimit;
    private int sampleRadius;
    private int nearPlayerRadius;
    private double alertMsptThreshold;
    private double alertTpsThreshold;
    private Map<EntityType, Integer> perTypeLimits = new HashMap<>();
    private Set<EntityType> ignoredTypes = new HashSet<>();

    private boolean apiEnabled;
    private String apiToken;
    private final Deque<LagClearEvent> events = new ArrayDeque<>();
    private static final int INTERNAL_LOG_LIMIT = 200; // safety cap
    // Global clear countdown
    private boolean globalClearEnabled;
    private int globalClearIntervalMinutes;
    private int globalClearRemainingMinutes;
    private BukkitRunnable globalClearTask;
    // Configurable messaging
    private String globalClearPrefix = "";
    private boolean playSoundOnClear = true;
    private String msgOneMinute = "Automatic clear in 1 minute.";
    private String msgFiveSeconds = "Automatic clear in 5 seconds!";
    private String msgCountdown = "{seconds}...";
    private String msgCleared = "Cleared {count} dropped item(s).";
    private BukkitRunnable secondsCountdownTask;
    private boolean secondsCountdownRunning = false;

    public LagClearService(EmporiumSurvival plugin) {
        this.plugin = plugin;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        enabled = plugin.getConfig().getBoolean("settings.lagclear.enabled", true);
        checkIntervalTicks = Math.max(20, plugin.getConfig().getInt("settings.lagclear.check-interval-ticks", 200));
        worldTotalLimit = Math.max(0, plugin.getConfig().getInt("settings.lagclear.world-total-limit", 1200));
        defaultPerTypeLimit = Math.max(0, plugin.getConfig().getInt("settings.lagclear.default-per-entity-limit", 0));
        sampleRadius = Math.max(1, plugin.getConfig().getInt("settings.lagclear.sample-radius", 50));
        nearPlayerRadius = Math.max(0, plugin.getConfig().getInt("settings.lagclear.near-player-radius", 20));
        alertMsptThreshold = Math.max(0, plugin.getConfig().getDouble("settings.lagclear.alert.mspt-threshold", 50.0));
        alertTpsThreshold = Math.max(0, plugin.getConfig().getDouble("settings.lagclear.alert.tps-threshold", 15.0));
        apiEnabled = plugin.getConfig().getBoolean("settings.lagclear.api.enabled", true);
        apiToken = plugin.getConfig().getString("settings.lagclear.api.token", "changeme-token");
        synchronized (events) { events.clear(); }

        // Load per-entity limits
        perTypeLimits = new HashMap<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("settings.lagclear.per-entity-limits");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                try {
                    EntityType type = EntityType.valueOf(key.toUpperCase());
                    int limit = sec.getInt(key, -1);
                    if (limit > 0) {
                        perTypeLimits.put(type, limit);
                    }
                } catch (IllegalArgumentException ignored) {
                    plugin.getLogger().warning("Unknown entity type in lagclear config: " + key);
                }
            }
        }

        // Load ignored entity types (never trimmed)
        ignoredTypes = new HashSet<>();
        List<String> ignoreNames = plugin.getConfig().getStringList("settings.lagclear.ignored-types");
        for (String name : ignoreNames) {
            try {
                EntityType type = EntityType.valueOf(name.toUpperCase());
                ignoredTypes.add(type);
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Unknown ignored entity type in lagclear config: " + name);
            }
        }
        ignoredTypes.add(EntityType.PLAYER); // always ignore players
        // Always ignore item entities to avoid clearing dropped items
        try { ignoredTypes.add(EntityType.ITEM); } catch (Throwable ignored) {}

        // Global clear countdown settings
        globalClearEnabled = plugin.getConfig().getBoolean("settings.lagclear.global-clear.enabled", true);
        globalClearIntervalMinutes = Math.max(1, plugin.getConfig().getInt("settings.lagclear.global-clear.interval-minutes", 10));
        globalClearRemainingMinutes = globalClearIntervalMinutes;
        // messages
        globalClearPrefix = plugin.getConfig().getString("settings.lagclear.global-clear.message-prefix", "");
        playSoundOnClear = plugin.getConfig().getBoolean("settings.lagclear.global-clear.play-sound", true);
        ConfigurationSection msgs = plugin.getConfig().getConfigurationSection("settings.lagclear.global-clear.messages");
        if (msgs != null) {
            msgOneMinute = msgs.getString("one-minute", msgOneMinute);
            msgFiveSeconds = msgs.getString("five-seconds", msgFiveSeconds);
            msgCountdown = msgs.getString("countdown", msgCountdown);
            msgCleared = msgs.getString("cleared", msgCleared);
        }
    }

    public void start() {
        stop();
        if (!enabled) {
            plugin.getLogger().info("LagClear disabled in config.");
            return;
        }
        task = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        };
        task.runTaskTimer(plugin, checkIntervalTicks, checkIntervalTicks);
        plugin.getLogger().info("LagClear running every " + checkIntervalTicks + " ticks.");

        // Start global clear countdown (per-minute ticks)
        if (globalClearEnabled) {
            if (globalClearTask != null) globalClearTask.cancel();
            globalClearTask = new BukkitRunnable() {
                @Override
                    public void run() {
                        try {
                            if (secondsCountdownRunning) return; // let the seconds task handle the final minute
                            globalClearRemainingMinutes--;
                            if (globalClearRemainingMinutes <= 0) {
                                // If the seconds countdown isn't running, start it now (handles interval==1 case).
                                if (!secondsCountdownRunning) {
                                    scheduleSecondsCountdown();
                                    return;
                                }
                                // otherwise perform immediate clear as a fallback
                                try { clearDroppedItems(); } catch (Throwable t) { /* swallow */ }
                                try { tick(); } catch (Throwable t) { /* swallow */ }
                                globalClearRemainingMinutes = globalClearIntervalMinutes;
                            } else {
                                // notify players at 1 minute and at useful intervals
                                if (globalClearRemainingMinutes == 1) {
                                    scheduleSecondsCountdown();
                                } else if (globalClearRemainingMinutes <= 5 || (globalClearRemainingMinutes % 5 == 0)) {
                                    String msg = "[LagClear] Automatic clear in " + globalClearRemainingMinutes + " minute(s).";
                                    for (Player p : Bukkit.getOnlinePlayers()) {
                                        try { if (p.isOp()) p.sendMessage(msg); } catch (Throwable ignored) {}
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
            };
            // schedule every minute (20 ticks * 60)
            globalClearTask.runTaskTimer(plugin, 20L * 60L, 20L * 60L);
            plugin.getLogger().info("Global LagClear countdown running every minute; interval=" + globalClearIntervalMinutes + " minutes.");
        }
    }

    public void stop() {
        try {
            if (task != null) {
                task.cancel();
                task = null;
            }
            if (globalClearTask != null) {
                globalClearTask.cancel();
                globalClearTask = null;
            }
            if (secondsCountdownTask != null) {
                secondsCountdownTask.cancel();
                secondsCountdownTask = null;
            }
        } catch (Throwable ignored) {}
    }

    private void tick() {
        try {
            for (World world : Bukkit.getWorlds()) {
                applyLimits(world);
            }
            // Also emit a performance-only alert when thresholds are breached even if no entities were removed.
            emitPerformanceAlertIfNeeded();
        } catch (Throwable t) {
            plugin.getLogger().warning("LagClear tick error: " + t.getMessage());
        }
    }

    private void emitPerformanceAlertIfNeeded() {
        double mspt = getCurrentMspt();
        double tps = getCurrentTps(mspt);
        boolean alert = false;
        if (alertMsptThreshold > 0 && mspt >= alertMsptThreshold) alert = true;
        if (alertTpsThreshold > 0 && tps > 0 && tps <= alertTpsThreshold) alert = true;
        if (!alert) return;

        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        LagClearEvent ev = new LagClearEvent(
                System.currentTimeMillis(),
                world == null ? "unknown" : world.getName(),
                "performance",
                "*",
                0,
                0,
                0,
                0,
                "unknown",
                java.util.Collections.<String>emptyList(),
                nearPlayerRadius,
                tps,
                mspt,
            true,
            "unknown"
        );
        synchronized (events) {
            events.addFirst(ev);
            while (events.size() > INTERNAL_LOG_LIMIT) events.removeLast();
        }
    }

    private void applyLimits(World world) {
        // Collect per-player samples and aggregate a unique pool restricted to sample radius
        java.util.Set<Entity> sampled = new java.util.HashSet<>();
        for (Player player : world.getPlayers()) {
            List<Entity> nearby = player.getNearbyEntities(sampleRadius, sampleRadius, sampleRadius);
            Map<EntityType, Integer> counts = new HashMap<>();
            Entity sample = null;
            for (Entity e : nearby) {
                EntityType type = e.getType();
                if (ignoredTypes.contains(type)) continue;
                if (e instanceof Player) continue;
                sampled.add(e);
                counts.put(type, counts.getOrDefault(type, 0) + 1);
                if (sample == null) sample = e;
            }

            for (Map.Entry<EntityType, Integer> entry : counts.entrySet()) {
                EntityType type = entry.getKey();
                int count = entry.getValue();
                int limit = perTypeLimits.getOrDefault(type, defaultPerTypeLimit);
                if (limit <= 0) continue;
                if (count > limit) {
                    recordEvent(world, sample, "type-limit", type.name(), count, count, limit, 0);
                }
            }
        }

        // World-level per-entity enforcement with removal, limited to sampled area
        Map<EntityType, List<Entity>> byType = new HashMap<>();
        List<Entity> all = new ArrayList<>();
        for (Entity e : sampled) {
            EntityType type = e.getType();
            byType.computeIfAbsent(type, k -> new ArrayList<>()).add(e);
            all.add(e);
        }

        for (Map.Entry<EntityType, List<Entity>> entry : byType.entrySet()) {
            EntityType type = entry.getKey();
            int limit = perTypeLimits.getOrDefault(type, defaultPerTypeLimit);
            if (limit <= 0) continue;
            List<Entity> list = entry.getValue();
            int before = list.size();
            if (before > limit) {
                list.sort((a, b) -> Integer.compare(a.getTicksLived(), b.getTicksLived())); // remove newest first
                int toRemove = before - limit;
                int removed = removeEntities(list, toRemove);
                Entity sample = list.isEmpty() ? null : list.get(0);
                recordEvent(world, sample, "type-limit", type.name(), before, before - removed, limit, removed);
            }
        }

        // World-total cap with removal back down to limit
        int total = all.size();
        if (worldTotalLimit > 0 && total > worldTotalLimit) {
            all.sort((a, b) -> Integer.compare(a.getTicksLived(), b.getTicksLived()));
            int toRemove = total - worldTotalLimit;
            int removed = removeEntities(all, toRemove);
            Entity sample = all.isEmpty() ? null : all.get(0);
            if (removed > 0) {
                recordEvent(world, sample, "world-total", "*", total, total - removed, worldTotalLimit, removed);
            }
        }
    }

    private int removeEntities(List<Entity> list, int toRemove) {
        int removed = 0;
        for (Entity le : list) {
            if (removed >= toRemove) break;
            try {
                le.remove();
                removed++;
            } catch (Throwable ignored) {}
        }
        return removed;
    }

    private void recordEvent(World world, Entity sample, String reason, String entityType, int before, int after, int limit, int removed) {
        String biome = "unknown";
        String coords = "unknown";
        List<String> nearPlayers = java.util.Collections.emptyList();
        if (sample != null) {
            try { biome = sample.getLocation().getBlock().getBiome().name(); } catch (Throwable ignored) {}
            try { nearPlayers = findNearbyPlayers(sample.getLocation(), nearPlayerRadius); } catch (Throwable ignored) {}
            try {
                org.bukkit.Location loc = sample.getLocation();
                coords = loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
            } catch (Throwable ignored) {}
        }

        double mspt = getCurrentMspt();
        double tps = getCurrentTps(mspt);
        boolean alert = false;
        if (alertMsptThreshold > 0 && mspt >= alertMsptThreshold) alert = true;
        if (alertTpsThreshold > 0 && tps > 0 && tps <= alertTpsThreshold) alert = true;

        // Skip logging if nothing was removed (to reduce noise), except performance alerts which always have removed=0
        if (removed <= 0 && !"performance".equals(reason)) return;

        LagClearEvent ev = new LagClearEvent(
                System.currentTimeMillis(),
                world == null ? "unknown" : world.getName(),
                reason,
                entityType,
                before,
                after,
                limit,
                removed,
                biome,
                nearPlayers,
                nearPlayerRadius,
                tps,
                mspt,
                alert,
                coords
        );
        // Skip logging if no nearby players (keep noise down)
        if (nearPlayers.isEmpty()) return;

        synchronized (events) {
            events.addFirst(ev);
            while (events.size() > INTERNAL_LOG_LIMIT) {
                events.removeLast();
            }
        }
    }

    /** Same as recordEvent but will always add the event regardless of nearby players. */
    private void recordEventForced(World world, Entity sample, String reason, String entityType, int before, int after, int limit, int removed) {
        String biome = "unknown";
        String coords = "unknown";
        List<String> nearPlayers = java.util.Collections.emptyList();
        if (sample != null) {
            try { biome = sample.getLocation().getBlock().getBiome().name(); } catch (Throwable ignored) {}
            try { nearPlayers = findNearbyPlayers(sample.getLocation(), nearPlayerRadius); } catch (Throwable ignored) {}
            try {
                org.bukkit.Location loc = sample.getLocation();
                coords = loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
            } catch (Throwable ignored) {}
        }

        double mspt = getCurrentMspt();
        double tps = getCurrentTps(mspt);
        boolean alert = false;
        if (alertMsptThreshold > 0 && mspt >= alertMsptThreshold) alert = true;
        if (alertTpsThreshold > 0 && tps > 0 && tps <= alertTpsThreshold) alert = true;

        LagClearEvent ev = new LagClearEvent(
                System.currentTimeMillis(),
                world == null ? "unknown" : world.getName(),
                reason,
                entityType,
                before,
                after,
                limit,
                removed,
                biome,
                nearPlayers,
                nearPlayerRadius,
                tps,
                mspt,
                alert,
                coords
        );

        synchronized (events) {
            events.addFirst(ev);
            while (events.size() > INTERNAL_LOG_LIMIT) {
                events.removeLast();
            }
        }
    }

    public List<LagClearEvent> getRecentEvents() {
        synchronized (events) {
            return new ArrayList<>(events);
        }
    }

    public boolean isApiEnabled() {
        return apiEnabled;
    }

    public String getApiToken() {
        return apiToken;
    }

    public String renderEventsJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"events\":[");
        List<LagClearEvent> snapshot;
        synchronized (events) {
            snapshot = new ArrayList<>(events);
            events.clear(); // do not resend previously logged entries
        }
        for (int i = 0; i < snapshot.size(); i++) {
            LagClearEvent ev = snapshot.get(i);
            if (i > 0) sb.append(',');
            sb.append('{')
              .append("\"ts\":\"").append(Instant.ofEpochMilli(ev.timestamp).toString()).append("\",")
              .append("\"world\":\"").append(jsonEscape(ev.world)).append("\",")
              .append("\"biome\":\"").append(jsonEscape(ev.biome)).append("\",")
              .append("\"entity\":\"").append(jsonEscape(ev.entityType)).append("\",")
              .append("\"howmany\":").append(ev.before).append(',')
              .append("\"removed\":").append(ev.removed).append(',')
              .append("\"tps\":").append(String.format(java.util.Locale.US, "%.2f", ev.tps)).append(',')
              .append("\"mspt\":").append(String.format(java.util.Locale.US, "%.2f", ev.mspt)).append(',')
              .append("\"alert\":").append(ev.alert).append(',')
              .append("\"coordinates\":\"").append(jsonEscape(ev.coords)).append("\",")
              .append("\"near-player\":{\"radius\":").append(ev.nearPlayerRadius).append(",\"players\":[");

            for (int p = 0; p < ev.nearPlayers.size(); p++) {
                if (p > 0) sb.append(',');
                sb.append("\"").append(jsonEscape(ev.nearPlayers.get(p))).append("\"");
            }
            sb.append("]}");
            sb.append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private List<String> findNearbyPlayers(org.bukkit.Location loc, int radius) {
        List<String> out = new ArrayList<>();
        if (loc == null || radius <= 0) return out;
        double r2 = radius * radius;
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                if (!p.getWorld().equals(loc.getWorld())) continue;
                if (p.getLocation().distanceSquared(loc) <= r2) {
                    out.add(p.getName());
                    if (out.size() >= 8) break; // cap list length
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private double getCurrentTps(double mspt) {
        // If we have an mspt sample, derive tps from it for consistency.
        if (mspt > 0) {
            double derived = 1000D / mspt;
            return Math.min(20D, derived);
        }

        // Otherwise fall back to any available TPS source (Paper/Spigot/NMS), choosing the freshest sample (index 0).
        try {
            Object server = Bukkit.getServer();
            try {
                java.lang.reflect.Method m = server.getClass().getMethod("getTPS");
                Object val = m.invoke(server);
                if (val instanceof double[]) {
                    double[] arr = (double[]) val;
                    if (arr.length > 0) return Math.min(20D, Math.max(0D, arr[0]));
                }
            } catch (Throwable ignored) {}
            try {
                Object spigot = server.getClass().getMethod("spigot").invoke(server);
                Object val = spigot.getClass().getMethod("getTPS").invoke(spigot);
                if (val instanceof double[]) {
                    double[] arr = (double[]) val;
                    if (arr.length > 0) return Math.min(20D, Math.max(0D, arr[0]));
                }
            } catch (Throwable ignored) {}
            try {
                Class<?> mcServerClass = Class.forName("net.minecraft.server.MinecraftServer");
                Object mcServer = mcServerClass.getMethod("getServer").invoke(null);
                java.lang.reflect.Field f = mcServerClass.getField("recentTps");
                Object val = f.get(mcServer);
                if (val instanceof double[]) {
                    double[] arr = (double[]) val;
                    if (arr.length > 0) return Math.min(20D, Math.max(0D, arr[0]));
                }
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        return -1D;
    }

    private double getCurrentMspt() {
        try {
            Object server = Bukkit.getServer();
            // Paper: getAverageTickTime()
            try {
                java.lang.reflect.Method m = server.getClass().getMethod("getAverageTickTime");
                Object val = m.invoke(server);
                if (val instanceof Double) return (Double) val;
            } catch (Throwable ignored) {}

            // NMS recentTickTimes (nanos). Average the most recent 20 samples for a near-real-time view.
            try {
                Class<?> mcServerClass = Class.forName("net.minecraft.server.MinecraftServer");
                Object mcServer = mcServerClass.getMethod("getServer").invoke(null);
                java.lang.reflect.Field f = mcServerClass.getDeclaredField("recentTickTimes");
                f.setAccessible(true);
                Object val = f.get(mcServer);
                if (val instanceof long[]) {
                    long[] arr = (long[]) val;
                    if (arr.length > 0) {
                        int take = Math.min(arr.length, 20);
                        long sum = 0;
                        for (int i = arr.length - take; i < arr.length; i++) {
                            sum += arr[i];
                        }
                        double avgNanos = sum / (double) take;
                        return avgNanos / 1_000_000D;
                    }
                }
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        return -1D;
    }

    private void sendBroadcastFormatted(String raw) {
        if (raw == null || raw.isEmpty()) return;
        String pref = globalClearPrefix == null ? "" : globalClearPrefix;
        String message = pref + raw;
        try {
            String coloured = ChatColor.translateAlternateColorCodes('&', message);
            for (Player p : Bukkit.getOnlinePlayers()) {
                try { p.sendMessage(coloured); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    /** Schedule a per-second 60s countdown that notifies players and performs the clear. */
    private void scheduleSecondsCountdown() {
        secondsCountdownRunning = true;
        // send the configured 1-minute message and play a short note-block sound
        sendBroadcastFormatted(msgOneMinute);
        try {
            for (Player p : Bukkit.getOnlinePlayers()) {
                try { p.playSound(p.getLocation(), "minecraft:block.note_block.bit", 1.0f, 1.0f); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        final String fiveMsg = msgFiveSeconds;
        final String countdownTpl = msgCountdown;

        if (secondsCountdownTask != null) secondsCountdownTask.cancel();
        secondsCountdownTask = new BukkitRunnable() {
            int secondsLeft = 60;
            @Override
            public void run() {
                try {
                    secondsLeft--;
                    if (secondsLeft == 5) {
                        sendBroadcastFormatted(fiveMsg);
                    }
                    if (secondsLeft <= 5 && secondsLeft > 0) {
                        sendBroadcastFormatted(countdownTpl.replace("{seconds}", String.valueOf(secondsLeft)));
                    }
                    if (secondsLeft <= 0) {
                        try { clearDroppedItems(); } catch (Throwable ignored) {}
                        try { tick(); } catch (Throwable ignored) {}
                        secondsCountdownRunning = false;
                        globalClearRemainingMinutes = globalClearIntervalMinutes;
                        this.cancel();
                    }
                } catch (Throwable ignored) {}
            }
        };
        secondsCountdownTask.runTaskTimer(plugin, 20L, 20L);
    }

    private String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Remove dropped item entities (EntityType.ITEM) from all worlds and record an event. */
    private void clearDroppedItems() {
        int totalRemoved = 0;
        for (World world : Bukkit.getWorlds()) {
            List<Entity> items = new ArrayList<>();
            for (Entity e : world.getEntities()) {
                try {
                    if (e.getType() == EntityType.ITEM) {
                        items.add(e);
                    }
                } catch (Throwable ignored) {}
            }

            int before = items.size();
            int removed = 0;
            Entity sample = items.isEmpty() ? null : items.get(0);
            for (Entity e : items) {
                try {
                    e.remove();
                    removed++;
                } catch (Throwable ignored) {}
            }
            totalRemoved += removed;
            if (removed > 0) {
                // Force-log the clear so the API receives every drop-clear regardless of nearby players
                recordEventForced(world, sample, "global-drop-clear", "ITEM", before, Math.max(0, before - removed), 0, removed);
                // No console logging here; notify players after loop using configured message and optional sound
            }
        }
        if (totalRemoved > 0) {
            String formatted = msgCleared.replace("{count}", String.valueOf(totalRemoved));
            sendBroadcastFormatted(formatted);
            if (playSoundOnClear) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    try { p.playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f); } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static final class LagClearEvent {
        final long timestamp;
        final String world;
        final String reason; // type-limit or world-total
        final String entityType; // entity name or * for total
        final int before;
        final int after;
        final int limit;
        final int removed;
        final String biome;
        final List<String> nearPlayers;
        final int nearPlayerRadius;
        final double tps;
        final double mspt;
        final boolean alert;
        final String coords;

        LagClearEvent(long timestamp, String world, String reason, String entityType, int before, int after, int limit, int removed, String biome, List<String> nearPlayers, int nearPlayerRadius, double tps, double mspt, boolean alert, String coords) {
            this.timestamp = timestamp;
            this.world = world;
            this.reason = reason;
            this.entityType = entityType;
            this.before = before;
            this.after = after;
            this.limit = limit;
            this.removed = removed;
            this.biome = biome;
            this.nearPlayers = nearPlayers;
            this.nearPlayerRadius = nearPlayerRadius;
            this.tps = tps;
            this.mspt = mspt;
            this.alert = alert;
            this.coords = coords;
        }
    }
}
