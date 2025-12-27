package com.emporium.survival.events;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class AmethystListener implements Listener {
    private final JavaPlugin plugin;

    public AmethystListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        if (player.getInventory() == null) return;
        org.bukkit.inventory.ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR) return;
        Block block = event.getBlock();
        // If this block is currently being processed by our safeBreak flow, ignore to avoid recursion
        if (AmethystItem.isProcessing(block)) return;
        if (!AmethystItem.isAmethystItem(hand)) return;
        String type = hand.getType().toString();
        // Prevent normal break; AmethystItem handles safe breaking and durability
        event.setCancelled(true);

        if (type.endsWith("_PICKAXE") || type.endsWith("_SHOVEL")) {
            AmethystItem.break3x3(block, player);
        } else if (type.endsWith("_AXE")) {
            AmethystItem.breakTree(block, player);
        } else {
            // Default fallback
            AmethystItem.break3x3(block, player);
        }
    }
}
