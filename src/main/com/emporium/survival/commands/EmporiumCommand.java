package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.events.AmethystPickaxe;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import net.md_5.bungee.api.ChatColor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class EmporiumCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    // Known amethyst items (extendable)
    private static final List<String> AMETHYST_ITEMS = Collections.unmodifiableList(
            Arrays.asList("pickaxe")
    );

    public EmporiumCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(ChatColor.GOLD + "Usage: /emporium <reload|amethyst>");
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

        if (sub.equals("amethyst")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players may request amethyst items.");
                return true;
            }
            Player p = (Player) sender;
            if (args.length == 1) {
                // list available amethyst items
                p.sendMessage(ChatColor.LIGHT_PURPLE + "Available Amethyst items: " + String.join(", ", AMETHYST_ITEMS));
                p.sendMessage(ChatColor.GRAY + "Usage: /emporium amethyst <item>");
                return true;
            }
            String item = args[1].toLowerCase();
            if (item.equals("pickaxe")) {
                ItemStack pick = AmethystPickaxe.createPickaxe();
                p.getInventory().addItem(pick);
                p.sendMessage(ChatColor.GREEN + "Gave you an Amethyst Pickaxe.");
                return true;
            }
            p.sendMessage(ChatColor.RED + "Unknown amethyst item: " + item);
            return true;
        }

        sender.sendMessage(ChatColor.RED + "Unknown subcommand. Use /emporium amethyst or /emporium reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = Arrays.asList("reload", "amethyst");
            String cur = args[0].toLowerCase();
            List<String> out = new ArrayList<>();
            for (String s : subs) if (s.startsWith(cur)) out.add(s);
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("amethyst")) {
            String cur = args[1].toLowerCase();
            List<String> out = new ArrayList<>();
            for (String s : AMETHYST_ITEMS) if (s.startsWith(cur)) out.add(s);
            return out;
        }
        return Collections.emptyList();
    }
}
