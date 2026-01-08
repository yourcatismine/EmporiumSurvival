package com.emporium.survival.chat;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.UserSettings;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.Sound;
import org.bukkit.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import com.emporium.survival.manager.IgnoreManager;

public class ChatListener implements Listener {

    private final EmporiumSurvival plugin;
    private final ChatFormatter formatter;

    public ChatListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.formatter = new ChatFormatter(plugin);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent evt) {
        if (evt.isCancelled()) return;
        String message = evt.getMessage();
        Player player = evt.getPlayer();

        // If player is in search mode, ignore broadcasting their chat here
        try {
            if (player.hasMetadata("emporium_search_mode")) return;
        } catch (Exception ignored) {}

        // cancel original event and send formatted message on the main thread
        evt.setCancelled(true);
        final Object[] compHolder = new Object[1];
        try { compHolder[0] = formatter.tryParseMiniMessageAsComponent(formatter.format(player, message)); } catch (Throwable ignored) {}
        final Object component = compHolder[0];
        final String finalMessage = message;
        final ChatFormatter finalFormatter = formatter;
        final Player sender = player;

        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player r : Bukkit.getOnlinePlayers()) {
                if (UserSettings.isHideChat(r.getUniqueId())) continue; // skip players who hide chat
                // skip players who have ignored the sender
                try {
                    if (IgnoreManager.isIgnored(r.getUniqueId(), sender.getUniqueId())) continue;
                } catch (Throwable ignored) {}
                if (component != null) {
                    try {
                        // attempt to call Player.sendMessage(Component)
                        Class<?> compClass = Class.forName("net.kyori.adventure.text.Component");
                        java.lang.reflect.Method sendComp = r.getClass().getMethod("sendMessage", compClass);
                        sendComp.invoke(r, component);
                        continue;
                    } catch (Throwable ignored) {}
                }

                // fallback to string send (format using sender context)
                String formatted = finalFormatter.format(sender, finalMessage);
                r.sendMessage(formatted);
            }

            // also log to console: serialize component to legacy if possible
            if (component != null) {
                try {
                    Class<?> legacyClass = Class.forName("net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer");
                    java.lang.reflect.Method legacyMethod = legacyClass.getMethod("legacySection");
                    Object serializer = legacyMethod.invoke(null);
                    Class<?> compClass = Class.forName("net.kyori.adventure.text.Component");
                    java.lang.reflect.Method serialize = serializer.getClass().getMethod("serialize", compClass);
                    Object out = serialize.invoke(serializer, component);
                    if (out instanceof String) Bukkit.getConsoleSender().sendMessage((String) out);
                    else Bukkit.getConsoleSender().sendMessage(component.toString());
                } catch (Throwable ignored) { Bukkit.getConsoleSender().sendMessage(component.toString()); }
            } else {
                Bukkit.getConsoleSender().sendMessage(finalFormatter.format(sender, finalMessage));
            }
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerJoin(PlayerJoinEvent evt) {
        Player p = evt.getPlayer();
        try {
            double pending = com.emporium.survival.commands.auction.StatsDB.takePendingEarnings(plugin, p.getUniqueId());
            if (pending > 0.0) {
                String msg = ChatColor.GRAY + "You earned " + ChatColor.GREEN + "$" + abbreviatePrice(pending) + ChatColor.GRAY + " from auction while you were away";
                try { p.sendMessage(msg); } catch (Exception ignored) {}
                try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg)); } catch (Throwable ignored) {}
                try { p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private String abbreviatePrice(double price) {
        if (price < 1000) {
            if (price == (long) price) return String.format("%d", (long) price);
            return String.format("%.2f", price);
        }
        final String[] suffix = new String[]{"k", "M", "B", "T"};
        double value = price;
        int idx = -1;
        while (value >= 1000 && idx < suffix.length - 1) {
            value /= 1000.0;
            idx++;
        }
        if (idx == -1) return String.format("%.2f", price);
        if (value == (long) value) return String.format("%d%s", (long) value, suffix[idx]);
        return String.format("%.1f%s", value, suffix[idx]);
    }
}
