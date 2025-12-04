package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.KitManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitRunnable;

public class ReturnOnDeathListener implements Listener {
    private final EmporiumSurvival plugin;
    private final KitManager kitManager;

    public ReturnOnDeathListener(EmporiumSurvival plugin, KitManager kitManager) {
        this.plugin = plugin;
        this.kitManager = kitManager;
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();

        // If player has a bed spawn and it's not the world's spawn, let
        // normal respawn handling occur (respect bed spawn). We explicitly
        // do NOT treat the world's spawn location as a valid bed spawn.
        Location bedSpawn = player.getBedSpawnLocation();
        if (bedSpawn != null) {
            try {
                Location worldSpawn = player.getWorld().getSpawnLocation();
                // If bed spawn is not equal to the world's spawn, allow bed respawn
                if (!bedSpawn.getWorld().equals(worldSpawn.getWorld()) || bedSpawn.distanceSquared(worldSpawn) > 0.001) {
                    return;
                }
                // otherwise fall through and treat as "no bed"
            } catch (Exception e) {
                // fallback: if any error occurs, but bedSpawn exists, respect it
                return;
            }
        }

        // Config toggle
        if (!plugin.getConfig().getBoolean("settings.return-on-death.enabled", true)) return;

        String worldName = plugin.getConfig().getString("settings.return-on-death.world", null);
        World targetWorld = null;
        if (worldName != null && !worldName.isEmpty()) {
            targetWorld = Bukkit.getWorld(worldName);
        }

        if (targetWorld == null) {
            // fallback to server default world
            if (!Bukkit.getWorlds().isEmpty()) targetWorld = Bukkit.getWorlds().get(0);
        }

        if (targetWorld == null) return; // no world available

        // Use configured custom location if present, otherwise use world's spawn
        Location respawnLoc = targetWorld.getSpawnLocation();
        if (plugin.getConfig().isSet("settings.return-on-death.location")) {
            try {
                double x = plugin.getConfig().getDouble("settings.return-on-death.location.x");
                double y = plugin.getConfig().getDouble("settings.return-on-death.location.y");
                double z = plugin.getConfig().getDouble("settings.return-on-death.location.z");
                float yaw = (float) plugin.getConfig().getDouble("settings.return-on-death.location.yaw", 0.0);
                float pitch = (float) plugin.getConfig().getDouble("settings.return-on-death.location.pitch", 0.0);
                respawnLoc = new Location(targetWorld, x, y, z, yaw, pitch);
            } catch (Exception ignored) {
            }
        }

        event.setRespawnLocation(respawnLoc);

        // Give kit after respawn; schedule one tick later to ensure inventory is available
        new BukkitRunnable() {
            @Override
            public void run() {
                if (player.isOnline()) {
                    kitManager.giveReturnKit(player);
                }
            }
        }.runTaskLater(plugin, 1L);
    }
}
