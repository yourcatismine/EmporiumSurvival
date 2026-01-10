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
            sender.sendMessage(ChatColor.YELLOW
                    + "Usage: /crate create <name> <container> | /crate holo <set|add|delete|center> ...");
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
                        if (lc.contains("ender"))
                            mat = org.bukkit.Material.ENDER_CHEST;
                        else if (lc.contains("shulker"))
                            mat = org.bukkit.Material.SHULKER_BOX;
                        else if (lc.contains("barrel"))
                            mat = org.bukkit.Material.BARREL;
                        else
                            mat = org.bukkit.Material.CHEST;
                        org.bukkit.inventory.ItemStack is = new org.bukkit.inventory.ItemStack(mat);
                        org.bukkit.inventory.meta.ItemMeta im = is.getItemMeta();
                        if (im != null) {
                            im.setDisplayName(org.bukkit.ChatColor.GOLD + name);
                            NamespacedKey nk = new NamespacedKey(plugin, "emporium_crate");
                            im.getPersistentDataContainer().set(nk, org.bukkit.persistence.PersistentDataType.STRING,
                                    name.toLowerCase());
                            NamespacedKey nk2 = new NamespacedKey(plugin, "emporium_crate_key");
                            im.getPersistentDataContainer().set(nk2, org.bukkit.persistence.PersistentDataType.STRING,
                                    requiredKey);
                            is.setItemMeta(im);
                        }
                        p.getInventory().addItem(is);
                        p.sendMessage(ChatColor.GREEN + "You received the crate block for " + name
                                + ". Place it to register the crate.");
                    } catch (Throwable t) {
                        sender.sendMessage(ChatColor.YELLOW + "Could not give crate item: " + t.getMessage());
                    }
                } else {
                    // console: inform how to set center
                    sender.sendMessage(ChatColor.YELLOW
                            + "Give the crate item to a player or set center with: /crate holo center " + name);
                }
            } else
                sender.sendMessage(ChatColor.RED + "Failed to create crate.");
            return true;
        }

        if (sub.equals("delete")) {
            if (args.length < 2) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /crate delete <name>");
                return true;
            }
            String name = args[1];
            String key = mgr.resolveCrateKey(name);
            if (key == null) {
                sender.sendMessage(ChatColor.RED + "Crate not found: " + name);
                return true;
            }
            boolean ok = mgr.deleteCrate(key);
            if (ok)
                sender.sendMessage(ChatColor.GREEN + "Deleted crate " + name + " and removed placed containers.");
            else
                sender.sendMessage(ChatColor.RED + "Failed to delete crate " + name + ".");
            return true;
        }

        // 'holo' subcommand removed

        sender.sendMessage(ChatColor.YELLOW + "Unknown subcommand. Use create or holo.");
        return true;
    }

    private String joinArgs(String[] args, int start) {
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < args.length; i++) {
            if (i > start)
                sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            subs.add("create");
            subs.add("delete");
            return subs;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            // suggest container types
            List<String> cont = new ArrayList<>();
            cont.add("chest");
            cont.add("enderchest");
            cont.add("shulker");
            cont.add("barrel");
            return cont;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("delete")) {
            List<String> names = new ArrayList<>();
            try {
                for (String n : plugin.getCrateManager().listCrates())
                    names.add(n);
            } catch (Throwable ignored) {
            }
            return names;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("create")) {
            // suggest available keys from config (normalized)
            List<String> keys = new ArrayList<>();
            try {
                for (String k : plugin.getKeyConfig().getStringList("keys-countdown.available-keys")) {
                    String nk = plugin.normalizeKeyName(k);
                    if (nk != null && !nk.isEmpty())
                        keys.add(nk);
                }
            } catch (Throwable ignored) {
            }
            return keys;
        }
        return Collections.emptyList();
    }
}
