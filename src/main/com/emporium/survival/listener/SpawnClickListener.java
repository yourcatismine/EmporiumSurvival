package com.emporium.survival.listener;

import com.emporium.survival.commands.survival.SpawnCommand;
import com.emporium.survival.EmporiumSurvival;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.entity.Player;
// BukkitRunnable import removed
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;

import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public class SpawnClickListener implements Listener {

    private final EmporiumSurvival plugin;

    private static class TeleportContext {
        public org.bukkit.scheduler.BukkitTask task;
        public int remaining;
        public org.bukkit.Location startLoc;
        public org.bukkit.Location target;
    }

    private final Map<UUID, TeleportContext> pending = new HashMap<>();

    public SpawnClickListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null)
            return;
        if (!e.getView().getTitle().equals(SpawnCommand.GUI_TITLE))
            return;

        // prevent moving items out of GUI
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) e.getWhoClicked();

        // determine configured spawns
        java.util.List<String> names = new java.util.ArrayList<>();
        if (plugin != null && plugin.getSpawnManager() != null) {
            try {
                names.addAll(plugin.getSpawnManager().listSpawns());
            } catch (Throwable ignored) {
            }
        }

        int idx = e.getRawSlot();

        // Handle Random Spawn Click (Slot 49)
        if (idx == 49) {
            if (plugin.getTeleportManager() != null && !names.isEmpty()) {
                try {
                    p.closeInventory();
                } catch (Throwable ignored) {
                }
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }

                // Pick random spawn
                String randomName = names.get(new java.util.Random().nextInt(names.size()));
                org.bukkit.Location tgt = null;
                try {
                    tgt = plugin.getSpawnManager().getSpawn(randomName);
                } catch (Throwable ignored) {
                }
                if (tgt == null)
                    tgt = p.getWorld().getSpawnLocation();

                plugin.getTeleportManager().startCountdown(p, tgt, 5, "Random Spawn");
            }
            return;
        }

        if (idx >= 0 && idx < names.size()) {
            // start centralized countdown via TeleportManager
            if (plugin.getTeleportManager() != null) {
                // close GUI immediately
                try {
                    p.closeInventory();
                } catch (Throwable ignored) {
                }
                // play tripwire click
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
                String spawnName = names.get(idx);
                org.bukkit.Location tgt = null;
                try {
                    tgt = plugin.getSpawnManager().getSpawn(spawnName);
                } catch (Throwable ignored) {
                }
                if (tgt == null)
                    tgt = p.getWorld().getSpawnLocation();
                // display spawn numbers as 1-based (users see 1..N), avoid showing 0 for first
                // slot
                plugin.getTeleportManager().startCountdown(p, tgt, 5, String.valueOf(idx + 1));
            }
        }
    }

    private void cancelPending(UUID uid, boolean playSound) {
        TeleportContext t = pending.remove(uid);
        if (t == null)
            return;
        try {
            t.task.cancel();
        } catch (Throwable ignored) {
        }
        try {
            Player p = plugin.getServer().getPlayer(uid);
            if (p != null) {
                String cancel = ChatColor.translateAlternateColorCodes('&', "&cTeleport cancelled");
                try {
                    p.sendMessage(cancel);
                } catch (Throwable ignored) {
                }
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(cancel));
                } catch (Throwable ignored) {
                }
                if (playSound)
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null)
            return;
        if (!e.getView().getTitle().equals(SpawnCommand.GUI_TITLE))
            return;
        e.setCancelled(true);
    }
}
