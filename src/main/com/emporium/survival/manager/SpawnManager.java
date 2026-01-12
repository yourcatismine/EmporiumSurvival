package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class SpawnManager {

    private final EmporiumSurvival plugin;
    private final File file;
    private YamlConfiguration cfg;
    private final List<String> order = new ArrayList<>();

    public SpawnManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawns/spawn.yml");
        load();
    }

    private void load() {
        try {
            if (!file.getParentFile().exists())
                file.getParentFile().mkdirs();
            if (!file.exists())
                file.createNewFile();
            cfg = YamlConfiguration.loadConfiguration(file);
            order.clear();
            List<String> o = cfg.getStringList("order");
            if (o != null)
                order.addAll(o);
            // if order empty but spawns keys exist, populate
            if (order.isEmpty() && cfg.getConfigurationSection("spawns") != null) {
                order.addAll(cfg.getConfigurationSection("spawns").getKeys(false));
            }
        } catch (Throwable t) {
            cfg = YamlConfiguration.loadConfiguration(file);
        }
    }

    public boolean saveSpawn(String name, Location loc) {
        try {
            if (cfg == null)
                cfg = YamlConfiguration.loadConfiguration(file);
            String base = "spawns." + name + ".";
            cfg.set(base + "world", loc.getWorld().getName());
            cfg.set(base + "x", loc.getX());
            cfg.set(base + "y", loc.getY());
            cfg.set(base + "z", loc.getZ());
            cfg.set(base + "yaw", loc.getYaw());
            cfg.set(base + "pitch", loc.getPitch());
            if (!order.contains(name))
                order.add(name);
            cfg.set("order", order);
            cfg.save(file);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to save spawn: " + t.getMessage());
            return false;
        }
    }

    public Location getSpawn(String name) {
        try {
            if (cfg == null)
                load();
            if (!cfg.contains("spawns." + name + ".world"))
                return null;
            String w = cfg.getString("spawns." + name + ".world");
            World world = Bukkit.getWorld(w);
            if (world == null)
                return null;
            double x = cfg.getDouble("spawns." + name + ".x");
            double y = cfg.getDouble("spawns." + name + ".y");
            double z = cfg.getDouble("spawns." + name + ".z");
            float yaw = (float) cfg.getDouble("spawns." + name + ".yaw");
            float pitch = (float) cfg.getDouble("spawns." + name + ".pitch");
            return new Location(world, x, y, z, yaw, pitch);
        } catch (Throwable t) {
            return null;
        }
    }

    public List<String> listSpawns() {
        return new ArrayList<>(order);
    }

    public String getNameByIndex(int index) {
        int i = index - 1; // 1-based from user
        if (i < 0 || i >= order.size())
            return null;
        return order.get(i);
    }

    public Location getSpawnByIndex(int index) {
        String name = getNameByIndex(index);
        if (name == null)
            return null;
        return getSpawn(name);
    }

    public boolean deleteSpawn(String name) {
        try {
            if (cfg == null)
                load();
            if (!cfg.contains("spawns." + name))
                return false;

            cfg.set("spawns." + name, null);
            order.remove(name);
            cfg.set("order", order);
            cfg.save(file);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to delete spawn: " + t.getMessage());
            return false;
        }
    }
}
