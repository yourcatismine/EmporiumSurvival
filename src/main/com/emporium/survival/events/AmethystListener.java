package com.emporium.survival.events;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class AmethystListener implements Listener {
    private final JavaPlugin plugin;

    public AmethystListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player == null)
            return;
        if (player.getInventory() == null)
            return;
        org.bukkit.inventory.ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR)
            return;
        Block block = event.getBlock();
        // If this block is currently being processed by our safeBreak flow, ignore to
        // avoid recursion
        if (AmethystItem.isProcessing(block))
            return;
        if (!AmethystItem.isAmethystItem(hand))
            return;

        // Check if this block is ignored/banned
        Material blockMat = block.getType();
        if (AmethystItem.isIgnoredMaterial(blockMat)) {
            // Allow normal single-block breaking for ignored blocks
            // Don't cancel the event, let it proceed normally
            return;
        }

        String type = hand.getType().toString();

        // Check if this block is allowed for the specific tool type
        // If not allowed, let it break normally without special effects
        if (type.endsWith("_SHOVEL") && !AmethystItem.isShovelAllowed(blockMat)) {
            // Allow normal single-block breaking
            return;
        }
        if (type.endsWith("_AXE") && !AmethystItem.isAxeAllowed(blockMat)) {
            // Allow normal single-block breaking
            return;
        }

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

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player == null)
            return;

        // Track player for online-time countdown
        AmethystItem.onPlayerJoin(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player == null)
            return;

        // Stop tracking player for online-time countdown
        AmethystItem.onPlayerQuit(player);
    }
}
