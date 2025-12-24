package com.emporium.survival.events;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.bukkit.block.Block;

public class AmethystListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!AmethystItem.isAmethystItem(tool)) return;

        // Decide effect based on held tool type. Only cancel the event when applying a special effect.
        Material t = tool == null ? null : tool.getType();
        Block blk = event.getBlock();
        // If this is a spawner, don't intercept — allow dedicated spawner plugin to handle drops.
        try {
            if (blk != null && blk.getType() == Material.SPAWNER) return;
        } catch (Throwable ignored) {}
        try {
            if (t != null && t.toString().endsWith("_AXE")) {
                if (AmethystItem.isAxeAllowed(blk.getType())) {
                    event.setCancelled(true);
                    AmethystItem.breakTree(blk, p);
                } else {
                    // not a configured tree block -> let vanilla handle
                    return;
                }
            } else if (t != null && t.toString().endsWith("_SHOVEL")) {
                if (AmethystItem.isShovelAllowed(blk.getType())) {
                    event.setCancelled(true);
                    AmethystItem.break3x3(blk, p);
                } else {
                    return;
                }
            } else {
                // default to pickaxe behaviour
                event.setCancelled(true);
                AmethystItem.break3x3(blk, p);
            }
        } catch (Throwable ignored) {}
    }
}
