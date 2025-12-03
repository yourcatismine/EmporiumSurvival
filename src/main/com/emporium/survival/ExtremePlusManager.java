package com.emporium.survival;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.Collection;

/**
 * Implements EXTREME_PLUS behaviors: extra spawns at night and stronger mob damage.
 * This class is conservative and respects the performance caps from the config.
 */
public class ExtremePlusManager implements Listener {

    private final JavaPlugin plugin;
    private final ServerDifficulty difficulty;
    private final Random random = new Random();

    // Config values
    private double spawnMultiplier = 3.0;
    private double mobDamageMultiplier = 2.5;
    private double nightLengthMultiplier = 2.5;

    // Performance caps
    private int maxExtraSpawnsPerTick = 8;
    private int nightSpawnBurstCap = 32;
    private long spawnCooldownMillis = 120_000L; // default 2 minutes

    // Track last spawn time per world to enforce cooldowns
    private final Map<World, Long> lastSpawnMillis = new HashMap<>();

    // simple mob palette for extra spawns
    private final List<EntityType> hostileMobs = Arrays.asList(
            EntityType.ZOMBIE,
            EntityType.SKELETON,
            EntityType.CREEPER,
            EntityType.SPIDER,
            EntityType.DROWNED,
            EntityType.HUSK
    );

    // Auto-clean config
    private boolean autoCleanEnabled = true;
    private int totalMobCap = 1000;
    private int perMobTypeCap = 500;
    private int cleanupIntervalTicks = 200;
    private boolean logRemovals = false;

    // Vanilla-like spawn rules and ignored worlds
    private boolean useVanillaRules = true;
    private final List<String> ignoredWorldNames = new ArrayList<>();

    public ExtremePlusManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.difficulty = ServerDifficulty.EXTREME_PLUS;

