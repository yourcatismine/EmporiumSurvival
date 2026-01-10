package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.commands.survival.economy.SellHistoryCommand;
import com.emporium.survival.manager.PlayerData;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class StatsCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private static final List<Material> BLOCK_MATERIALS = new ArrayList<>();

    static {
        for (Material m : Material.values()) {
            if (m.isBlock()) {
                BLOCK_MATERIALS.add(m);
            }
        }
    }

    public StatsCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        org.bukkit.OfflinePlayer target = player;
        if (args.length > 0) {
            String targetName = args[0];
            org.bukkit.OfflinePlayer check = Bukkit.getPlayer(targetName);
            if (check == null) {
                check = Bukkit.getOfflinePlayer(targetName);
            }
            if (check == null || (!check.hasPlayedBefore() && !check.isOnline())) {
                String errorMsg = ChatColor.translateAlternateColorCodes('&', "&cThat user does not exist.");
                player.sendMessage(errorMsg);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                try {
                    player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(errorMsg));
                } catch (Throwable ignored) {
                }
                return true;
            }
            target = check;
        }

        openStatsGUI(player, target);
        return true;
    }

    private void openStatsGUI(Player viewer, org.bukkit.OfflinePlayer target) {
        String name = target.getName();
        if (name == null)
            name = "Unknown";
        String gamertag = toSmallCaps(name.toUpperCase());
        String title = ChatColor.translateAlternateColorCodes('&', "&8" + gamertag + " ѕᴛᴀᴛѕ");
        Inventory gui = Bukkit.createInventory(null, 36, title);

        // Slot 10: Money (Emerald)
        double bal = 0;
        try {
            Economy econ = plugin.getServer().getServicesManager().getRegistration(Economy.class).getProvider();
            if (econ != null)
                bal = econ.getBalance(target);
        } catch (Throwable ignored) {
        }
        gui.setItem(10, createItem(Material.EMERALD, "&aᴍᴏɴᴇʏ", "&7" + abbreviate(bal)));

        // Fetch PlayerData once
        PlayerData pd = plugin.getPlayerDataManager().get(target.getUniqueId());

        // Slot 11: Shards (Amethyst Shard)
        double shards = (pd != null) ? pd.getShards() : 0;
        gui.setItem(11, createItem(Material.AMETHYST_SHARD, "&aѕʜᴀʀᴅѕ", "&7" + abbreviate(shards)));

        // Slot 12: Kills (Diamond Sword)
        int kills = 0;
        try {
            kills = target.getStatistic(Statistic.PLAYER_KILLS);
        } catch (Throwable ignored) {
        }
        gui.setItem(12, createItem(Material.DIAMOND_SWORD, "&aᴋɪʟʟѕ", "&7" + kills));

        // Slot 13: Deaths (Skeleton Skull)
        int deaths = 0;
        try {
            deaths = target.getStatistic(Statistic.DEATHS);
        } catch (Throwable ignored) {
        }
        gui.setItem(13, createItem(Material.SKELETON_SKULL, "&aᴅᴇᴀᴛʜѕ", "&7" + deaths));

        // Slot 14: Playtime (Clock)
        long ticks = 0;
        try {
            ticks = target.getStatistic(Statistic.PLAY_ONE_MINUTE);
        } catch (Throwable ignored) {
        }
        gui.setItem(14, createItem(Material.CLOCK, "&aᴘʟᴀʏᴛɪᴍᴇ", "&7" + formatPlaytime(ticks)));

        // Slot 15: Blocks Placed (Stone)
        int placed = 0;
        for (Material m : BLOCK_MATERIALS) {
            try {
                placed += target.getStatistic(Statistic.USE_ITEM, m);
            } catch (Throwable ignored) {
            }
        }
        gui.setItem(15, createItem(Material.STONE, "&aʙʟᴏᴄᴋѕ ᴘʟᴀᴄᴇᴅ", "&7" + abbreviate(placed)));

        // Slot 16: Blocks Broken (Cobblestone)
        int broken = 0;
        for (Material m : BLOCK_MATERIALS) {
            try {
                broken += target.getStatistic(Statistic.MINE_BLOCK, m);
            } catch (Throwable ignored) {
            }
        }
        gui.setItem(16, createItem(Material.COBBLESTONE, "&aʙʟᴏᴄᴋѕ ʙʀᴏᴋᴇɴ", "&7" + abbreviate(broken)));

        // Slot 19: Mobs Killed (Zombie Head)
        int mobs = 0;
        try {
            mobs = target.getStatistic(Statistic.MOB_KILLS);
        } catch (Throwable ignored) {
        }
        gui.setItem(19, createItem(Material.ZOMBIE_HEAD, "&aᴍᴏʙѕ ᴋɪʟʟᴇᴅ", "&7" + abbreviate(mobs)));

        // Slot 20: Money Spent (Gold Nugget)
        double spent = (pd != null) ? pd.getShopSpent() : 0;
        gui.setItem(20, createItem(Material.GOLD_NUGGET, "&aᴍᴏɴᴇʏ ѕᴘᴇɴᴛ ᴏɴ ѕʜᴏᴘ", "&7" + abbreviate(spent)));

        // Slot 21: Money Made (Iron Nugget)
        double made = SellHistoryCommand.getTotalSold(target.getUniqueId());
        gui.setItem(21, createItem(Material.IRON_NUGGET, "&aᴍᴏɴᴇʏ ᴍᴀᴅᴇ ᴏɴ /ѕᴇʟʟ", "&7" + abbreviate(made)));

        viewer.openInventory(gui);
    }

    private ItemStack createItem(Material mat, String name, String lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (lore != null && !lore.isEmpty()) {
                meta.setLore(Collections.singletonList(ChatColor.translateAlternateColorCodes('&', lore)));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTitle().contains("ѕᴛᴀᴛѕ")) { // loose match to catch custom tag
            e.setCancelled(true);
            // Only play sound if clicking inside the Stats GUI (top inventory)
            if (e.getClickedInventory() == e.getView().getTopInventory()) {
                if (e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
                    if (e.getWhoClicked() instanceof Player p) {
                        p.playSound(p.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
                    }
                }
            }
        }
    }

    private String formatPlaytime(long ticks) {
        long seconds = ticks / 20;
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long sec = seconds % 60;

        if (days > 0) {
            return days + "d " + hours + "h";
        } else if (hours > 0) {
            return hours + "h " + minutes + "m";
        } else {
            return minutes + "m " + sec + "s";
        }
    }

    private String abbreviate(double val) {
        if (val < 1000) {
            java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
            return df.format(val);
        }
        String[] suffix = new String[] { "K", "M", "B", "T" };
        int idx = -1;
        while (val >= 1000 && idx < suffix.length - 1) {
            val /= 1000.0;
            idx++;
        }
        java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
        return df.format(val) + suffix[idx];
    }

    private String toSmallCaps(String input) {
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            switch (c) {
                case 'A' -> sb.append("ᴀ");
                case 'B' -> sb.append("ʙ");
                case 'C' -> sb.append("ᴄ");
                case 'D' -> sb.append("ᴅ");
                case 'E' -> sb.append("ᴇ");
                case 'F' -> sb.append("ꜰ");
                case 'G' -> sb.append("ɢ");
                case 'H' -> sb.append("ʜ");
                case 'I' -> sb.append("ɪ");
                case 'J' -> sb.append("ᴊ");
                case 'K' -> sb.append("ᴋ");
                case 'L' -> sb.append("ʟ");
                case 'M' -> sb.append("ᴍ");
                case 'N' -> sb.append("ɴ");
                case 'O' -> sb.append("ᴏ");
                case 'P' -> sb.append("ᴘ");
                case 'Q' -> sb.append("ǫ");
                case 'R' -> sb.append("ʀ");
                case 'S' -> sb.append("ѕ");
                case 'T' -> sb.append("ᴛ");
                case 'U' -> sb.append("ᴜ");
                case 'V' -> sb.append("ᴠ");
                case 'W' -> sb.append("ᴡ");
                case 'X' -> sb.append("х"); // User requested 'х' for X
                case 'Y' -> sb.append("ʏ");
                case 'Z' -> sb.append("ᴢ");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
