package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.SpawnManager;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SetSpawnCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;
    private final SpawnManager spawnManager;

    public SetSpawnCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.spawnManager = plugin.getSpawnManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;
        if (!p.hasPermission("emporium.setspawn")) {
            p.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }
        if (args.length < 1) {
            p.sendMessage(ChatColor.YELLOW + "Usage: /setspawn <name>");
            return true;
        }
        String name = args[0];
        boolean ok = spawnManager.saveSpawn(name, p.getLocation());
        if (ok) p.sendMessage(ChatColor.GREEN + "Saved spawn '" + name + "'.");
        else p.sendMessage(ChatColor.RED + "Failed to save spawn. Check server logs.");
        return true;
    }
}
