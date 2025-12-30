package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.IgnoreManager;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public class UnignoreCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public UnignoreCommand(EmporiumSurvival plugin) { this.plugin = plugin; }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) { sender.sendMessage(color("&cThis command is for players only.")); return true; }
        Player p = (Player) sender;
        if (args.length < 1) { p.sendMessage(color("&eUsage: /unignore <player>")); return true; }
        String name = args[0];
        UUID me = p.getUniqueId();
        Set<UUID> ignored = IgnoreManager.getIgnored(me);
        if (ignored.isEmpty()) { p.sendMessage(color("&cYou are not ignoring anyone.")); return true; }

        UUID match = null;
        for (UUID u : ignored) {
            try {
                Player online = Bukkit.getPlayer(u);
                String otherName = (online != null) ? online.getName() : (Bukkit.getOfflinePlayer(u) != null ? Bukkit.getOfflinePlayer(u).getName() : null);
                if (otherName != null && otherName.equalsIgnoreCase(name)) { match = u; break; }
            } catch (Throwable ignoredEx) {}
        }
        if (match == null) { p.sendMessage(color("&cThat player is not in your ignore list.")); return true; }
        IgnoreManager.setIgnored(me, match, false);
        String otherName = Bukkit.getOfflinePlayer(match).getName();
        p.sendMessage(color("&7You stopped ignoring &a" + (otherName == null ? "player" : otherName)));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) return Collections.emptyList();
        if (args.length != 1) return Collections.emptyList();
        Player p = (Player) sender;
        String cur = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        Set<UUID> ignored = IgnoreManager.getIgnored(p.getUniqueId());
        if (ignored.isEmpty()) return out;
        for (UUID u : ignored) {
            try {
                String name = null;
                Player online = Bukkit.getPlayer(u);
                if (online != null) name = online.getName(); else {
                    OfflinePlayer off = Bukkit.getOfflinePlayer(u);
                    if (off != null) name = off.getName();
                }
                if (name != null && name.toLowerCase(Locale.ROOT).startsWith(cur)) out.add(name);
            } catch (Throwable ignoredEx) {}
        }
        return out;
    }
}
