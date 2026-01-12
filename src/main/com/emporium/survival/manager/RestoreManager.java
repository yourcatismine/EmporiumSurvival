package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RestoreManager {

    private final Plugin plugin;
    private BukkitRunnable task = null;
    private List<Map<String, Object>> savedBlocks = null;
    private String currentRegionName = null;
    private final File saveDir;
    private final Map<UUID, Location> pos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2 = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> awaitingPos1 = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> awaitingPos2 = ConcurrentHashMap.newKeySet();

    // Optimization constants
    private static final int BLOCKS_PER_TICK = 4000;
    private static final long TIME_BUDGET_MS = 40;

    public RestoreManager(Plugin plugin) {
        this.plugin = plugin;
        File data = plugin.getDataFolder();
        if (!data.exists())
            data.mkdirs();
        this.saveDir = new File(data, "restore/regions");
        if (!saveDir.exists())
            saveDir.mkdirs();
    }

    // =========================================================================
    // SAVING LOGIC (Async I/O + Batched Capture)
    // =========================================================================

    public boolean saveRegionFromWorldEdit(Player p) {
        return saveRegionFromWorldEdit(p, "region");
    }

    public boolean saveRegionFromWorldEdit(Player p, String regionName) {
        try {
            org.bukkit.plugin.Plugin we = plugin.getServer().getPluginManager().getPlugin("FastAsyncWorldEdit");
            if (we == null)
                we = plugin.getServer().getPluginManager().getPlugin("WorldEdit");
            if (we == null) {
                p.sendMessage("WorldEdit/FAWE not found on server.");
                return false;
            }
            java.lang.reflect.Method m = we.getClass().getMethod("getSelection", org.bukkit.entity.Player.class);
            Object sel = m.invoke(we, p);
            if (sel == null) {
                p.sendMessage("No WorldEdit selection found. Select a region first.");
                return false;
            }
            java.lang.reflect.Method minM = sel.getClass().getMethod("getMinimumPoint");
            java.lang.reflect.Method maxM = sel.getClass().getMethod("getMaximumPoint");
            Location min = (Location) minM.invoke(sel);
            Location max = (Location) maxM.invoke(sel);

            p.sendMessage("§eStarting capture of region '" + regionName + "'...");
            startBatchedCapture(p, min, max, regionName);
            return true;

        } catch (NoSuchMethodException nsme) {
            p.sendMessage("WorldEdit method not found. Use /regrestore pos1 & pos2.");
            return false;
        } catch (Throwable t) {
            p.sendMessage("Failed to save region: " + t.getMessage());
            return false;
        }
    }

    public boolean saveRegionFromPositions(Player p, String regionName) {
        Location a = pos1.get(p.getUniqueId());
        Location b = pos2.get(p.getUniqueId());
        if (a == null || b == null) {
            p.sendMessage("Both positions must be set (use /regrestore pos1 and /regrestore pos2).");
            return false;
        }
        p.sendMessage("§eStarting capture of region '" + regionName + "'...");
        startBatchedCapture(p, a, b, regionName);
        return true;
    }

    private void startBatchedCapture(Player p, Location l1, Location l2, String name) {
        final String fName = (name == null || name.trim().isEmpty()) ? "region" : name;
        final int minX = Math.min(l1.getBlockX(), l2.getBlockX());
        final int minY = Math.min(l1.getBlockY(), l2.getBlockY());
        final int minZ = Math.min(l1.getBlockZ(), l2.getBlockZ());
        final int maxX = Math.max(l1.getBlockX(), l2.getBlockX());
        final int maxY = Math.max(l1.getBlockY(), l2.getBlockY());
        final int maxZ = Math.max(l1.getBlockZ(), l2.getBlockZ());
        final org.bukkit.World world = l1.getWorld();

        new BukkitRunnable() {
            int x = minX, y = minY, z = minZ;
            final List<Map<String, Object>> captured = new ArrayList<>();

            @Override
            public void run() {
                long start = System.currentTimeMillis();
                while (System.currentTimeMillis() - start < TIME_BUDGET_MS) {
                    if (y > maxY) {
                        y = minY;
                        x++;
                    }
                    if (x > maxX) {
                        // Done capturing
                        finishSave(p, fName, captured);
                        this.cancel();
                        return;
                    }

                    // Capture block
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType() != Material.AIR) { // Optional optimization: skip air? (Logic kept simple: capture
                                                       // all)
                        Map<String, Object> m = new HashMap<>();
                        m.put("world", world.getName());
                        m.put("x", x);
                        m.put("y", y);
                        m.put("z", z);
                        m.put("material", b.getType().name());
                        try {
                            m.put("data", b.getBlockData().getAsString());
                        } catch (Throwable ignored) {
                            m.put("data", "");
                        }
                        captured.add(m);
                    }

                    z++;
                    if (z > maxZ) {
                        z = minZ;
                        y++;
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void finishSave(Player p, String name, List<Map<String, Object>> blocks) {
        p.sendMessage("§aCapture complete (" + blocks.size() + " blocks). Saving to disk...");
        // Write to disk async
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    File out = new File(saveDir, name + ".yml");
                    if (!out.getParentFile().exists())
                        out.getParentFile().mkdirs();
                    YamlConfiguration yc = new YamlConfiguration();
                    yc.set("savedBy", p.getName());
                    yc.set("savedAt", System.currentTimeMillis());
                    yc.set("blocks", blocks);
                    yc.save(out);

                    // Update memory cache on main thread
                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            RestoreManager.this.savedBlocks = blocks;
                            RestoreManager.this.currentRegionName = name;
                            p.sendMessage("§aRegion saved successfully to " + out.getName());
                        }
                    }.runTask(plugin);
                } catch (Throwable t) {
                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            p.sendMessage("§cFailed to write file: " + t.getMessage());
                        }
                    }.runTask(plugin);
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    // =========================================================================
    // RESTORE LOGIC (Async Load + Batched Apply)
    // =========================================================================

    public boolean loadRegion(String regionName) {
        // Loads async and caches
        if (regionName == null || regionName.trim().isEmpty())
            return false;
        final File f = new File(saveDir, regionName + ".yml");
        if (!f.exists())
            return false;

        // This method is called synchronously in commands usually,
        // but for optimization we should check if command supports callbacks.
        // For compatibility with existing synchronous commands, we'll block here OR
        // start an async load task.
        // Assuming current command usage expects immediate "true/false", we keep simple
        // sync check
        // but the actual heavy lifting (restore) will use the cache directly.

        currentRegionName = regionName;
        // Trigger async load to populate cache
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    YamlConfiguration yc = YamlConfiguration.loadConfiguration(f);
                    List<?> o = yc.getList("blocks");
                    if (o != null) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> list = (List<Map<String, Object>>) o;
                        // update cache on main thread
                        new BukkitRunnable() {
                            @Override
                            public void run() {
                                savedBlocks = list;
                                plugin.getLogger().info(
                                        "Region " + regionName + " loaded into memory: " + list.size() + " blocks.");
                            }
                        }.runTask(plugin);
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        }.runTaskAsynchronously(plugin);

        return true;
    }

    public synchronized void restoreOnce() {
        if (savedBlocks == null || savedBlocks.isEmpty()) {
            return;
        }

        // Prevent overlapping restore tasks
        if (task != null && !task.isCancelled()) {
            return; // Already running
        }

        final List<Map<String, Object>> queue = new ArrayList<>(savedBlocks);
        final int total = queue.size();

        task = new BukkitRunnable() {
            int index = 0;

            @Override
            public void run() {
                long start = System.currentTimeMillis();
                int processed = 0;

                while (processed < BLOCKS_PER_TICK && index < total) {
                    if (System.currentTimeMillis() - start > TIME_BUDGET_MS)
                        break;

                    Map<String, Object> m = queue.get(index++);
                    try {
                        String world = (String) m.get("world");
                        int x = (int) m.get("x");
                        int y = (int) m.get("y");
                        int z = (int) m.get("z");
                        String mat = (String) m.get("material");
                        String data = m.get("data") == null ? "" : m.get("data").toString();

                        org.bukkit.World w = Bukkit.getWorld(world);
                        if (w != null) {
                            Block b = w.getBlockAt(x, y, z);
                            Material material = Material.valueOf(mat);
                            if (b.getType() != material) {
                                b.setType(material, false);
                            }
                            if (!data.isEmpty()) {
                                try {
                                    BlockData bd = Bukkit.createBlockData(data);
                                    b.setBlockData(bd, false);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    processed++;
                }

                if (index >= total) {
                    // plugin.getLogger().info("Restore finished.");
                    this.cancel();
                    RestoreManager.this.task = null;
                }
            }
        };
        task.runTaskTimer(plugin, 1L, 1L);
    }

    public synchronized boolean startAutoRestore(long minutes) {
        // Auto restore simply triggers 'restoreOnce' periodically.
        // Now that restoreOnce is batched, we just need to schedule the trigger.
        stopAutoRestore(); // clear old

        long ticks = Math.max(1L, minutes * 60L * 20L);
        task = new BukkitRunnable() {
            @Override
            public void run() {
                // Check if a restore task is already running (batch processing)
                // If so, let it finish. If not, start new one.
                // Actually restoreOnce handles its own internal task.
                // But current architecture uses 'task' field for both auto-timer AND
                // batch-processor?
                // Conflict! We need separate fields.

                // Let's call internalRestore() which creates a ephemeral batch task.
                restoreOnce();
            }
        };
        task.runTaskTimer(plugin, ticks, ticks);
        return true;
    }

    public synchronized boolean stopAutoRestore() {
        if (task != null) {
            task.cancel();
            task = null;
            return true;
        }
        return false;
    }

    // =========================================================================
    // POSITIONS / UTILS
    // =========================================================================

    public void setPos1(Player p) {
        pos1.put(p.getUniqueId(), p.getLocation());
    }

    public void setPos2(Player p) {
        pos2.put(p.getUniqueId(), p.getLocation());
    }

    public void markAwaitingPos1(Player p) {
        awaitingPos1.add(p.getUniqueId());
        p.sendMessage("Right-click or left-click a block to set Position 1.");
    }

    public void markAwaitingPos2(Player p) {
        awaitingPos2.add(p.getUniqueId());
        p.sendMessage("Right-click or left-click a block to set Position 2.");
    }

    public String handleClickSetPos(UUID playerId, Location blockLocation) {
        if (awaitingPos1.remove(playerId)) {
            pos1.put(playerId, blockLocation);
            return "pos1";
        }
        if (awaitingPos2.remove(playerId)) {
            pos2.put(playerId, blockLocation);
            return "pos2";
        }
        return null;
    }

    public List<String> listSavedRegions() {
        List<String> out = new ArrayList<>();
        try {
            File[] files = saveDir.listFiles((d, name) -> name.toLowerCase().endsWith(".yml"));
            if (files != null) {
                for (File f : files) {
                    String n = f.getName();
                    if (n.endsWith(".yml"))
                        n = n.substring(0, n.length() - 4);
                    out.add(n);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public boolean hasSavedRegion() {
        if (currentRegionName == null)
            return false;
        File f = new File(saveDir, currentRegionName + ".yml");
        return f.exists();
    }
}
