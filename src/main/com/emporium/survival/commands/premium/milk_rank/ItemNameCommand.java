package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ItemNameCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public ItemNameCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporium.premium.itemname")) {
            sender.sendMessage("You do not have permission to do that.");
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage("Usage: /itemname set <name|lore> <text>");
            return true;
        }
        String sub = args[0].toLowerCase();
        if (!sub.equals("set")) {
            sender.sendMessage("Unknown subcommand. Use set.");
            return true;
        }
        String target = args[1].toLowerCase();
        if (!(target.equals("name") || target.equals("lore"))) {
            sender.sendMessage("Second argument must be 'name' or 'lore'.");
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        Player p = (Player) sender;
        // Build the text from remaining args
        StringBuilder sb = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (i > 2) sb.append(' ');
            sb.append(args[i]);
        }
        String text = sb.toString();
        // Translate color codes: support hex (#RRGGBB or &#RRGGBB) and legacy & codes
        String colored = formatColors(text);

        if (target.equals("name")) {
            if (p.getInventory().getItemInMainHand() == null) {
                sender.sendMessage("You must hold an item to set its name.");
                return true;
            }
            org.bukkit.inventory.ItemStack is = p.getInventory().getItemInMainHand();
            org.bukkit.inventory.meta.ItemMeta im = is.getItemMeta();
            if (im == null) im = org.bukkit.Bukkit.getItemFactory().getItemMeta(is.getType());
            im.setDisplayName(colored);
            is.setItemMeta(im);
            sender.sendMessage("Set item name.");
            return true;
        } else {
            // lore: set as single-line lore (append is not implemented)
            if (p.getInventory().getItemInMainHand() == null) {
                sender.sendMessage("You must hold an item to set its lore.");
                return true;
            }
            org.bukkit.inventory.ItemStack is = p.getInventory().getItemInMainHand();
            org.bukkit.inventory.meta.ItemMeta im = is.getItemMeta();
            if (im == null) im = org.bukkit.Bukkit.getItemFactory().getItemMeta(is.getType());
            List<String> lore = new ArrayList<>();
            lore.add(colored);
            im.setLore(lore);
            is.setItemMeta(im);
            sender.sendMessage("Set item lore.");
            return true;
        }
    }

    private String formatColors(String input) {
        if (input == null) return "";
        // Replace hex patterns like &#RRGGBB or #RRGGBB with the corresponding ChatColor string
        Pattern p = Pattern.compile("(?i)(?:&?#)([0-9a-f]{6})");
        Matcher m = p.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String hex = m.group(1);
            String repl;
            try {
                repl = ChatColor.of("#" + hex).toString();
            } catch (Throwable t) {
                repl = "";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        m.appendTail(sb);
        // Now translate legacy & color codes
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', sb.toString());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("set");
        }
        if (args.length == 2) {
            return Arrays.asList("name", "lore");
        }
        return Collections.emptyList();
    }
}