        loadConfig();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Schedule a spawn task that runs every 40 ticks and spawns extra mobs near players at night.
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    performNightSpawns();
                } catch (Throwable t) {
                    plugin.getLogger().warning("ExtremePlus spawn task error: " + t.getMessage());
                }
            }
        }.runTaskTimer(plugin, 40L, 40L);

        // Schedule periodic cleanup if enabled
        if (autoCleanEnabled) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    try {
                        performCleanup();
                    } catch (Throwable t) {
                        plugin.getLogger().warning("ExtremePlus cleanup task error: " + t.getMessage());
                    }
                }
            }.runTaskTimer(plugin, cleanupIntervalTicks, cleanupIntervalTicks);
        }

        plugin.getLogger().info("ExtremePlusManager enabled");
    }

    private void loadConfig() {
        spawnMultiplier = plugin.getConfig().getDouble("settings.extreme-plus.spawn-multiplier", spawnMultiplier);
        mobDamageMultiplier = plugin.getConfig().getDouble("settings.extreme-plus.mob-damage-multiplier", mobDamageMultiplier);
        nightLengthMultiplier = plugin.getConfig().getDouble("settings.extreme-plus.night-length-multiplier", nightLengthMultiplier);

        maxExtraSpawnsPerTick = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.max-extra-spawns-per-tick", maxExtraSpawnsPerTick);
        nightSpawnBurstCap = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.night-spawn-burst-cap", nightSpawnBurstCap);
        int cooldownSeconds = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.spawn-cooldown-seconds", 120);
        spawnCooldownMillis = Math.max(0L, (long) cooldownSeconds * 1000L);

        // auto-clean config
        autoCleanEnabled = plugin.getConfig().getBoolean("settings.extreme-plus.performance.spawn.auto-clean.enabled", autoCleanEnabled);
        totalMobCap = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.auto-clean.total-mob-cap", totalMobCap);
        perMobTypeCap = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.auto-clean.per-mob-type-cap", perMobTypeCap);
        cleanupIntervalTicks = plugin.getConfig().getInt("settings.extreme-plus.performance.spawn.auto-clean.cleanup-interval-ticks", cleanupIntervalTicks);
        logRemovals = plugin.getConfig().getBoolean("settings.extreme-plus.performance.spawn.auto-clean.log-removals", logRemovals);
        useVanillaRules = plugin.getConfig().getBoolean("settings.extreme-plus.use-vanilla-rules", true);
        ignoredWorldNames.clear();
        ignoredWorldNames.addAll(plugin.getConfig().getStringList("settings.extreme-plus.ignored-worlds"));
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;

        // If a living entity (mob) damaged the player, increase damage
        if (event.getDamager() instanceof LivingEntity) {
            double newDamage = event.getDamage() * mobDamageMultiplier;
            event.setDamage(newDamage);
        }
    }

    private void performNightSpawns() {
        int extraSpawnBudget = maxExtraSpawnsPerTick;

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (extraSpawnBudget <= 0) break;

            World world = player.getWorld();
            long now = System.currentTimeMillis();
            Long last = lastSpawnMillis.get(world);
            if (last != null && (now - last) < spawnCooldownMillis) {
                // cooldown not yet elapsed for this world, skip spawning for this player/world
                continue;
            }
            long time = world.getTime();

            // Night in vanilla is roughly 13000 - 23000
            if (isNightTime(time)) {
                int bonus = plugin.getConfig().getInt("settings.extreme-plus.night-spawn-bonus-per-player", 4);
                int attempts = (int) Math.min(bonus * spawnMultiplier, extraSpawnBudget);

                for (int i = 0; i < attempts && extraSpawnBudget > 0; i++) {
                    // Spawn near the edge of the player's view distance (not right next to them).
                    int viewChunks = plugin.getServer().getViewDistance();
                    int viewBlocks = Math.max(16, viewChunks * 16); // at least one chunk

                    // Choose a distance between ~70% and ~95% of view distance so mobs appear near the edge
                    double minDist = viewBlocks * 0.7;
                    double maxDist = Math.max(32, viewBlocks * 0.95);

                    double dist = minDist + random.nextDouble() * (maxDist - minDist);
                    double angle = random.nextDouble() * Math.PI * 2.0;

                    int px = player.getLocation().getBlockX();
                    int pz = player.getLocation().getBlockZ();

                    int x = px + (int) Math.round(Math.cos(angle) * dist);
                    int z = pz + (int) Math.round(Math.sin(angle) * dist);

                    // Find a safe Y to spawn (topmost non-air)
                    int y = world.getHighestBlockYAt(x, z) + 1;

                    Chunk chunk = world.getChunkAt(x >> 4, z >> 4);
                    if (!chunk.isLoaded()) continue;

                    // Skip spawn in ignored worlds
                    if (ignoredWorldNames.contains(world.getName())) continue;

                    // Pick a random hostile mob
                    EntityType toSpawn = hostileMobs.get(random.nextInt(hostileMobs.size()));

                    // If using vanilla-like rules, validate spawn location
                    if (useVanillaRules && !canSpawnAt(world, x, y, z, toSpawn)) continue;

                    try {
                        world.spawnEntity(new Location(world, x + 0.5, y, z + 0.5), toSpawn);
                        extraSpawnBudget--;
                        // record that we performed a spawn for this world (enforce cooldown)
                        lastSpawnMillis.put(world, System.currentTimeMillis());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }

        }
    }

    private boolean isNightTime(long time) {
        // Basic check for night, ignoring night-length-multiplier for now.
        return time >= 13000L && time <= 23000L;
    }

    private boolean canSpawnAt(World world, int x, int y, int z, EntityType type) {
        // Basic vanilla-like checks:
        // - block below must be solid (not air, not water) for most mob types
        // - spawn block must be air
        // - light level must be low enough for hostile mobs
        // - handle water mobs (DROWNED) specifically

        if (y <= 1 || y > world.getMaxHeight() - 2) return false;

        Material below = world.getBlockAt(x, y - 1, z).getType();
        Material at = world.getBlockAt(x, y, z).getType();

        // Drowned prefer water
        if (type == EntityType.DROWNED) {
            // require water at spawn position
            String atName = at.name();
            return atName.contains("WATER") || at == Material.BUBBLE_COLUMN;
        }

        // Do not spawn inside blocks
        if (!at.isAir()) return false;

        // Requires solid block below (not leaves or air or liquids)
        if (!below.isSolid()) return false;

        // Light level check (hostile mobs need low light)
        int light = world.getBlockAt(x, y, z).getLightLevel();
        if (light > 7) return false;

        return true;
    }

    /**
     * Remove excess hostile mobs when counts exceed caps. This removes only
     * hostile types defined in `hostileMobs` and will skip players and named
     * entities. Removal favors any order; we remove until counts meet caps.
     */
    private void performCleanup() {
        if (!autoCleanEnabled) return;

        for (World world : plugin.getServer().getWorlds()) {
            // Count hostile mobs per type and total
            Map<EntityType, Integer> counts = new HashMap<>();
            int totalHostiles = 0;

            for (org.bukkit.entity.Entity ent : world.getEntities()) {
                if (!(ent instanceof LivingEntity)) continue;
                if (ent instanceof Player) continue;

                EntityType type = ent.getType();
                if (!hostileMobs.contains(type)) continue;

                counts.put(type, counts.getOrDefault(type, 0) + 1);
                totalHostiles++;
            }

            // If total exceeds cap, remove excess
            if (totalHostiles > totalMobCap) {
                int toRemove = totalHostiles - totalMobCap;
                // Iterate and remove hostile entities until we've removed enough
                Collection<org.bukkit.entity.Entity> entities = new ArrayList<>(world.getEntities());
                for (org.bukkit.entity.Entity ent : entities) {
                    if (toRemove <= 0) break;
                    if (!(ent instanceof LivingEntity)) continue;
                    if (ent instanceof Player) continue;
                    EntityType type = ent.getType();
                    if (!hostileMobs.contains(type)) continue;
                    if (ent.getCustomName() != null) continue; // skip named

                    ent.remove();
                    toRemove--;
                    if (logRemovals) plugin.getLogger().info("ExtremePlus removed entity " + type + " in world " + world.getName());
                }
            }

            // Per-type caps
            for (Map.Entry<EntityType, Integer> e : counts.entrySet()) {
                EntityType type = e.getKey();
                int count = e.getValue();
                if (count > perMobTypeCap) {
                    int toRemove = count - perMobTypeCap;
                    Collection<org.bukkit.entity.Entity> entities = world.getEntities().stream()
                            .filter(ent -> !(ent instanceof Player))
                            .filter(ent -> ent instanceof LivingEntity)
                            .filter(ent -> ent.getType() == type)
                            .filter(ent -> ent.getCustomName() == null)
                            .collect(Collectors.toList());

                    for (org.bukkit.entity.Entity ent : entities) {
                        if (toRemove <= 0) break;
                        ent.remove();
                        toRemove--;
                        if (logRemovals) plugin.getLogger().info("ExtremePlus removed entity " + type + " in world " + world.getName());
                    }
                }
            }
        }
    }
}
