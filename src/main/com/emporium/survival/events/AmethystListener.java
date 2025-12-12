package com.emporium.survival.events;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class AmethystListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!AmethystPickaxe.isAmethystItem(tool)) return;

        // Prevent the normal block-break handling and perform safe 3x3
        event.setCancelled(true);
        AmethystPickaxe.break3x3(event.getBlock(), p);
    }
}
