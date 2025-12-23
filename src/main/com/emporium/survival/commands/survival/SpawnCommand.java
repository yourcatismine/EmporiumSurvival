package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SpawnCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    public static final String GUI_TITLE = org.bukkit.ChatColor.translateAlternateColorCodes('&', "&fᴄʟɪᴄᴋ ᴛʜᴇ ꜰʀᴀᴍᴇ ᴛᴏ ᴛᴇʟᴇᴘᴏʀᴛ");

    public SpawnCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length >= 1) {
            String key = args[0];
            // numeric index (1-based)
            try {
                int idx = Integer.parseInt(key);
                java.util.List<String> names = new java.util.ArrayList<>();
                if (plugin.getSpawnManager() != null) {
                    try { names.addAll(plugin.getSpawnManager().listSpawns()); } catch (Throwable ignored) {}
                }
                if (names.isEmpty()) {
                    p.sendMessage(ChatColor.RED + "No spawns have been set.");
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                    return true;
                }
                if (idx < 1 || idx > names.size()) {
                    p.sendMessage(ChatColor.GRAY + "Spawn " + idx + " not found.");
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                    return true;
                }
                String spawnName = names.get(idx - 1);
                org.bukkit.Location tgt = null;
                if (plugin.getSpawnManager() != null) {
                    try { tgt = plugin.getSpawnManager().getSpawn(spawnName); } catch (Throwable ignored) {}
                }
                if (tgt != null) {
                    // start countdown instead of immediate teleport
                    if (plugin.getTeleportManager() != null) {
                        try { p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f); } catch (Throwable ignored) {}
                        plugin.getTeleportManager().startCountdown(p, tgt, 5, String.valueOf(idx));
                    } else {
                        p.teleport(tgt);
                        try { p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f); } catch (Throwable ignored) {}
                        String complete = ChatColor.GRAY + "You were teleport to spawn " + idx;
                        try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(complete)); } catch (Throwable ignored) {}
                    }
                } else {
                    p.sendMessage(ChatColor.GRAY + "Spawn " + idx + " not found.");
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                }
                return true;
            } catch (NumberFormatException ex) {
                // treat as name
                if (plugin.getSpawnManager() != null) {
                    org.bukkit.Location tgt = plugin.getSpawnManager().getSpawn(key);
                    if (tgt != null) {
                        if (plugin.getTeleportManager() != null) {
                            try { p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f); } catch (Throwable ignored) {}
                            plugin.getTeleportManager().startCountdown(p, tgt, 5, key);
                        } else {
                            p.teleport(tgt);
                            try { p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f); } catch (Throwable ignored) {}
                            String complete = ChatColor.GRAY + "You were teleport to spawn " + key;
                            try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(complete)); } catch (Throwable ignored) {}
                        }
                        return true;
                    }
                }
                p.sendMessage(ChatColor.GRAY + "Spawn " + key + " not found.");
                try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                return true;
            }
        }

        // open GUI (large full of slots) and populate with configured spawns
        List<String> names = new ArrayList<>();
        if (plugin.getSpawnManager() != null) {
            try { names.addAll(plugin.getSpawnManager().listSpawns()); } catch (Throwable ignored) {}
        }
        int size = 54;
        Inventory gui = Bukkit.createInventory(null, size, GUI_TITLE);

        // place configured spawn items starting at slot 0 (leave other slots empty)
        for (int i = 0; i < names.size() && i < size; i++) {
            String spawnName = names.get(i);
            ItemStack spawnItem = new ItemStack(Material.GLOW_ITEM_FRAME);
            ItemMeta im = spawnItem.getItemMeta();
            if (im != null) {
                String display = ChatColor.translateAlternateColorCodes('&', "&aѕᴘᴀᴡɴ " + (i+1));
                im.setDisplayName(display);
                List<String> lore = new ArrayList<>();
                org.bukkit.Location loc = null;
                try { loc = plugin.getSpawnManager().getSpawn(spawnName); } catch (Throwable ignored) {}
                int onlineInWorld = (loc != null && loc.getWorld() != null) ? loc.getWorld().getPlayers().size() : p.getWorld().getPlayers().size();
                int max = Bukkit.getMaxPlayers();
                String loreLine = ChatColor.translateAlternateColorCodes('&', "&fᴛᴏᴛᴀʟ ᴘʟᴀʏᴇʀs : &a" + onlineInWorld + "/" + max);
                lore.add(loreLine);
                im.setLore(lore);
                im.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                spawnItem.setItemMeta(im);
            }
            gui.setItem(i, spawnItem);
        }

        p.openInventory(gui);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String cur = args[0].toLowerCase();
            List<String> out = new ArrayList<>();
            List<String> names = new ArrayList<>();
            try {
                if (plugin.getSpawnManager() != null) names.addAll(plugin.getSpawnManager().listSpawns());
            } catch (Throwable ignored) {}
            // numeric suggestions 1..N where N is saved spawn count
            for (int i = 1; i <= names.size(); i++) out.add(String.valueOf(i));
            List<String> res = new ArrayList<>();
            for (String s : out) if (s.toLowerCase().startsWith(cur)) res.add(s);
            return res;
        }
        return Collections.emptyList();
    }
}
