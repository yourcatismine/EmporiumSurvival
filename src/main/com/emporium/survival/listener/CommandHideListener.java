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
     * Step 1: Hide it from the Tab-Complete list (Visual)
     */
    @EventHandler
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        // We usually want OPs to still see these for debugging
        if (event.getPlayer().isOp()) return;

        Collection<String> commands = event.getCommands();
        // Removes anything starting with "emporiumsurvival:" from the suggestion list
        commands.removeIf(command -> command.startsWith("emporiumsurvival:"));
    }

    /**
     * Step 2: Block execution if they try to type it manually
     */
    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        // Allow OPs to still use the commands if they need to
        if (event.getPlayer().isOp()) return;

        String message = event.getMessage().toLowerCase();

        // Check if the command starts with the plugin prefix (e.g. /emporiumsurvival:tpa)
        // OR if they are trying to type the main command /emporiumsurvival
        if (message.startsWith("/emporiumsurvival:") || 
            message.startsWith("/emporiumsurvival ") || 
            message.equals("/emporiumsurvival")) {

            // Stop the command from happening
            event.setCancelled(true);

            // Send the fake "Unknown Command" message
            // This is the default Minecraft message. You can change it if your server uses a custom one.
            event.getPlayer().sendMessage("Unknown command. Type \"/help\" for help.");
        }
    }
}