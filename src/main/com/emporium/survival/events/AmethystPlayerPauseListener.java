package com.emporium.survival.events;

import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.entity.Player;

public class AmethystPlayerPauseListener implements Listener {

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        try { AmethystItem.recordLogout(p.getUniqueId(), System.currentTimeMillis()); } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        try {
            Long last = AmethystItem.popLogout(p.getUniqueId());
            if (last == null) return;
            long offline = System.currentTimeMillis() - last;
            if (offline <= 1000L) return;
            AmethystItem.applyOfflinePause(p, offline);
        } catch (Throwable ignored) {}
    }
}
