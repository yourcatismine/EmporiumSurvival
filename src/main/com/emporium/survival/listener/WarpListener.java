package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.commands.WarpCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.entity.Player;

public class WarpListener implements Listener {
    private final EmporiumSurvival plugin;
    private final WarpCommand warpCommand;

    public WarpListener(EmporiumSurvival plugin, WarpCommand warpCommand) {
        this.plugin = plugin;
        this.warpCommand = warpCommand;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        if (!warpCommand.hasPending(p.getUniqueId())) return;
        // cancel when changing block position (small movements allowed)
        if (event.getFrom().getBlockX() != event.getTo().getBlockX()
                || event.getFrom().getBlockY() != event.getTo().getBlockY()
                || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
            warpCommand.cancelPending(p.getUniqueId(), true);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player p = (Player) event.getEntity();
        if (!warpCommand.hasPending(p.getUniqueId())) return;
        // cancel on damage
        warpCommand.cancelPending(p.getUniqueId(), true);
    }
}
