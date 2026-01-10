package com.emporium.survival.listener;

import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.entity.Player;
import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.PlayerData;

public class KeyCountdownListener implements Listener {

    private final EmporiumSurvival plugin;

    public KeyCountdownListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // ensure player data exists
        long defaultSeconds = plugin.getKeyConfig().getLong("keys-countdown.seconds", 0)
                + plugin.getKeyConfig().getLong("keys-countdown.minutes", 0) * 60;
        plugin.getPlayerDataManager().getOrCreate(p.getUniqueId(), p.getName(), defaultSeconds);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        // save player data on quit
        try {
            plugin.getPlayerDataManager().savePlayer(p.getUniqueId());
        } catch (Throwable ignored) {
        }
    }
}
