package com.emporium.system;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public class MessageHider implements Listener {

    public MessageHider(Plugin plugin) {
        // Automatically disable achievement announcements in all loaded worlds
        // This is the most reliable way to hide "Player has made the advancement..."
        try {
            for (World world : Bukkit.getWorlds()) {
                world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
            }
        } catch (Throwable ignored) {}

        plugin.getLogger().info("MessageHider initialized");
    }

    /**
     * Hides the "Player joined the game" message.
     */
    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        event.setJoinMessage(null);
    }

    /**
     * Hides the "Player left the game" message.
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        event.setQuitMessage(null);
    }
}
