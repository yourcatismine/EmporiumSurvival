package com.emporium.survival.commands.admin.server;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import com.emporium.survival.events.AmethystItem;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.ChatColor;

import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

public class AmethystCommand implements CommandExecutor, TabCompleter {
    private final EmporiumSurvival plugin;

    public AmethystCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            // allow console to give to players when specifying player and item
            if (args.length < 2) {
                sender.sendMessage(
                        ChatColor.RED + "Only players can use this command without specifying a target player.");
                return true;
            }
        }
        Player p = sender instanceof Player ? (Player) sender : null;

        if (p != null && !p.hasPermission("emporium.amethyst")) {
            p.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        // Determine target and item name from args
        Player target = p;
        OfflinePlayer offTarget = null;
        String itemName = null;
        boolean giveToAll = false;

        if (args.length == 0) {
            String avail = String.join(", ", getAvailableItemNames());
            if (p != null)
                p.sendMessage(ChatColor.YELLOW
                        + "Usage: /amethyst <player> <amethystitem> or /amethyst <amethystitem>\nAvailable: " + avail);
            else
                sender.sendMessage("Usage: /amethyst <player> <amethystitem>\nAvailable: " + avail);
            return true;
        } else if (args.length == 1) {
            // /amethyst <item> (give to self)
            itemName = args[0].toLowerCase();
            if (p == null) {
                sender.sendMessage(ChatColor.RED + "Console must specify a target player when giving items.");
                return true;
            }
        } else {
            // args.length >= 2 -> /amethyst <player> <item>
            if ("*".equals(args[0])) {
                // give to all online players
                if (p != null && !p.hasPermission("emporium.amethyst.others")) {
                    p.sendMessage(ChatColor.RED + "You do not have permission to give to others.");
                    return true;
                }
                giveToAll = true;
            } else {
                Player t = Bukkit.getPlayer(args[0]);
                // If target is online, set target. If offline, we'll queue below.
                if (t != null && t.isOnline()) {
                    // permission to give to others
                    if (p != null && !p.hasPermission("emporium.amethyst.others")) {
                        p.sendMessage(ChatColor.RED + "You do not have permission to give to others.");
                        return true;
                    }
                    target = t;
                } else {
                    // target is offline; require permission to give to others
                    if (p != null && !p.hasPermission("emporium.amethyst.others")) {
                        p.sendMessage(ChatColor.RED + "You do not have permission to give to others.");
                        return true;
                    }
                    target = null; // ensure we don't give to the command sender
                    offTarget = Bukkit.getOfflinePlayer(args[0]);
                }
            }
            itemName = args[1].toLowerCase();
        }

        // resolve item
        ItemStack item = createAmethystItemByName(itemName);
        if (item == null) {
            String avail = String.join(", ", getAvailableItemNames());
            if (p != null)
                p.sendMessage(ChatColor.RED + "Unknown amethyst item: " + itemName + "\nAvailable: " + avail);
            else
                sender.sendMessage(ChatColor.RED + "Unknown amethyst item: " + itemName + "\nAvailable: " + avail);
            return true;
        }
        if (giveToAll) {
            java.util.Collection<? extends Player> online = Bukkit.getOnlinePlayers();
            if (online.isEmpty()) {
                if (p != null)
                    p.sendMessage(ChatColor.RED + "No online players to give to.");
                else
                    sender.sendMessage("No online players to give to.");
                return true;
            }
            for (Player op : online) {
                ItemStack playerItem = item.clone();
                // Set owner for online-time countdown
                ItemMeta meta = playerItem.getItemMeta();
                if (meta != null) {
                    AmethystItem.writeOwner(meta, op.getUniqueId());
                    playerItem.setItemMeta(meta);
                }
                op.getInventory().addItem(playerItem);
                String cfgMsg = plugin.getConfig().getString("amethyst_pickaxe.give-message",
                        "&aGave Amethyst Pickaxe to {player}");
                String msg = cfgMsg.replace("{player}", op.getName());
                op.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
            }
            String summary = org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&aGiven " + itemName + " to " + online.size() + " players.");
            if (p != null)
                p.sendMessage(summary);
            else
                sender.sendMessage(summary);
            return true;
        }

        // If we have an online target, give immediately
        if (target != null && target.isOnline()) {
            // Set owner for online-time countdown
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                AmethystItem.writeOwner(meta, target.getUniqueId());
                item.setItemMeta(meta);
            }
            target.getInventory().addItem(item);
            String cfgMsg = plugin.getConfig().getString("amethyst_pickaxe.give-message",
                    "&aGave Amethyst Pickaxe to {player}");
            String msg = cfgMsg.replace("{player}", target.getName());
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
            if (p != null && !target.equals(p)) {
                p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        "&aGiven " + itemName + " to " + target.getName()));
            }
            return true;
        }

        // Otherwise, target is offline: queue the item for delivery on next join
        OfflinePlayer off = offTarget != null ? offTarget : Bukkit.getOfflinePlayer(args[0]);
        String key = "amethyst_queue." + off.getUniqueId().toString();
        List<String> queue = new ArrayList<>(plugin.getConfig().getStringList(key));
        queue.add(itemName);
        plugin.getConfig().set(key, queue);
        plugin.saveConfig();
        String queuedMsg = "&aQueued " + itemName + " for " + args[0] + " (will be delivered on next join).";
        if (p != null)
            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', queuedMsg));
        else
            sender.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', queuedMsg));
        return true;
    }

    private java.util.List<String> getAvailableItemNames() {
        return java.util.List.of("pickaxe", "shovel", "axe");
    }

    private ItemStack createAmethystItemByName(String name) {
        if (name == null)
            return null;
        switch (name.toLowerCase()) {
            case "pickaxe":
                return AmethystItem.createPickaxe();
            case "shovel":
                return AmethystItem.createShovel();
            case "axe":
                return AmethystItem.createAxe();
            default:
                return null;
        }
    }

    // Using AmethystItem.createPickaxe() which applies config-driven enchants,
    // lore, and persistent data.

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args == null)
            return Collections.emptyList();
        // Suggest item names for second argument: /amethyst <player> <item>
        if (args.length == 2) {
            String partial = args[1] == null ? "" : args[1].toLowerCase();
            List<String> out = new ArrayList<>();
            String[] suggestions = new String[] { "Pickaxe", "Shovel", "Axe" };
            for (String sug : suggestions)
                if (sug.toLowerCase().startsWith(partial))
                    out.add(sug);
            return out;
        }
        // For first arg (player) suggest online player names
        if (args.length == 1) {
            String partial = args[0] == null ? "" : args[0].toLowerCase();
            List<String> names = new ArrayList<>();
            names.add("*");
            for (Player p : Bukkit.getOnlinePlayers()) {
                String n = p.getName();
                if (n.toLowerCase().startsWith(partial))
                    names.add(n);
            }
            return names;
        }
        return Collections.emptyList();
    }
}
