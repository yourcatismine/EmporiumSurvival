package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.RestoreManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import net.md_5.bungee.api.ChatColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RestoreCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private final RestoreManager manager;

    public RestoreCommand(EmporiumSurvival plugin, RestoreManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporium.admin.regrestore")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW
                    + "Usage: /regrestore save <name> | /regrestore load <name> | /regrestore start [minutes] | /regrestore stop");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("save")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command must be run by a player.");
                return true;
            }
            Player p = (Player) sender;
            String name = "region";
            if (args.length >= 2)
                name = args[1];
            boolean ok = manager.saveRegionFromWorldEdit(p, name);
            if (!ok)
                ok = manager.saveRegionFromPositions(p, name);
            if (ok) {
                p.sendMessage(ChatColor.GREEN + "Saved region as '" + name + "'. Use /regrestore load " + name
                        + " to load it.");
            } else {
                p.sendMessage(ChatColor.RED
                        + "Failed to save region. Use WorldEdit/FAWE selection or set positions with /regrestore pos1 and /regrestore pos2 or by clicking.");
            }
            return true;
        }

        if (sub.equals("pos1")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command must be run by a player.");
                return true;
            }
            Player p = (Player) sender;
            manager.markAwaitingPos1(p);
            return true;
        }

        if (sub.equals("pos2")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command must be run by a player.");
                return true;
            }
            Player p = (Player) sender;
            manager.markAwaitingPos2(p);
            return true;
        }

        if (sub.equals("load")) {
            if (args.length < 2) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /regrestore load <name>");
                return true;
            }
            String name = args[1];
            boolean ok = manager.loadRegion(name);
            if (ok)
                sender.sendMessage(ChatColor.GREEN + "Loaded region: '" + name
                        + "'. Use /regrestore start to begin scheduled restores.");
            else
                sender.sendMessage(ChatColor.RED + "Failed to load region: '" + name + "'.");
            return true;
        }

        if (sub.equals("start")) {
            long minutes = plugin.getRestoreConfig().getLong("restore.minutes", 3);
            if (args.length >= 2) {
                try {
                    minutes = Long.parseLong(args[1]);
                } catch (Throwable ignored) {
                }
            }
            if (!manager.hasSavedRegion()) {
                sender.sendMessage(ChatColor.RED
                        + "No saved region loaded. Use /regrestore load <name> or /regrestore save <name> first.");
                return true;
            }
            boolean started = manager.startAutoRestore(minutes);
            if (started)
                sender.sendMessage(ChatColor.GREEN + "Restore started. Interval: " + minutes + " minute(s).");
            else
                sender.sendMessage(ChatColor.RED + "Restore already running or failed to start.");
            return true;
        }

        if (sub.equals("stop")) {
            boolean stopped = manager.stopAutoRestore();
            if (stopped)
                sender.sendMessage(ChatColor.GREEN + "Restore stopped.");
            else
                sender.sendMessage(ChatColor.RED + "Restore was not running.");
            return true;
        }

        sender.sendMessage(ChatColor.YELLOW + "Unknown subcommand. Use save, load, start or stop.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            subs.add("save");
            subs.add("load");
            subs.add("pos1");
            subs.add("pos2");
            subs.add("start");
            subs.add("stop");
            return subs;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("load") || args[0].equalsIgnoreCase("save"))) {
            try {
                List<String> regions = manager.listSavedRegions();
                return regions;
            } catch (Throwable ignored) {
            }
        }
        return Collections.emptyList();
    }
}
