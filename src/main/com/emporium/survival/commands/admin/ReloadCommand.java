package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import net.md_5.bungee.api.ChatColor;

public class ReloadCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    public ReloadCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporiumsurvival.reload")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }
        plugin.reloadAll();
        sender.sendMessage(ChatColor.GREEN + "EmporiumSurvival reloaded.");
        return true;
    }
}
