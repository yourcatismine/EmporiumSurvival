package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class AdventCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public AdventCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        Player player = (Player) sender;
        // Load advent-specific config from plugin data folder (advent/config.yml). If
        // missing, populate from main config's advent section.
        java.io.File advFolder = new java.io.File(plugin.getDataFolder(), "advent");
        if (!advFolder.exists())
            advFolder.mkdirs();
        java.io.File advFile = new java.io.File(advFolder, "config.yml");
        org.bukkit.configuration.file.FileConfiguration cfg;
        if (!advFile.exists()) {
            // copy default resource from jar (src/main/resources/advent/config.yml) into
            // plugin data folder
            try {
                plugin.saveResource("advent/config.yml", false);
            } catch (Throwable ignored) {
                // fallback: create from main config advent section
                cfg = new org.bukkit.configuration.file.YamlConfiguration();
                try {
                    if (plugin.getConfig().isConfigurationSection("advent")) {
                        org.bukkit.configuration.ConfigurationSection sec = plugin.getConfig()
                                .getConfigurationSection("advent");
                        for (String k : sec.getKeys(true))
                            cfg.set(k, sec.get(k));
                    }
                    cfg.save(advFile);
                } catch (Throwable ignored2) {
                }
            }
        }
        cfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(advFile);

        // Check if advent calendar is enabled
        if (!cfg.getBoolean("enabled", true)) {
            player.sendMessage(ChatColor.RED + "The advent calendar is currently disabled.");
            return true;
        }

        // Admin GUI
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
            if (!player.hasPermission("emporium.admin.advent")) {
                player.sendMessage(ChatColor.RED + "You do not have permission to use this.");
                return true;
            }

            String adminTitle = cfg.getString("admin-title", "&fAdvent - Admin");
            Inventory inv = Bukkit.createInventory(null, 54, ChatColor.translateAlternateColorCodes('&', adminTitle));

            Material filler = Material.matchMaterial(cfg.getString("filler-material", "BLACK_STAINED_GLASS_PANE"));
            if (filler == null)
                filler = Material.BLACK_STAINED_GLASS_PANE;

            ItemStack fillerItem = new ItemStack(filler);

            // Place filler everywhere except editable chest slots and save slot (53)
            int[][] ranges = { { 10, 16 }, { 19, 25 }, { 28, 34 } };
            boolean[] editable = new boolean[54];
            for (int[] r : ranges)
                for (int s = r[0]; s <= r[1]; s++)
                    if (s >= 0 && s < 54)
                        editable[s] = true;

            for (int i = 0; i < 54; i++) {
                if (!editable[i] && i != 53)
                    inv.setItem(i, fillerItem);
            }

            // If saved advent file exists, prefill the chest slots with configured items
            java.io.File dataFile = new java.io.File(plugin.getDataFolder(), "advent/rewards.yml");
            if (dataFile.exists()) {
                try {
                    org.bukkit.configuration.file.FileConfiguration adv = org.bukkit.configuration.file.YamlConfiguration
                            .loadConfiguration(dataFile);
                    if (adv.isConfigurationSection("items")) {
                        for (String key : adv.getConfigurationSection("items").getKeys(false)) {
                            int slot;
                            try {
                                slot = Integer.parseInt(key);
                            } catch (NumberFormatException ex) {
                                continue;
                            }
                            if (slot < 0 || slot >= inv.getSize())
                                continue;
                            String base = "items." + key + ".";

                            // Prefer serialized ItemStack (preserves enchants, custom items, meta)
                            ItemStack is = adv.getItemStack(base + "item");
                            if (is == null) {
                                String matName = adv.getString(base + "material", "STONE");
                                Material mat = Material.matchMaterial(matName);
                                if (mat == null)
                                    mat = Material.STONE;
                                is = new ItemStack(mat);
                                org.bukkit.inventory.meta.ItemMeta im = is.getItemMeta();
                                if (im != null) {
                                    String name = adv.getString(base + "name", null);
                                    if (name != null)
                                        im.setDisplayName(org.bukkit.ChatColor.translateAlternateColorCodes('&', name));
                                    java.util.List<String> lore = adv.getStringList(base + "lore");
                                    if (lore != null && !lore.isEmpty()) {
                                        java.util.List<String> colored = new java.util.ArrayList<>();
                                        for (String s : lore)
                                            colored.add(org.bukkit.ChatColor.translateAlternateColorCodes('&', s));
                                        im.setLore(colored);
                                    }
                                    is.setItemMeta(im);
                                }
                            }
                            inv.setItem(slot, is);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }

            // Save button at slot 53
            ItemStack save = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
            org.bukkit.inventory.meta.ItemMeta sm = save.getItemMeta();
            if (sm != null) {
                sm.setDisplayName(
                        ChatColor.translateAlternateColorCodes('&', cfg.getString("save-slot-name", "&aSave Advent")));
                save.setItemMeta(sm);
            }
            inv.setItem(53, save);

            player.openInventory(inv);
            return true;
        }

        // Player GUI (read-only) - show per-slot state based on player progress
        String title = cfg.getString("title", "&fAdvent");
        Inventory inv = Bukkit.createInventory(null, 54, ChatColor.translateAlternateColorCodes('&', title));

        // Prepare sequence of chest slots
        List<Integer> seqSlots = new ArrayList<>();
        for (int i = 10; i <= 16; i++)
            seqSlots.add(i);
        for (int i = 19; i <= 25; i++)
            seqSlots.add(i);
        for (int i = 28; i <= 34; i++)
            seqSlots.add(i);

        // Load player progress from single advent/players.yml
        java.io.File advFolderPlayers = new java.io.File(plugin.getDataFolder(), "advent");
        if (!advFolderPlayers.exists())
            advFolderPlayers.mkdirs();
        java.io.File playersFile = new java.io.File(advFolderPlayers, "players.yml");
        org.bukkit.configuration.file.FileConfiguration pconf = org.bukkit.configuration.file.YamlConfiguration
                .loadConfiguration(playersFile);
        String pbase = "players." + player.getUniqueId().toString() + ".";
        int lastClaimed = pconf.getInt(pbase + "lastClaimedIndex", -1);
        long lastClaimTime = pconf.getLong(pbase + "lastClaimTime", 0L);

        long cooldownMs = cfg.getLong("cooldown-hours", 24L) * 3600L * 1000L;
        long now = System.currentTimeMillis();

        // Build chest items depending on state
        for (int idx = 0; idx < seqSlots.size(); idx++) {
            int slot = seqSlots.get(idx);

            // Default chest visual (base)
            ItemStack chestItem = new ItemStack(Material.CHEST);
            ItemMeta chestMeta = chestItem.getItemMeta();
            if (chestMeta != null) {
                chestMeta.setDisplayName(
                        ChatColor.translateAlternateColorCodes('&', cfg.getString("chest.name", "&6Advent Chest")));
                java.util.List<String> lore = new ArrayList<>();

                if (idx <= lastClaimed) {
                    // Already claimed
                    for (String s : cfg.getStringList("messages.already-claimed.lore"))
                        lore.add(ChatColor.translateAlternateColorCodes('&', s));
                } else if (idx == lastClaimed + 1) {
                    // Next to claim: may be countdown or available
                    if (lastClaimed == -1 || now >= lastClaimTime + cooldownMs) {
                        for (String s : cfg.getStringList("messages.to-claim.lore"))
                            lore.add(ChatColor.translateAlternateColorCodes('&', s));
                    } else {
                        long remaining = (lastClaimTime + cooldownMs) - now;
                        long hours = remaining / (3600L * 1000L);
                        long minutes = (remaining % (3600L * 1000L)) / (60L * 1000L);
                        String line = cfg.getString("messages.countdown-next.lore-prefix",
                                "&7{hours} hours {minutes} minutes...");
                        line = line.replace("{hours}", String.valueOf(hours)).replace("{minutes}",
                                String.valueOf(minutes));
                        lore.add(ChatColor.translateAlternateColorCodes('&', line));
                    }
                } else {
                    // Not available (previous chest not claimed)
                    for (String s : cfg.getStringList("messages.not-available.lore"))
                        lore.add(ChatColor.translateAlternateColorCodes('&', s));
                }

                chestMeta.setLore(lore);
                chestItem.setItemMeta(chestMeta);
            }
            if (slot >= 0 && slot < inv.getSize())
                inv.setItem(slot, chestItem);
        }

        // Book at slot 40
        String bookName = cfg.getString("book.name", "&aAdvent Book");
        List<String> rawBookLore = cfg.getStringList("book.lore");
        List<String> bookLore = new ArrayList<>();
        for (String s : rawBookLore)
            bookLore.add(ChatColor.translateAlternateColorCodes('&', s));

        ItemStack bookItem = new ItemStack(Material.BOOK);
        ItemMeta bookMeta = bookItem.getItemMeta();
        if (bookMeta != null) {
            bookMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', bookName));
            if (!bookLore.isEmpty())
                bookMeta.setLore(bookLore);
            bookItem.setItemMeta(bookMeta);
        }
        if (40 >= 0 && 40 < inv.getSize())
            inv.setItem(40, bookItem);

        player.openInventory(inv);
        return true;
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (args.length == 1) {
            if (sender.hasPermission("emporium.admin.advent"))
                out.add("admin");
        }
        return out;
    }
}
