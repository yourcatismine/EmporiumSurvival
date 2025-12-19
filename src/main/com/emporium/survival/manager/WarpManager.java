package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class WarpManager {
    private final EmporiumSurvival plugin;
    private final File warpsDir;

    public WarpManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        File data = plugin.getDataFolder();
        if (!data.exists()) data.mkdirs();
        this.warpsDir = new File(data, "warps");
        if (!this.warpsDir.exists()) this.warpsDir.mkdirs();
    }

    public boolean saveWarp(String name, Location loc) {
        if (name == null || name.trim().isEmpty() || loc == null) return false;
        try {
            String key = name.toLowerCase();
            File f = new File(warpsDir, key + ".yml");
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("name", name);
            cfg.set("world", loc.getWorld().getName());
            cfg.set("x", loc.getX());
            cfg.set("y", loc.getY());
            cfg.set("z", loc.getZ());
            cfg.set("yaw", loc.getYaw());
            cfg.set("pitch", loc.getPitch());
            cfg.save(f);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to save warp " + name + ": " + t.getMessage());
            return false;
        }
    }

    public boolean warpExists(String name) {
        if (name == null) return false;
        File f = new File(warpsDir, name.toLowerCase() + ".yml");
        return f.exists();
    }

    public Location getWarp(String name) {
        if (name == null) return null;
        File f = new File(warpsDir, name.toLowerCase() + ".yml");
        if (!f.exists()) return null;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            String world = cfg.getString("world", null);
            if (world == null) return null;
            World w = Bukkit.getWorld(world);
            if (w == null) return null;
            double x = cfg.getDouble("x", 0.0);
            double y = cfg.getDouble("y", 0.0);
            double z = cfg.getDouble("z", 0.0);
            float yaw = (float) cfg.getDouble("yaw", 0.0);
            float pitch = (float) cfg.getDouble("pitch", 0.0);
            return new Location(w, x, y, z, yaw, pitch);
        } catch (Throwable t) {
            return null;
        }
    }

    public List<String> listWarps() {
        List<String> out = new ArrayList<>();
        try {
            File[] files = warpsDir.listFiles((d, name) -> name.toLowerCase().endsWith(".yml"));
            if (files != null) {
                for (File f : files) {
                    String n = f.getName();
                    if (n.endsWith(".yml")) n = n.substring(0, n.length() - 4);
                    out.add(n);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }
}
