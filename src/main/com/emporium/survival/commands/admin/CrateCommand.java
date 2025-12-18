package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.CrateManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class CrateCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public CrateCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporium.admin.crate")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /crate create <name> <container> | /crate holo <set|add|delete|center> ...");
            return true;
        }

        String sub = args[0].toLowerCase();
        CrateManager mgr = plugin.getCrateManager();
        if (sub.equals("create")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /crate create <name> <container> <key>");
                return true;
            }
            String name = args[1];
            String container = args[2];
            String requiredKey = args[3];
            if (mgr.crateExists(name)) {
                sender.sendMessage(ChatColor.RED + "Crate already exists: " + name);
                return true;
            }
            boolean ok = mgr.createCrate(name, container, requiredKey);
            if (ok) {
                sender.sendMessage(ChatColor.GREEN + "Created crate " + name + " with container " + container + ".");
                // If the sender is a player, give them the container item to place
                if (sender instanceof Player) {
                    Player p = (Player) sender;
                    try {
                        org.bukkit.Material mat = org.bukkit.Material.CHEST;
                        String lc = container.toLowerCase();
                        if (lc.contains("ender")) mat = org.bukkit.Material.ENDER_CHEST;
                        else if (lc.contains("shulker")) mat = org.bukkit.Material.SHULKER_BOX;
                        else if (lc.contains("barrel")) mat = org.bukkit.Material.BARREL;
                        else mat = org.bukkit.Material.CHEST;
                        org.bukkit.inventory.ItemStack is = new org.bukkit.inventory.ItemStack(mat);
                        org.bukkit.inventory.meta.ItemMeta im = is.getItemMeta();
                        if (im != null) {
                            im.setDisplayName(org.bukkit.ChatColor.GOLD + name);
                            NamespacedKey nk = new NamespacedKey(plugin, "emporium_crate");
                            im.getPersistentDataContainer().set(nk, org.bukkit.persistence.PersistentDataType.STRING, name.toLowerCase());
                            NamespacedKey nk2 = new NamespacedKey(plugin, "emporium_crate_key");
                            im.getPersistentDataContainer().set(nk2, org.bukkit.persistence.PersistentDataType.STRING, requiredKey);
                            is.setItemMeta(im);
                        }
                        p.getInventory().addItem(is);
                        p.sendMessage(ChatColor.GREEN + "You received the crate block for " + name + ". Place it to register the crate.");
                    } catch (Throwable t) {
                        sender.sendMessage(ChatColor.YELLOW + "Could not give crate item: " + t.getMessage());
                    }
                } else {
                    // console: inform how to set center
                    sender.sendMessage(ChatColor.YELLOW + "Give the crate item to a player or set center with: /crate holo center " + name);
                }
            } else sender.sendMessage(ChatColor.RED + "Failed to create crate.");
            return true;
        }

        if (sub.equals("holo")) {
            if (args.length < 2) { sender.sendMessage(ChatColor.YELLOW + "Usage: /crate holo <set|add|delete|center> ..."); return true; }
            // If only '/crate holo <name>' was provided, show crate info including container and holo lines
            if (args.length == 2) {
                String name = args[1];
                if (!mgr.crateExists(name)) { sender.sendMessage(ChatColor.RED + "Crate not found: " + name); return true; }
                String container = mgr.getContainer(name);
                Location center = mgr.getCenter(name);
                sender.sendMessage(ChatColor.GOLD + "Crate: " + ChatColor.WHITE + name + ChatColor.RESET + " - container: " + ChatColor.AQUA + container);
                if (center != null) {
                    sender.sendMessage(ChatColor.GRAY + "Center: " + center.getWorld().getName() + " (" + center.getBlockX() + ", " + center.getBlockY() + ", " + center.getBlockZ() + ")");
                } else {
                    sender.sendMessage(ChatColor.GRAY + "Center: not set");
                }
                List<String> lines = mgr.getHoloLines(name);
                sender.sendMessage(ChatColor.YELLOW + "Holo lines (1-based):");
                if (lines == null || lines.isEmpty()) {
                    sender.sendMessage(ChatColor.GRAY + "  (none)");
                } else {
                    for (int i = 0; i < lines.size(); i++) {
                        sender.sendMessage(ChatColor.GRAY + "  " + (i+1) + ". " + ChatColor.WHITE + lines.get(i));
                    }
                }
                return true;
            }
            String action = args[1].toLowerCase();
            if (action.equals("set")) {
                if (args.length < 5) { sender.sendMessage(ChatColor.YELLOW + "Usage: /crate holo set <name> <number line> <holoname>"); return true; }
                String name = args[2];
                int idx; try { idx = Integer.parseInt(args[3]); } catch (Throwable t) { sender.sendMessage(ChatColor.RED + "Line must be a number"); return true; }
                String text = joinArgs(args, 4);
                boolean ok = mgr.setHoloLine(name, idx, text);
                if (ok) sender.sendMessage(ChatColor.GREEN + "Set holo line " + idx + " for crate " + name + ".");
                else sender.sendMessage(ChatColor.RED + "Failed to set holo line (invalid index or crate missing).");
                return true;
            }
            if (action.equals("add")) {
                if (args.length < 5) { sender.sendMessage(ChatColor.YELLOW + "Usage: /crate holo add <name> <number line> <holoname>"); return true; }
                String name = args[2];
                int idx; try { idx = Integer.parseInt(args[3]); } catch (Throwable t) { sender.sendMessage(ChatColor.RED + "Line must be a number"); return true; }
                String text = joinArgs(args, 4);
                boolean ok = mgr.addHoloLine(name, idx, text);
                if (ok) sender.sendMessage(ChatColor.GREEN + "Added holo line at " + idx + " for crate " + name + ".");
                else sender.sendMessage(ChatColor.RED + "Failed to add holo line (crate missing).");
                return true;
            }
            if (action.equals("delete")) {
                if (args.length < 4) { sender.sendMessage(ChatColor.YELLOW + "Usage: /crate holo delete <name> <number line>"); return true; }
                String name = args[2];
                int idx; try { idx = Integer.parseInt(args[3]); } catch (Throwable t) { sender.sendMessage(ChatColor.RED + "Line must be a number"); return true; }
                boolean ok = mgr.deleteHoloLine(name, idx);
                if (ok) sender.sendMessage(ChatColor.GREEN + "Deleted holo line " + idx + " for crate " + name + ".");
                else sender.sendMessage(ChatColor.RED + "Failed to delete holo line (invalid index or crate missing).");
                return true;
            }
            if (action.equals("center")) {
                if (!(sender instanceof Player)) { sender.sendMessage(ChatColor.RED + "Only players can set holo center."); return true; }
                if (args.length < 3) { sender.sendMessage(ChatColor.YELLOW + "Usage: /crate holo center <name>"); return true; }
                String name = args[2];
                Player p = (Player) sender;
                Location loc = p.getLocation();
                mgr.setCenter(name, loc);
                sender.sendMessage(ChatColor.GREEN + "Set center for crate " + name + " to your location.");
                try { mgr.placeContainer(name); } catch (Throwable ignored) {}
                return true;
            }
            sender.sendMessage(ChatColor.YELLOW + "Unknown holo action. Use set/add/delete/center.");
            return true;
        }

        sender.sendMessage(ChatColor.YELLOW + "Unknown subcommand. Use create or holo.");
        return true;
    }

    private String joinArgs(String[] args, int start) {
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < args.length; i++) {
            if (i > start) sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(); subs.add("create"); subs.add("holo"); return subs;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("holo")) {
            List<String> subs = new ArrayList<>(); subs.add("set"); subs.add("add"); subs.add("delete"); subs.add("center"); return subs;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            // suggest container types
            List<String> cont = new ArrayList<>(); cont.add("chest"); cont.add("enderchest"); cont.add("shulker"); cont.add("barrel"); return cont;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("create")) {
            // suggest available keys from config (normalized)
            List<String> keys = new ArrayList<>();
            try {
                for (String k : plugin.getConfig().getStringList("settings.keys-countdown.available-keys")) {
                    String nk = plugin.normalizeKeyName(k);
                    if (nk != null && !nk.isEmpty()) keys.add(nk);
                }
            } catch (Throwable ignored) {}
            return keys;
        }
        return Collections.emptyList();
    }
}
