package com.emporium.survival.listener;

import com.emporium.survival.commands.DuelCommand;
import com.emporium.survival.EmporiumSurvival;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.entity.Player;
import org.bukkit.block.BlockState;

public class DuelListener implements Listener {

    private final DuelCommand duel;
    private final EmporiumSurvival plugin;

    public DuelListener(DuelCommand duel, EmporiumSurvival plugin) {
        this.duel = duel;
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        try {
            Player p = e.getPlayer();
            // FIX: Capture the block state NOW (before it becomes Air).
            // This ensures we save "Log" or "Ore" to the change log.
            duel.recordOriginalBlock(p.getUniqueId(), e.getBlock().getState());
        } catch (Throwable ignored) {}
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent e) {
        try {
            Player p = e.getPlayer();
            // FIX: Capture getBlockReplacedState().
            // This captures the "AIR" (or grass) that existed BEFORE the block was placed.
            // If we used e.getBlock(), we would save the new block, and the plugin would "restore" the placed block instead of removing it.
            BlockState previousBlock = e.getBlockReplacedState();
            duel.recordOriginalBlock(p.getUniqueId(), previousBlock);
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        try {
            Player victim = e.getEntity();
            // ensure dead players are removed from the duel queue so they are not matched while awaiting respawn
            try { duel.leaveQueue(victim.getUniqueId()); } catch (Throwable ignored) {}
            java.util.UUID opp = duel.getOpponent(victim.getUniqueId());
            if (opp != null) {
                // Opponent wins if player dies
                duel.handleWin(opp, victim.getUniqueId());
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        try {
            java.util.UUID id = e.getPlayer().getUniqueId();
            // remove from queue if they were waiting
            try { duel.leaveQueue(id); } catch (Throwable ignored) {}
            java.util.UUID opp = duel.removeActive(id);
            if (opp != null) {
                // If you quit, opponent wins
                duel.handleWin(opp, id);
                // send a title and actionbar informing the winner their opponent left
                try {
                    Player winner = plugin.getServer().getPlayer(opp);
                    if (winner != null && winner.isOnline()) {
                        String t = org.bukkit.ChatColor.translateAlternateColorCodes('&', duel.cfgString("ui.forfeit.title", "&aOpponent Left"));
                        String s = org.bukkit.ChatColor.translateAlternateColorCodes('&', duel.cfgString("ui.forfeit.subtitle", "&fYou won by forfeit"));
                        String ab = org.bukkit.ChatColor.translateAlternateColorCodes('&', duel.cfgString("ui.forfeit.actionbar", "&aOpponent left the server. You win!"));
                        try { winner.sendTitle(t, s, 5, 100, 5); } catch (Throwable ignored) {}
                        try { winner.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ab)); } catch (Throwable ignored) {}
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }
}