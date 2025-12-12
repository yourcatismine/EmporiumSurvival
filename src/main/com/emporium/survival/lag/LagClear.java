package com.emporium.survival.lag;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class LagClear extends BukkitRunnable {

    private final JavaPlugin plugin;
    private int timeLeftSeconds;
    private final int intervalSeconds;

    public LagClear(JavaPlugin plugin) {
        this.plugin = plugin;
        this.intervalSeconds = plugin.getConfig().getInt("global-clear.interval-minutes", 15) * 60;
        this.timeLeftSeconds = intervalSeconds;
    }

    @Override
    public void run() {
        if (!plugin.getConfig().getBoolean("global-clear.enabled")) {
            return;
        }

        if (timeLeftSeconds > 60 && timeLeftSeconds % 60 == 0) {
            int minutesLeft = timeLeftSeconds / 60;
            String msg = plugin.getConfig().getString("global-clear.messages.minutes");
            if (msg != null && !msg.isEmpty()) {
                msg = msg.replace("{minute}", String.valueOf(minutesLeft));
                broadcast(msg);
                if (plugin.getConfig().getBoolean("global-clear.play-sound")) {
                    Sound sound = Sound.BLOCK_NOTE_BLOCK_BIT;
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.playSound(p.getLocation(), sound, 1f, 1f);
                    }
                }
            }
        }

        if (timeLeftSeconds == 5) {
            String msg = plugin.getConfig().getString("global-clear.messages.five-seconds");
            if (msg != null && !msg.isEmpty()) {
                broadcast(msg);
            }
        }

        if (timeLeftSeconds <= 3 && timeLeftSeconds > 0) {
            String msg = plugin.getConfig().getString("global-clear.messages.countdown");
            if (msg != null && !msg.isEmpty()) {
                msg = msg.replace("{seconds}", String.valueOf(timeLeftSeconds));
                broadcast(msg);
            }
        }

        if (timeLeftSeconds <= 0) {
            performClear();
            timeLeftSeconds = intervalSeconds;
        } else {
            timeLeftSeconds--;
        }
    }

    private void performClear() {
        int count = 0;

        List<String> ignoreList = plugin.getConfig().getStringList("global-clear.ignore-materials");
        Set<String> ignoreSet = ignoreList.stream().map(String::toUpperCase).collect(Collectors.toSet());

        for (World world : Bukkit.getWorlds()) {
            for (Item item : world.getEntitiesByClass(Item.class)) {
                Material mat = item.getItemStack().getType();
                if (ignoreSet.contains(mat.name())) {
                    continue;
                }
                item.remove();
                count++;
            }
        }

        String msg = plugin.getConfig().getString("global-clear.messages.cleared");
        if (msg != null && !msg.isEmpty()) {
            msg = msg.replace("{count}", String.valueOf(count));
            broadcast(msg);
        }

        // Play Sound (use 'bit' note sound for cleared)
        if (plugin.getConfig().getBoolean("global-clear.play-sound")) {
            Sound sound = Sound.BLOCK_NOTE_BLOCK_BIT;
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), sound, 1f, 1f);
            }
        }
    }

    private void broadcast(String message) {
        String prefix = plugin.getConfig().getString("global-clear.message-prefix", "");
        if (prefix != null && !prefix.isEmpty()) {
            message = prefix + " " + message;
        }
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', message));
    }
}