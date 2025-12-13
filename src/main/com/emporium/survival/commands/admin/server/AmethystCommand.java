package com.emporium.survival.commands.admin.server;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import com.emporium.survival.events.AmethystPickaxe;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.ChatColor;

import java.util.Map;

public class AmethystCommand implements CommandExecutor {
    private final EmporiumSurvival plugin;

    public AmethystCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        Player p = (Player) sender;

        if (!p.hasPermission("emporium.amethyst")) {
            p.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        Player target = p;
        if (args.length >= 1) {
            Player t = Bukkit.getPlayer(args[0]);
            if (t == null || !t.isOnline()) {
                p.sendMessage(ChatColor.RED + "Player not online: " + args[0]);
                return true;
            }
            if (!p.hasPermission("emporium.amethyst.others")) {
                p.sendMessage(ChatColor.RED + "You do not have permission to give to others.");
                return true;
            }
            target = t;
        }

        ItemStack item = AmethystPickaxe.createPickaxe();
        if (item == null) {
            p.sendMessage(ChatColor.RED + "Failed to create Amethyst Pickaxe; check config.");
            return true;
        }

        target.getInventory().addItem(item);
        String msg = plugin.getConfig().getString("amethyst_pickaxe.give-message", "&aGave Amethyst Pickaxe to {player}");
        msg = msg.replace("{player}", target.getName());
        target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
        if (!target.equals(p)) {
            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', "&aGiven Amethyst Pickaxe to " + target.getName()));
        }
        return true;
    }

    // Using AmethystPickaxe.createPickaxe() which applies config-driven enchants, lore, and persistent data.
}
