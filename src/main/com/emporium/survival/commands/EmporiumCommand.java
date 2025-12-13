package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import net.md_5.bungee.api.ChatColor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;

public class EmporiumCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public EmporiumCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(ChatColor.GOLD + "Usage: /emporium <reload>");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("reload")) {
            if (!sender.hasPermission("emporiumsurvival.reload")) {
                sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return true;
            }
            plugin.reloadAll();
            sender.sendMessage(ChatColor.GREEN + "EmporiumSurvival reloaded.");
            return true;
        }

        sender.sendMessage(ChatColor.RED + "Unknown subcommand. Use /emporium reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = Arrays.asList("reload");
            String cur = args[0].toLowerCase();
            List<String> out = new ArrayList<>();
            for (String s : subs) if (s.startsWith(cur)) out.add(s);
            return out;
        }
        return Collections.emptyList();
    }
}
