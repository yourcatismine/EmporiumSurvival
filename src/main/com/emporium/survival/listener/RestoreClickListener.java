package com.emporium.survival.listener;

import com.emporium.survival.manager.RestoreManager;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.entity.Player;
import org.bukkit.block.Block;

import java.util.UUID;

public class RestoreClickListener implements Listener {

    private final RestoreManager manager;

    public RestoreClickListener(RestoreManager manager) {
        this.manager = manager;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (!(a == Action.RIGHT_CLICK_BLOCK || a == Action.LEFT_CLICK_BLOCK)) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Location loc = b.getLocation();
        String which = manager.handleClickSetPos(id, loc);
        if (which != null) {
            e.setCancelled(true);
            if (which.equals("pos1")) p.sendMessage("Position 1 set to block at " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + " in " + loc.getWorld().getName());
            else p.sendMessage("Position 2 set to block at " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + " in " + loc.getWorld().getName());
        }
    }
}
