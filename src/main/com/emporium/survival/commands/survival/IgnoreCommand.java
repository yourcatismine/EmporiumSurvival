package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.IgnoreManager;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public class IgnoreCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public IgnoreCommand(EmporiumSurvival plugin) { this.plugin = plugin; }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) { sender.sendMessage(color("&cThis command is for players only.")); return true; }
        Player p = (Player) sender;
        if (args.length < 1) { p.sendMessage(color("&eUsage: /ignore <player>")); return true; }
        Player tgt = Bukkit.getPlayerExact(args[0]);
        if (tgt == null || !tgt.isOnline()) { p.sendMessage(color("&cThis user is not online")); return true; }
        if (tgt.getUniqueId().equals(p.getUniqueId())) { p.sendMessage(color("&cYou cannot ignore yourself.")); return true; }
        UUID me = p.getUniqueId();
        UUID other = tgt.getUniqueId();
        boolean currently = IgnoreManager.isIgnored(me, other);
        IgnoreManager.setIgnored(me, other, !currently);
        if (!currently) {
            p.sendMessage(color("&7You are now ignoring &a" + tgt.getName()));
        } else {
            p.sendMessage(color("&7You stopped ignoring &a" + tgt.getName()));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) return Collections.emptyList();
        if (args.length != 1) return Collections.emptyList();
        String cur = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(cur)) out.add(p.getName());
        }
        return out;
    }
}
