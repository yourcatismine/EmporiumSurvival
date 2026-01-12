package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.Location;
import org.bukkit.entity.Player;
// BukkitRunnable import removed

import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public class TeleportManager {

    private final EmporiumSurvival plugin;

    private static class TeleportContext {
        public org.bukkit.scheduler.BukkitTask task;
        public int remaining;
        public Location startLoc;
        public Location target;
        public String spawnLabel; // label to show on completion
    }

    private final Map<UUID, TeleportContext> pending = new HashMap<>();

    public TeleportManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    public boolean isPending(Player p) {
        return pending.containsKey(p.getUniqueId());
    }

    public void startCountdown(Player p, Location target, int seconds, String spawnLabel) {
        UUID uid = p.getUniqueId();
        if (pending.containsKey(uid)) {
            try {
                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
            return;
        }
        TeleportContext ctx = new TeleportContext();
        ctx.remaining = Math.max(0, seconds);
        ctx.startLoc = p.getLocation().clone();
        ctx.target = target;
        ctx.spawnLabel = spawnLabel == null ? "" : spawnLabel;
        ctx.task = plugin.getSchedulerAdapter().runTaskTimer(() -> {
            try {
                if (!p.isOnline()) {
                    TeleportManager.this.cancel(uid, false);
                    return;
                }
                if (p.getLocation().distance(ctx.startLoc) > 0.5) {
                    TeleportManager.this.cancel(uid, true);
                    return;
                }
                if (ctx.remaining <= 0) {
                    pending.remove(uid);
                    try {
                        p.teleport(ctx.target);
                    } catch (Throwable ignored) {
                    }
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                    // show completion message in actionbar only
                    String complete = ChatColor.GRAY + "You were teleport to spawn " + ctx.spawnLabel;
                    try {
                        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(complete));
                    } catch (Throwable ignored) {
                    }
                    if (ctx.task != null)
                        ctx.task.cancel();
                    return;
                }
                String msg = ChatColor.translateAlternateColorCodes('&', "&fTeleporting in &a" + ctx.remaining + "s");
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
                } catch (Throwable ignored) {
                }
                // play enderman sound each tick during countdown
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.0f);
                } catch (Throwable ignored) {
                }
                ctx.remaining--;
            } catch (Throwable ignored) {
            }
        }, 0L, 20L);
    }

    public void cancel(UUID uid, boolean playSound) {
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
}
