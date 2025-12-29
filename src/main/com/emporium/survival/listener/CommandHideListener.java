package com.emporium.survival.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;

public class CommandHideListener implements Listener {

    private final JavaPlugin plugin;

    public CommandHideListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Step 1: Hide from the Tab-Complete list (Visual)
     */
    @EventHandler
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        // OPs should still see everything for debugging
        if (event.getPlayer().isOp()) return;

        Collection<String> commands = event.getCommands();
        
        // Remove commands if they start with specific names
        // Note: In this event, commands do NOT start with "/"
        commands.removeIf(command -> 
            command.startsWith("emporiumsurvival:") || 
            command.startsWith("vulcan") || 
            command.startsWith("matrix")
        );
    }

    /**
     * Step 2: Block execution if they try to type it manually
     */
    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        // Allow OPs to bypass
        if (event.getPlayer().isOp()) return;

        String message = event.getMessage().toLowerCase();

        if (shouldBlock(message)) {
            event.setCancelled(true);
            // Send standard "Unknown Command" message to fake that it doesn't exist
            event.getPlayer().sendMessage("Unknown command. Type \"/help\" for help.");
        }
    }

    private boolean shouldBlock(String message) {
        // Block Emporium internal commands
        if (message.startsWith("/emporiumsurvival:") || 
            message.startsWith("/emporiumsurvival ") || 
            message.equals("/emporiumsurvival")) {
            return true;
        }

        // Block ALL Vulcan commands (e.g. /vulcan, /vulcan:alerts, /vulcan:jday)
        if (message.startsWith("/vulcan")) {
            return true;
        }

        // Block ALL Matrix commands (e.g. /matrix, /matrix:matrix)
        if (message.startsWith("/matrix")) {
            return true;
        }

        return false;
    }
}