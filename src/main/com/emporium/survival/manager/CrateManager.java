package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Base64;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;

public class CrateManager {
    private final EmporiumSurvival plugin;
    private final File file;
    private YamlConfiguration cfg;

    public CrateManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        File data = plugin.getDataFolder();
        if (!data.exists()) data.mkdirs();
        this.file = new File(data, "crates.yml");
        this.cfg = YamlConfiguration.loadConfiguration(this.file);
    }

    public boolean crateExists(String name) {
        return cfg.contains("crates." + name.toLowerCase());
    }

    public boolean createCrate(String name, String containerType) {
        String key = name.toLowerCase();
        if (crateExists(key)) return false;
        cfg.set("crates." + key + ".name", name);
        cfg.set("crates." + key + ".container", containerType);
        // no required key by default
        cfg.set("crates." + key + ".key", null);
        cfg.set("crates." + key + ".holo", new ArrayList<String>());
        save();
        return true;
    }

    // Overload: create crate with a required key name (nullable)
    public boolean createCrate(String name, String containerType, String requiredKey) {
        String key = name.toLowerCase();
        if (crateExists(key)) return false;
        cfg.set("crates." + key + ".name", name);
        cfg.set("crates." + key + ".container", containerType);
        cfg.set("crates." + key + ".key", requiredKey == null ? null : requiredKey);
        cfg.set("crates." + key + ".holo", new ArrayList<String>());
        cfg.set("crates." + key + ".contents", new ArrayList<String>());
        save();
        return true;
    }

    public List<String> listCrates() {
        List<String> out = new ArrayList<>();
        if (cfg.contains("crates")) {
            for (String k : cfg.getConfigurationSection("crates").getKeys(false)) {
                String display = cfg.getString("crates." + k + ".name", k);
                out.add(display);
            }
        }
        return out;
    }

    public boolean deleteCrate(String name) {
        String key = name.toLowerCase();
        // allow passing display name as well
        if (!crateExists(key)) {
            String resolved = resolveCrateKey(name);
            if (resolved != null) key = resolved; else return false;
        }
        // Remove placed containers for this crate
        try {
            if (cfg.contains("placed")) {
                for (String locKey : new ArrayList<>(cfg.getConfigurationSection("placed").getKeys(false))) {
                    String crate = cfg.getString("placed." + locKey + ".crate", "");
                    if (crate == null) continue;
                    String crateLower = crate.toLowerCase().trim();
                    String displayName = cfg.getString("crates." + key + ".name", "");
                    String displayLower = displayName == null ? "" : displayName.toLowerCase().trim();
                    // match by stored crate key, provided name, or display name
                    boolean match = crateLower.equalsIgnoreCase(key)
                            || crateLower.equalsIgnoreCase(name.toLowerCase().trim())
                            || (!displayLower.isEmpty() && crateLower.equalsIgnoreCase(displayLower));
                    if (match) {
                        // attempt to parse locKey format world.x.y.z and remove the block if present
                        try {
                            String[] parts = locKey.split("\\.");
                            if (parts.length >= 4) {
                                String world = parts[0];
                                int x = Integer.parseInt(parts[1]);
                                int y = Integer.parseInt(parts[2]);
                                int z = Integer.parseInt(parts[3]);
                                org.bukkit.World w = org.bukkit.Bukkit.getWorld(world);
                                if (w != null) {
                                    org.bukkit.block.Block b = w.getBlockAt(x, y, z);
                                    try { b.setType(org.bukkit.Material.AIR); } catch (Throwable ignored) {}
                                }
                            }
                        } catch (Throwable ignored) {
                            // if parsing failed, still attempt a best-effort removal by clearing the placed entry
                        }
                        cfg.set("placed." + locKey, null);
                        try { plugin.getLogger().info("Removed placed crate record: " + locKey + " for crate " + crate); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
        // remove crate definition
        cfg.set("crates." + key, null);
        save();
        // reload configuration to ensure consistency
        try { this.cfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(this.file); } catch (Throwable ignored) {}
        plugin.getLogger().info("Deleted crate: " + key);
        return true;
    }

    /**
     * Resolve a crate key by exact key or by display name (case-insensitive).
     * Returns the internal key (lowercased) or null if not found.
     */
    public String resolveCrateKey(String nameOrDisplay) {
        if (nameOrDisplay == null) return null;
        String key = nameOrDisplay.toLowerCase();
        if (crateExists(key)) return key;
        if (cfg.contains("crates")) {
            for (String k : cfg.getConfigurationSection("crates").getKeys(false)) {
                String display = cfg.getString("crates." + k + ".name", "");
                if (display != null && display.equalsIgnoreCase(nameOrDisplay)) return k;
            }
        }
        return null;
    }

    public List<String> getHoloLines(String name) {
        String key = name.toLowerCase();
        List<String> lines = cfg.getStringList("crates." + key + ".holo");
        return new ArrayList<>(lines);
    }

    public boolean setHoloLine(String name, int index, String text) {
        String key = name.toLowerCase();
        List<String> lines = cfg.getStringList("crates." + key + ".holo");
        if (index < 1 || index > Math.max(1, lines.size())) return false;
        // 1-based index used in commands
        if (index <= lines.size()) {
            lines.set(index - 1, text);
        } else {
            // pad and add
            while (lines.size() < index - 1) lines.add("");
            lines.add(text);
        }
        cfg.set("crates." + key + ".holo", lines);
        save();
        return true;
    }

    public boolean addHoloLine(String name, int index, String text) {
        String key = name.toLowerCase();
        List<String> lines = cfg.getStringList("crates." + key + ".holo");
        int insertAt = Math.max(0, Math.min(lines.size(), index - 1));
        lines.add(insertAt, text);
        cfg.set("crates." + key + ".holo", lines);
        save();
        return true;
    }

    public boolean deleteHoloLine(String name, int index) {
        String key = name.toLowerCase();
        List<String> lines = cfg.getStringList("crates." + key + ".holo");
        if (index < 1 || index > lines.size()) return false;
        lines.remove(index - 1);
        cfg.set("crates." + key + ".holo", lines);
        save();
        return true;
    }

    public void setCenter(String name, Location loc) {
        String key = name.toLowerCase();
        if (loc == null) return;
        cfg.set("crates." + key + ".center.world", loc.getWorld().getName());
        cfg.set("crates." + key + ".center.x", loc.getX());
        cfg.set("crates." + key + ".center.y", loc.getY());
        cfg.set("crates." + key + ".center.z", loc.getZ());
        save();
    }

    public Location getCenter(String name) {
        String key = name.toLowerCase();
        if (!cfg.contains("crates." + key + ".center")) return null;
        String worldName = cfg.getString("crates." + key + ".center.world");
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        double x = cfg.getDouble("crates." + key + ".center.x");
        double y = cfg.getDouble("crates." + key + ".center.y");
        double z = cfg.getDouble("crates." + key + ".center.z");
        return new Location(w, x, y, z);
    }

    public String getContainer(String name) {
        String key = name.toLowerCase();
        return cfg.getString("crates." + key + ".container", "chest");
    }

    public String getRequiredKey(String name) {
        String key = name.toLowerCase();
        return cfg.getString("crates." + key + ".key", null);
    }

    // Persist a crate that was placed in the world (so we can protect it)
    public void registerPlacedCrate(Location loc, String crateName, UUID owner, String requiredKey) {
        if (loc == null) return;
        String locKey = locKey(loc);
        cfg.set("placed." + locKey + ".crate", crateName.toLowerCase());
        cfg.set("placed." + locKey + ".world", loc.getWorld().getName());
        cfg.set("placed." + locKey + ".x", loc.getBlockX());
        cfg.set("placed." + locKey + ".y", loc.getBlockY());
        cfg.set("placed." + locKey + ".z", loc.getBlockZ());
        if (owner != null) cfg.set("placed." + locKey + ".owner", owner.toString());
        if (requiredKey != null) cfg.set("placed." + locKey + ".requiredKey", requiredKey);
        save();
    }

    public boolean isPlacedCrate(Location loc) {
        if (loc == null) return false;
        String locKey = locKey(loc);
        String path = "placed." + locKey + ".crate";
        if (!cfg.contains(path)) return false;
        // If the crate referenced by the placed record no longer exists, clean it up and return false
        try {
            String crateRef = cfg.getString(path, null);
            if (crateRef == null) {
                cfg.set("placed." + locKey, null);
                save();
                return false;
            }
            String resolved = resolveCrateKey(crateRef);
            if (resolved == null || !crateExists(resolved)) {
                // no matching crate definition - remove stale placed record
                cfg.set("placed." + locKey, null);
                save();
                try { plugin.getLogger().info("Removed stale placed crate entry: " + locKey + " -> " + crateRef); } catch (Throwable ignored) {}
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        return true;
    }

    public PlacedCrate getPlacedCrate(Location loc) {
        if (loc == null) return null;
        String locKey = locKey(loc);
        if (!cfg.contains("placed." + locKey + ".crate")) return null;
        String crate = cfg.getString("placed." + locKey + ".crate");
        // If crate definition was removed, clean up the placed entry and return null
        String resolved = resolveCrateKey(crate);
        if (resolved == null || !crateExists(resolved)) {
            cfg.set("placed." + locKey, null);
            save();
            try { plugin.getLogger().info("Removed stale placed crate entry during lookup: " + locKey + " -> " + crate); } catch (Throwable ignored) {}
            return null;
        }
        String owner = cfg.getString("placed." + locKey + ".owner", null);
        String req = cfg.getString("placed." + locKey + ".requiredKey", null);
        UUID ownerUuid = null;
        try { if (owner != null) ownerUuid = UUID.fromString(owner); } catch (Throwable ignored) {}
        return new PlacedCrate(crate, ownerUuid, req);
    }

    public void removePlacedCrate(Location loc) {
        if (loc == null) return;
        String locKey = locKey(loc);
        cfg.set("placed." + locKey, null);
        save();
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "." + loc.getBlockX() + "." + loc.getBlockY() + "." + loc.getBlockZ();
    }

    public static class PlacedCrate {
        public final String crateName;
        public final UUID owner;
        public final String requiredKey;
        public PlacedCrate(String crateName, UUID owner, String requiredKey) {
            this.crateName = crateName;
            this.owner = owner;
            this.requiredKey = requiredKey;
        }
    }

    public boolean placeContainer(String name) {
        String key = name.toLowerCase();
        if (!cfg.contains("crates." + key + ".center")) return false;
        Location loc = getCenter(name);
        if (loc == null) return false;
        String container = cfg.getString("crates." + key + ".container", "chest");
        Material mat = Material.CHEST;
        String lc = container.toLowerCase();
        if (lc.contains("ender")) mat = Material.ENDER_CHEST;
        else if (lc.contains("shulker")) mat = Material.SHULKER_BOX;
        else if (lc.contains("barrel")) mat = Material.BARREL;
        else mat = Material.CHEST;
        try {
            Block b = loc.getBlock();
            b.setType(mat);
            // If we have saved contents for this crate, populate the placed container
            try {
                if (b.getState() instanceof org.bukkit.block.BlockState) {
                    BlockState bs = b.getState();
                    if (bs instanceof Container) {
                        Inventory inv = ((Container) bs).getInventory();
                        // load contents from cfg
                        List<String> sl = cfg.getStringList("crates." + key + ".contents");
                        if (sl != null && !sl.isEmpty()) {
                            inv.clear();
                            for (int i = 0; i < Math.min(sl.size(), inv.getSize()); i++) {
                                String s = sl.get(i);
                                if (s == null || s.isEmpty()) continue;
                                ItemStack is = decodeItemStack(s);
                                inv.setItem(i, is);
                            }
                            bs.update(true);
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to place container for crate " + name + ": " + t.getMessage());
            return false;
        }
    }

    public void saveCrateContents(String name, Inventory inv) {
        String key = name.toLowerCase();
        if (inv == null) return;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack is = inv.getItem(i);
            if (is == null) out.add(""); else out.add(encodeItemStack(is));
        }
        cfg.set("crates." + key + ".contents", out);
        save();
    }

    private String encodeItemStack(ItemStack is) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ObjectOutputStream oos = new ObjectOutputStream(baos);
            oos.writeObject(is);
            oos.close();
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Throwable t) {
            return "";
        }
    }

    private ItemStack decodeItemStack(String s) {
        try {
            byte[] data = Base64.getDecoder().decode(s);
            ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(data));
            Object o = ois.readObject();
            ois.close();
            if (o instanceof ItemStack) return (ItemStack) o;
        } catch (Throwable t) {}
        return null;
    }

    public void save() {
        try {
            cfg.save(this.file);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save crates.yml: " + e.getMessage());
        }
    }
}
