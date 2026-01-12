package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.file.YamlConfiguration;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

public class SellHistoryCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private final String GUI_PREFIX = ChatColor.translateAlternateColorCodes('&', "&8ѕᴇʟʟ ʜɪѕᴛᴏʀʏ (page ");
    private final String GUI_SUFFIX = ")";
    private final int PAGE_SIZE = 45; // top 5 rows

    // per-player sort mode: true = by name, false = by amount (desc)
    private final Map<UUID, Boolean> sortByName = new HashMap<>();

    public SellHistoryCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        openSellHistory(p, 1);
        return true;
    }

    private static class AggEntry {
        Material mat;
        long amount;
        double total;
    }

    private void openSellHistory(Player p, int page) {
        UUID uid = p.getUniqueId();
        List<AggEntry> entries = loadAggregatedHistory(uid);
        boolean byName = sortByName.getOrDefault(uid, false);
        if (byName) {
            entries.sort(Comparator.comparing(e -> e.mat.name()));
        } else {
            entries.sort(Comparator.comparingLong((AggEntry e) -> e.amount).reversed());
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / PAGE_SIZE));
        page = Math.max(1, Math.min(page, totalPages));

        String title = ChatColor.translateAlternateColorCodes('&', "&8ѕᴇʟʟ ʜɪѕᴛᴏʀʏ (page " + page + ")");
        Inventory gui = Bukkit.createInventory(null, 54, title);

        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(entries.size(), start + PAGE_SIZE);
        int slot = 0;
        for (int i = start; i < end; i++) {
            AggEntry ae = entries.get(i);
            // Always display a single item icon regardless of total amount sold
            ItemStack is = new ItemStack(ae.mat, 1);
            ItemMeta im = is.getItemMeta();
            im.setDisplayName(ChatColor.WHITE + capitalize(ae.mat.name()));
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.WHITE + "Total price: " + ChatColor.GREEN + formatCurrencyCompact(ae.total));
            // Show total amount in white (no green)
            lore.add(ChatColor.WHITE + "Total amount: " + ChatColor.WHITE + formatNumberCompact(ae.amount));
            im.setLore(lore);
            is.setItemMeta(im);
            gui.setItem(slot++, is);
        }

        // Bottom controls
        // Only show previous arrow when page > 1
        if (page > 1) {
            ItemStack prev = new ItemStack(Material.ARROW);
            ItemMeta pm = prev.getItemMeta();
            pm.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aʙᴀᴄᴋ"));
            pm.setLore(Collections
                    .singletonList(ChatColor.translateAlternateColorCodes('&', "&fClick to go to the previous page")));
            prev.setItemMeta(pm);
            gui.setItem(45, prev);
        }

        ItemStack anvil = new ItemStack(Material.ANVIL);
        ItemMeta am = anvil.getItemMeta();
        am.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aѕᴇʟʟ ʜɪsᴛᴏʀʏ"));
        String modeText = byName ? "By name" : "Amount";
        am.setLore(Arrays.asList(ChatColor.translateAlternateColorCodes('&', "&fClick to sort"),
                ChatColor.translateAlternateColorCodes('&', "&f(" + modeText + ")")));
        anvil.setItemMeta(am);
        gui.setItem(49, anvil);

        ItemStack next = new ItemStack(Material.ARROW);
        ItemMeta nm = next.getItemMeta();
        nm.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aɴᴇхᴛ"));
        nm.setLore(Collections
                .singletonList(ChatColor.translateAlternateColorCodes('&', "&fClick to go to the next page")));
        next.setItemMeta(nm);
        gui.setItem(53, next);

        p.openInventory(gui);
    }

    private List<AggEntry> loadAggregatedHistory(UUID uid) {
        List<AggEntry> out = new ArrayList<>();
        try {
            File histDir = new File(plugin.getDataFolder(), "economy/sell/history");
            if (!histDir.exists())
                return out;
            File f = new File(histDir, uid.toString() + "-history.db");
            if (!f.exists())
                return out;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<?> list = cfg.getMapList("history");
            Map<Material, AggEntry> agg = new HashMap<>();
            for (Object o : list) {
                if (!(o instanceof Map))
                    continue;
                Map<?, ?> m = (Map<?, ?>) o;
                Object itemO = m.get("item");
                Object amountO = m.get("amount");
                Object totalO = m.get("total");
                if (itemO == null)
                    continue;
                String name = itemO.toString();
                try {
                    Material mat = Material.valueOf(name);
                    long amount = 0;
                    double total = 0.0;
                    try {
                        amount = Long.parseLong(amountO.toString());
                    } catch (Throwable ignored) {
                    }
                    try {
                        total = Double.parseDouble(totalO.toString());
                    } catch (Throwable ignored) {
                    }
                    AggEntry e = agg.get(mat);
                    if (e == null) {
                        e = new AggEntry();
                        e.mat = mat;
                        e.amount = amount;
                        e.total = total;
                        agg.put(mat, e);
                    } else {
                        e.amount += amount;
                        e.total += total;
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            out.addAll(agg.values());
        } catch (Throwable ignored) {
        }
        return out;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView() == null || event.getView().getTitle() == null)
            return;
        String stripped = ChatColor.stripColor(event.getView().getTitle());
        if (!stripped.toLowerCase().startsWith("ѕᴇʟʟ ʜɪѕᴛᴏʀʏ"))
            return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) event.getWhoClicked();
        String title = ChatColor.stripColor(event.getView().getTitle());
        int page = 1;
        try {
            int a = title.indexOf("(page ");
            if (a >= 0) {
                String sub = title.substring(a + 6).trim();
                if (sub.endsWith(")"))
                    sub = sub.substring(0, sub.length() - 1);
                page = Integer.parseInt(sub);
            }
        } catch (Throwable ignored) {
        }

        int slot = event.getRawSlot();

        // If player clicked inside item area, play tripwire click
        if (slot >= 0 && slot < PAGE_SIZE) {
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
            return; // clicking items does not perform other actions
        }

        // prev
        if (slot == 45) {
            if (page > 1) {
                p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
                openSellHistory(p, Math.max(1, page - 1));
            }
            return;
        }
        // next
        if (slot == 53) {
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
            openSellHistory(p, page + 1);
            return;
        }
        // sort toggle
        if (slot == 49) {
            UUID uid = p.getUniqueId();
            boolean next = !sortByName.getOrDefault(uid, false);
            sortByName.put(uid, next);
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
            openSellHistory(p, 1);
            return;
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        // no-op (keeps GUI behaviour simple)
    }

    private String capitalize(String s) {
        s = s.replace('_', ' ').toLowerCase();
        if (s.length() == 0)
            return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String formatCurrencyCompact(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v))
            return "$0";
        String sign = v < 0 ? "-" : "";
        v = Math.abs(v);
        if (v >= 1_000_000_000)
            return sign + String.format("$%.2fB", v / 1_000_000_000.0);
        if (v >= 1_000_000)
            return sign + String.format("$%.2fM", v / 1_000_000.0);
        if (v >= 1_000)
            return sign + String.format("$%.2fK", v / 1_000.0);
        return sign + String.format("$%.2f", v);
    }

    private String formatNumberCompact(long n) {
        long v = Math.abs(n);
        String sign = n < 0 ? "-" : "";
        if (v >= 1_000_000_000)
            return sign + String.format("%.2fB", v / 1_000_000_000.0);
        if (v >= 1_000_000)
            return sign + String.format("%.2fM", v / 1_000_000.0);
        if (v >= 1_000)
            return sign + String.format("%.2fK", v / 1_000.0);
        return sign + Long.toString(v);
    }

    public static double getTotalSold(UUID uid) {
        double total = 0.0;
        try {
            File dataFolder = new File("plugins/EmporiumSurvival"); // Fallback if no instance
            org.bukkit.plugin.Plugin p = Bukkit.getPluginManager().getPlugin("EmporiumSurvival");
            if (p != null)
                dataFolder = p.getDataFolder();

            File f = new File(dataFolder, "economy/sell/history/" + uid.toString() + "-history.db");
            if (!f.exists())
                return 0.0;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<?> list = cfg.getMapList("history");
            for (Object o : list) {
                if (!(o instanceof Map))
                    continue;
                Map<?, ?> m = (Map<?, ?>) o;
                Object totalO = m.get("total");
                if (totalO != null) {
                    try {
                        total += Double.parseDouble(totalO.toString());
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return total;
    }
}
