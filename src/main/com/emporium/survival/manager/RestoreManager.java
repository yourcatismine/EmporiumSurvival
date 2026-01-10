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
    private File saveFile;
    private List<Map<String, Object>> savedBlocks = null;
    private String currentRegionName = null;
    private final File saveDir;
    private final Map<UUID, Location> pos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2 = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> awaitingPos1 = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> awaitingPos2 = ConcurrentHashMap.newKeySet();

    public RestoreManager(Plugin plugin) {
        this.plugin = plugin;
        File data = plugin.getDataFolder();
        if (!data.exists())
            data.mkdirs();
        this.saveDir = new File(data, "restore/regions");
        if (!saveDir.exists())
            saveDir.mkdirs();
        this.saveFile = new File(saveDir, "region.yml");
    }

    public boolean saveRegionFromWorldEdit(Player p) {
        return saveRegionFromWorldEdit(p, "region");
    }

    public boolean saveRegionFromWorldEdit(Player p, String regionName) {
        try {
            // Attempt to obtain FastAsyncWorldEdit (FAWE) first, then WorldEdit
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
            Object minO = minM.invoke(sel);
            Object maxO = maxM.invoke(sel);
            if (!(minO instanceof Location) || !(maxO instanceof Location)) {
                p.sendMessage("Unsupported selection type.");
                return false;
            }
            Location min = (Location) minO;
            Location max = (Location) maxO;

            List<Map<String, Object>> list = new ArrayList<>();
            for (int x = Math.min(min.getBlockX(), max.getBlockX()); x <= Math.max(min.getBlockX(),
                    max.getBlockX()); x++) {
                for (int y = Math.min(min.getBlockY(), max.getBlockY()); y <= Math.max(min.getBlockY(),
                        max.getBlockY()); y++) {
                    for (int z = Math.min(min.getBlockZ(), max.getBlockZ()); z <= Math.max(min.getBlockZ(),
                            max.getBlockZ()); z++) {
                        Location loc = new Location(min.getWorld(), x, y, z);
                        Block b = loc.getBlock();
                        Map<String, Object> mblock = new HashMap<>();
                        mblock.put("world", loc.getWorld().getName());
                        mblock.put("x", x);
                        mblock.put("y", y);
                        mblock.put("z", z);
                        mblock.put("material", b.getType().name());
                        try {
                            BlockData bd = b.getBlockData();
                            mblock.put("data", bd.getAsString());
                        } catch (Throwable ignored) {
                            mblock.put("data", "");
                        }
                        list.add(mblock);
                    }
                }
            }

            if (regionName == null || regionName.trim().isEmpty())
                regionName = "region";
            File out = new File(saveDir, regionName + ".yml");
            if (!out.getParentFile().exists())
                out.getParentFile().mkdirs();
            YamlConfiguration yc = new YamlConfiguration();
            yc.set("savedBy", p.getName());
            yc.set("savedAt", System.currentTimeMillis());
            yc.set("blocks", list);
            yc.save(out);
            this.savedBlocks = list;
            this.currentRegionName = regionName;
            p.sendMessage("Region saved to " + out.getPath());
            return true;
        } catch (NoSuchMethodException nsme) {
            p.sendMessage(
                    "WorldEdit method not found (incompatible WorldEdit version). You can use /regrestore pos1 and /regrestore pos2 to mark corners, then /regrestore save <name>.");
            return false;
        } catch (Throwable t) {
            p.sendMessage("Failed to save region: " + t.getMessage());
            return false;
        }
    }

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

    /**
     * Called by a click listener when a player clicks a block. Returns which pos
     * was set: "pos1", "pos2", or null.
     */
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

    public boolean saveRegionFromPositions(Player p, String regionName) {
        Location a = pos1.get(p.getUniqueId());
        Location b = pos2.get(p.getUniqueId());
        if (a == null || b == null) {
            p.sendMessage("Both positions must be set (use /regrestore pos1 and /regrestore pos2).");
            return false;
        }
        try {
            Location min = new Location(a.getWorld(), Math.min(a.getBlockX(), b.getBlockX()),
                    Math.min(a.getBlockY(), b.getBlockY()), Math.min(a.getBlockZ(), b.getBlockZ()));
            Location max = new Location(a.getWorld(), Math.max(a.getBlockX(), b.getBlockX()),
                    Math.max(a.getBlockY(), b.getBlockY()), Math.max(a.getBlockZ(), b.getBlockZ()));
            List<Map<String, Object>> list = new ArrayList<>();
            for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
                for (int y = min.getBlockY(); y <= max.getBlockY(); y++) {
                    for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                        Location loc = new Location(min.getWorld(), x, y, z);
                        Block bck = loc.getBlock();
                        Map<String, Object> mblock = new HashMap<>();
                        mblock.put("world", loc.getWorld().getName());
                        mblock.put("x", x);
                        mblock.put("y", y);
                        mblock.put("z", z);
                        mblock.put("material", bck.getType().name());
                        try {
                            mblock.put("data", bck.getBlockData().getAsString());
                        } catch (Throwable ignored) {
                            mblock.put("data", "");
                        }
                        list.add(mblock);
                    }
                }
            }
            if (regionName == null || regionName.trim().isEmpty())
                regionName = "region";
            File out = new File(saveDir, regionName + ".yml");
            if (!out.getParentFile().exists())
                out.getParentFile().mkdirs();
            YamlConfiguration yc = new YamlConfiguration();
            yc.set("savedBy", p.getName());
            yc.set("savedAt", System.currentTimeMillis());
            yc.set("blocks", list);
            yc.save(out);
            this.savedBlocks = list;
            this.currentRegionName = regionName;
            p.sendMessage("Region saved to " + out.getPath());
            return true;
        } catch (Throwable t) {
            p.sendMessage("Failed to save region from positions: " + t.getMessage());
            return false;
        }
    }

    public boolean saveRegionFromTwoLocations(Location a, Location b, String regionName, String savedBy) {
        if (a == null || b == null)
            return false;
        try {
            Location min = new Location(a.getWorld(), Math.min(a.getBlockX(), b.getBlockX()),
                    Math.min(a.getBlockY(), b.getBlockY()), Math.min(a.getBlockZ(), b.getBlockZ()));
            Location max = new Location(a.getWorld(), Math.max(a.getBlockX(), b.getBlockX()),
                    Math.max(a.getBlockY(), b.getBlockY()), Math.max(a.getBlockZ(), b.getBlockZ()));
            List<Map<String, Object>> list = new ArrayList<>();
            for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
                for (int y = min.getBlockY(); y <= max.getBlockY(); y++) {
                    for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                        Location loc = new Location(min.getWorld(), x, y, z);
                        Block bck = loc.getBlock();
                        Map<String, Object> mblock = new HashMap<>();
                        mblock.put("world", loc.getWorld().getName());
                        mblock.put("x", x);
                        mblock.put("y", y);
                        mblock.put("z", z);
                        mblock.put("material", bck.getType().name());
                        try {
                            mblock.put("data", bck.getBlockData().getAsString());
                        } catch (Throwable ignored) {
                            mblock.put("data", "");
                        }
                        list.add(mblock);
                    }
                }
            }
            if (regionName == null || regionName.trim().isEmpty())
                regionName = "region";
            File out = new File(saveDir, regionName + ".yml");
            if (!out.getParentFile().exists())
                out.getParentFile().mkdirs();
            YamlConfiguration yc = new YamlConfiguration();
            yc.set("savedBy", savedBy == null ? "system" : savedBy);
            yc.set("savedAt", System.currentTimeMillis());
            yc.set("blocks", list);
            yc.save(out);
            this.savedBlocks = list;
            this.currentRegionName = regionName;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private boolean loadSavedBlocks() {
        if (currentRegionName == null)
            return false;
        File f = new File(saveDir, currentRegionName + ".yml");
        try {
            if (!f.exists())
                return false;
            YamlConfiguration yc = YamlConfiguration.loadConfiguration(f);
            Object o = yc.get("blocks");
            if (o instanceof List) {
                this.savedBlocks = (List<Map<String, Object>>) o;
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public boolean loadRegion(String regionName) {
        if (regionName == null || regionName.trim().isEmpty())
            return false;
        File f = new File(saveDir, regionName + ".yml");
        if (!f.exists())
            return false;
        this.currentRegionName = regionName;
        return loadSavedBlocks();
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

    public synchronized boolean startAutoRestore(long minutes) {
        if (task != null)
            return false;
        if (!loadSavedBlocks())
            return false;
        long ticks = Math.max(1L, minutes * 60L * 20L);
        task = new BukkitRunnable() {
            @Override
            public void run() {
                restoreOnce();
            }
        };
        task.runTaskTimer(plugin, ticks, ticks);
        return true;
    }

    public synchronized boolean stopAutoRestore() {
        if (task == null)
            return false;
        task.cancel();
        task = null;
        return true;
    }

    public synchronized void restoreOnce() {
        if (savedBlocks == null)
            loadSavedBlocks();
        if (savedBlocks == null)
            return;
        int applied = 0;
        for (Map<String, Object> m : savedBlocks) {
            try {
                String world = (String) m.get("world");
                int x = (int) m.get("x");
                int y = (int) m.get("y");
                int z = (int) m.get("z");
                String mat = (String) m.get("material");
                String data = m.get("data") == null ? "" : m.get("data").toString();
                org.bukkit.World w = Bukkit.getWorld(world);
                if (w == null)
                    continue;
                Block b = w.getBlockAt(x, y, z);
                try {
                    Material material = Material.valueOf(mat);
                    b.setType(material, false);
                    if (data != null && !data.isEmpty()) {
                        try {
                            BlockData bd = Bukkit.createBlockData(data);
                            b.setBlockData(bd, false);
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
                applied++;
            } catch (Throwable ignored) {
            }
        }
        plugin.getLogger().info("Restore applied: " + applied + " blocks.");
    }

    public boolean hasSavedRegion() {
        if (currentRegionName == null)
            return false;
        File f = new File(saveDir, currentRegionName + ".yml");
        return f.exists();
    }
}
