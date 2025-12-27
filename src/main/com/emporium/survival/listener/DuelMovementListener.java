package com.emporium.survival.listener;

import com.emporium.survival.commands.DuelCommand;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.entity.Player;
import org.bukkit.Location;

public class DuelMovementListener implements Listener {

    private final DuelCommand duel;

    public DuelMovementListener(DuelCommand duel) {
        this.duel = duel;
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        try {
            if (duel == null) return;
            if (!duel.isFrozen(p.getUniqueId())) return;
            Location from = e.getFrom();
            Location to = e.getTo();
            if (to == null || from == null) return;
            // allow looking around (yaw/pitch changes) but prevent position changes
            if (Math.abs(from.getX() - to.getX()) > 0.0001 || Math.abs(from.getY() - to.getY()) > 0.0001 || Math.abs(from.getZ() - to.getZ()) > 0.0001) {
                // keep position, allow yaw/pitch from client's to
                Location keep = new Location(from.getWorld(), from.getX(), from.getY(), from.getZ(), to.getYaw(), to.getPitch());
                e.setTo(keep);
            }
        } catch (Throwable ignored) {}
    }
}
