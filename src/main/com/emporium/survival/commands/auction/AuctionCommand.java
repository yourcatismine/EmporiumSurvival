package com.emporium.survival.commands.auction;

import com.emporium.survival.manager.AuctionManager;
import com.emporium.survival.manager.AuctionItem;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.Sound;
import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionCommand implements CommandExecutor, Listener, TabCompleter {

    private final AuctionManager auctionManager;
    private final java.util.Map<java.util.UUID, SortType> sortPreferences = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, FilterType> filterPreferences = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, PendingSale> pendingSales = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, PendingPurchase> pendingPurchases = new java.util.HashMap<>();

    // FIX: Add navigation tracker to prevent auto-reopen logic when switching menus
    private final java.util.Set<java.util.UUID> isNavigating = java.util.Collections
            .synchronizedSet(new java.util.HashSet<>());

    // Track players who are in search mode
    private final java.util.Set<java.util.UUID> searchMode = java.util.Collections
            .synchronizedSet(new java.util.HashSet<>());

    // Store active search terms per-player so GUI actions preserve the search
    private final java.util.Map<java.util.UUID, String> activeSearches = java.util.Collections
            .synchronizedMap(new java.util.HashMap<>());
    // Store which GUI the player searched from: "auctions" or "transactions"
    private final java.util.Map<java.util.UUID, String> activeSearchContexts = java.util.Collections
            .synchronizedMap(new java.util.HashMap<>());

    // Track items by their UNIQUE ID, not by slot position
    private final ConcurrentHashMap<Inventory, List<Integer>> trackedInventoryIds = new ConcurrentHashMap<>();

    private static class PendingSale {
        public final ItemStack item;
        public final double price;

        public PendingSale(ItemStack item, double price) {
            this.item = item;
            this.price = price;
        }
    }

    private static class PendingPurchase {
        public final int auctionId;

        public PendingPurchase(int auctionId) {
            this.auctionId = auctionId;
        }
    }

    public AuctionCommand(AuctionManager auctionManager) {
        this.auctionManager = auctionManager;
        // Schedule a repeating task to update time-left lore in tracked inventories
        // every second
        try {
            org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
            if (pl != null) {
                if (pl instanceof com.emporium.survival.EmporiumSurvival) {
                    ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter().runTaskTimer(() -> {
                        try {
                            for (java.util.Map.Entry<Inventory, List<Integer>> e : trackedInventoryIds.entrySet()) {
                                Inventory inv = e.getKey();
                                List<Integer> ids = e.getValue();
                                if (inv == null || ids == null || inv.getViewers().isEmpty())
                                    continue;

                                for (int i = 0; i < ids.size(); i++) {
                                    try {
                                        if (i >= inv.getSize())
                                            break;

                                        Integer id = ids.get(i);
                                        if (id == null)
                                            continue;

                                        // Find the auction item by ID
                                        AuctionItem ai = findAuctionById(id);
                                        if (ai == null)
                                            continue;

                                        ItemStack disp = createDisplayItem(ai);
                                        try {
                                            boolean isYourItemsInv = false;
                                            for (org.bukkit.entity.HumanEntity he : inv.getViewers()) {
                                                try {
                                                    if (!(he instanceof Player))
                                                        continue;
                                                    String openTitle = null;
                                                    try {
                                                        openTitle = he.getOpenInventory().getTitle();
                                                    } catch (Exception ignored) {
                                                    }
                                                    if (openTitle != null && (openTitle.contains("ʏᴏᴜʀ ɪᴛᴇᴍѕ")
                                                            || openTitle.contains("Your Items"))) {
                                                        isYourItemsInv = true;
                                                        break;
                                                    }
                                                } catch (Exception ignored) {
                                                }
                                            }
                                            if (isYourItemsInv) {
                                                ItemMeta dm = disp.getItemMeta();
                                                java.util.List<String> lore = (dm != null && dm.hasLore())
                                                        ? new ArrayList<>(dm.getLore())
                                                        : new ArrayList<>();
                                                if (lore == null)
                                                    lore = new ArrayList<>();
                                                String hint = color("&7(click to cancel)");
                                                if (lore.isEmpty() || !lore.get(lore.size() - 1).equals(hint)) {
                                                    lore.add(hint);
                                                    if (dm != null) {
                                                        dm.setLore(lore);
                                                        disp.setItemMeta(dm);
                                                    }
                                                }
                                            }
                                        } catch (Exception ignored) {
                                        }

                                        ItemStack current = inv.getItem(i);
                                        if (current != null && current.getType() != Material.AIR) {
                                            inv.setItem(i, disp);
                                        }
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                            // Update live "ago" timers for transactions GUIs
                            for (java.util.Map.Entry<Inventory, List<Long>> e2 : trackedTransactionTimes.entrySet()) {
                                Inventory inv = e2.getKey();
                                List<Long> times = e2.getValue();
                                if (inv == null || times == null || inv.getViewers().isEmpty())
                                    continue;
                                long now = System.currentTimeMillis();
                                for (int i = 0; i < times.size(); i++) {
                                    try {
                                        if (i >= inv.getSize())
                                            break;
                                        ItemStack it = inv.getItem(i);
                                        if (it == null || it.getType() == Material.AIR)
                                            continue;
                                        ItemMeta im = it.getItemMeta();
                                        if (im == null)
                                            continue;
                                        java.util.List<String> lore = (im.hasLore() ? new ArrayList<>(im.getLore())
                                                : new ArrayList<>());
                                        if (lore == null)
                                            lore = new ArrayList<>();
                                        long then = times.get(i);
                                        long elapsed = Math.max(0L, now - then);
                                        String timeStr = formatDuration(elapsed) + " ago";
                                        if (!lore.isEmpty()) {
                                            // replace last line with live time
                                            if (lore.size() >= 1) {
                                                lore.set(lore.size() - 1, color("&a" + timeStr));
                                            } else {
                                                lore.add(color("&a" + timeStr));
                                            }
                                        } else {
                                            lore.add(color("&a" + timeStr));
                                        }
                                        im.setLore(lore);
                                        it.setItemMeta(im);
                                        inv.setItem(i, it);
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }, 20L, 20L);
                } else {
                    Bukkit.getScheduler().runTaskTimer(pl, () -> {
                        // Fallback logic
                        try {
                            for (java.util.Map.Entry<Inventory, List<Integer>> e : trackedInventoryIds.entrySet()) {
                                Inventory inv = e.getKey();
                                List<Integer> ids = e.getValue();
                                if (inv == null || ids == null || inv.getViewers().isEmpty())
                                    continue;

                                for (int i = 0; i < ids.size(); i++) {
                                    try {
                                        if (i >= inv.getSize())
                                            break;

                                        Integer id = ids.get(i);
                                        if (id == null)
                                            continue;

                                        AuctionItem ai = findAuctionById(id);
                                        if (ai == null)
                                            continue;

                                        ItemStack disp = createDisplayItem(ai);
                                        try {
                                            boolean isYourItemsInv = false;
                                            for (org.bukkit.entity.HumanEntity he : inv.getViewers()) {
                                                try {
                                                    if (!(he instanceof Player))
                                                        continue;
                                                    String openTitle = null;
                                                    try {
                                                        openTitle = he.getOpenInventory().getTitle();
                                                    } catch (Exception ignored) {
                                                    }
                                                    if (openTitle != null && (openTitle.contains("ʏᴏᴜʀ ɪᴛᴇᴍѕ")
                                                            || openTitle.contains("Your Items"))) {
                                                        isYourItemsInv = true;
                                                        break;
                                                    }
                                                } catch (Exception ignored) {
                                                }
                                            }
                                            if (isYourItemsInv) {
                                                ItemMeta dm = disp.getItemMeta();
                                                java.util.List<String> lore = (dm != null && dm.hasLore())
                                                        ? new ArrayList<>(dm.getLore())
                                                        : new ArrayList<>();
                                                if (lore == null)
                                                    lore = new ArrayList<>();
                                                String hint = color("&7(click to cancel)");
                                                if (lore.isEmpty() || !lore.get(lore.size() - 1).equals(hint)) {
                                                    lore.add(hint);
                                                    if (dm != null) {
                                                        dm.setLore(lore);
                                                        disp.setItemMeta(dm);
                                                    }
                                                }
                                            }
                                        } catch (Exception ignored) {
                                        }

                                        ItemStack current = inv.getItem(i);
                                        if (current != null && current.getType() != Material.AIR) {
                                            inv.setItem(i, disp);
                                        }
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                            // Update live "ago" timers for transactions GUIs
                            for (java.util.Map.Entry<Inventory, List<Long>> e2 : trackedTransactionTimes.entrySet()) {
                                Inventory inv = e2.getKey();
                                List<Long> times = e2.getValue();
                                if (inv == null || times == null || inv.getViewers().isEmpty())
                                    continue;
                                long now = System.currentTimeMillis();
                                for (int i = 0; i < times.size(); i++) {
                                    try {
                                        if (i >= inv.getSize())
                                            break;
                                        ItemStack it = inv.getItem(i);
                                        if (it == null || it.getType() == Material.AIR)
                                            continue;
                                        ItemMeta im = it.getItemMeta();
                                        if (im == null)
                                            continue;
                                        java.util.List<String> lore = (im.hasLore() ? new ArrayList<>(im.getLore())
                                                : new ArrayList<>());
                                        if (lore == null)
                                            lore = new ArrayList<>();
                                        long then = times.get(i);
                                        long elapsed = Math.max(0L, now - then);
                                        String timeStr = formatDuration(elapsed) + " ago";
                                        if (!lore.isEmpty()) {
                                            // replace last line with live time
                                            if (lore.size() >= 1) {
                                                lore.set(lore.size() - 1, color("&a" + timeStr));
                                            } else {
                                                lore.add(color("&a" + timeStr));
                                            }
                                        } else {
                                            lore.add(color("&a" + timeStr));
                                        }
                                        im.setLore(lore);
                                        it.setItemMeta(im);
                                        inv.setItem(i, it);
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }, 20L, 20L);
                }
                // Scheduled prune of expired transactions for all player files (hourly)
                // Scheduled prune of expired transactions for all player files (hourly)
                if (pl instanceof com.emporium.survival.EmporiumSurvival) {
                    ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter().runTaskTimer(() -> {
                        try {
                            long expiration = 0L;
                            try {
                                expiration = auctionManager.getExpirationMillis();
                            } catch (Exception ignored) {
                            }
                            java.io.File dir = new java.io.File(pl.getDataFolder(), "economy/auction/transactions");
                            if (dir.exists() && dir.isDirectory()) {
                                java.io.File[] files = dir.listFiles((d, name) -> name.toLowerCase().endsWith(".db"));
                                if (files != null) {
                                    for (java.io.File f : files) {
                                        try {
                                            String name = f.getName();
                                            if (!name.toLowerCase().endsWith(".db"))
                                                continue;
                                            String uuidStr = name.substring(0, name.length() - 3);
                                            try {
                                                java.util.UUID u = java.util.UUID.fromString(uuidStr);
                                                TransactionsDB.loadAndPruneTransactions(pl, u, expiration);
                                            } catch (Exception ignored) {
                                            }
                                        } catch (Exception ignored) {
                                        }
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }, 20L, 72000L);
                } else {
                    Bukkit.getScheduler().runTaskTimer(pl, () -> {
                        try {
                            long expiration = 0L;
                            try {
                                expiration = auctionManager.getExpirationMillis();
                            } catch (Exception ignored) {
                            }
                            java.io.File dir = new java.io.File(pl.getDataFolder(), "economy/auction/transactions");
                            if (dir.exists() && dir.isDirectory()) {
                                java.io.File[] files = dir.listFiles((d, name) -> name.toLowerCase().endsWith(".db"));
                                if (files != null) {
                                    for (java.io.File f : files) {
                                        try {
                                            String name = f.getName();
                                            if (!name.toLowerCase().endsWith(".db"))
                                                continue;
                                            String uuidStr = name.substring(0, name.length() - 3);
                                            try {
                                                java.util.UUID u = java.util.UUID.fromString(uuidStr);
                                                TransactionsDB.loadAndPruneTransactions(pl, u, expiration);
                                            } catch (Exception ignored) {
                                            }
                                        } catch (Exception ignored) {
                                        }
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }, 20L, 72000L);
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        try {
            if (args == null)
                return java.util.Collections.emptyList();
            if (args.length == 1) {
                String a = args[0] == null ? "" : args[0];
                if (a.isBlank())
                    return java.util.Arrays.asList("<search>");
            }
        } catch (Exception ignored) {
        }
        return java.util.Collections.emptyList();
    }

    // Track transactions inventories: store epoch times for each displayed slot
    private final ConcurrentHashMap<Inventory, List<Long>> trackedTransactionTimes = new ConcurrentHashMap<>();

    private enum SortType {
        HIGHEST_PRICE, LOWEST_PRICE, LAST_LISTED, RECENTLY_LISTED
    }

    private enum FilterType {
        ALL("All"), BLOCKS("Blocks"), TOOLS("Tools"), FOOD("Food"), COMBAT("Combat"),
        POTIONS("Potions"), BOOKS("Books"), INGREDIENTS("Ingredients"), UTILITIES("Utilities");

        private final String display;

        FilterType(String display) {
            this.display = display;
        }

        public String getDisplay() {
            return display;
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        try {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Only players can use this command.");
                return true;
            }

            if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                handleSell(player, args[1]);
                return true;
            }

            // Support: /auction <search>
            if (args.length >= 1) {
                // join all args as the search term
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < args.length; i++) {
                    if (i > 0)
                        sb.append(' ');
                    sb.append(args[i]);
                }
                String searchTerm = sb.toString().trim();
                if (!searchTerm.isEmpty()) {
                    try {
                        activeSearches.put(player.getUniqueId(), searchTerm);
                    } catch (Exception ignored) {
                    }
                    try {
                        activeSearchContexts.put(player.getUniqueId(), "auctions");
                    } catch (Exception ignored) {
                    }
                    openAuctionGUI(player, 1, searchTerm);
                    return true;
                }
            }

            openAuctionGUI(player, 1);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return true;
        }
    }

    private void handleSell(Player player, String priceStr) {
        ItemStack item = player.getInventory().getItemInMainHand();

        if (item == null || item.getType() == Material.AIR) {
            return;
        }
        double price;
        try {
            price = parsePrice(priceStr);
            if (price <= 0)
                throw new NumberFormatException();
        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Invalid price. Usage: /auction sell <price> (e.g. 1k, 1m)");
            return;
        }

        try {
            if (auctionManager.isIgnoredMaterial(item.getType())) {
                player.sendMessage(ChatColor.RED + "You cannot sell that item on the auction.");
                return;
            }
        } catch (Exception ignored) {
        }

        ItemStack clone = item.clone();
        pendingSales.put(player.getUniqueId(), new PendingSale(clone, price));
        openConfirmListingGUI(player, clone, price);
    }

    public void openAuctionGUI(Player player, int page) {
        openAuctionGUI(player, page, null);
    }

    public void openAuctionGUI(Player player, int page, String searchTerm) {
        int totalPages = auctionManager.getTotalPages();
        if (totalPages == 0)
            totalPages = 1;

        if (page < 1)
            page = 1;
        if (page > totalPages)
            page = totalPages;

        Inventory gui = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ (Page " + page + ")");
        List<AuctionItem> allAuctions = new ArrayList<>(auctionManager.getAllAuctions());

        // Filter out expired items from main auction house
        long exp = auctionManager.getExpirationMillis();
        if (exp > 0) {
            long now = System.currentTimeMillis();
            allAuctions.removeIf(a -> (a.getPostedAt() + exp) < now);
        }

        if (searchTerm != null && !searchTerm.isBlank()) {
            String q = searchTerm.toLowerCase();
            allAuctions.removeIf(a -> {
                String name = "";
                if (a.getItem() != null && a.getItem().hasItemMeta() && a.getItem().getItemMeta().hasDisplayName()) {
                    name = a.getItem().getItemMeta().getDisplayName().toLowerCase();
                } else if (a.getItem() != null) {
                    name = a.getItem().getType().name().toLowerCase();
                }
                return !(name.contains(q) || a.getOwnerName().toLowerCase().contains(q));
            });
            totalPages = Math.max(1, (int) Math.ceil(allAuctions.size() / 45.0));
            if (page > totalPages)
                page = totalPages;
        }

        SortType sort = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);
        FilterType filter = filterPreferences.getOrDefault(player.getUniqueId(), FilterType.ALL);

        if (filter != FilterType.ALL) {
            allAuctions.removeIf(a -> !matchesFilter(a, filter));
            totalPages = Math.max(1, (int) Math.ceil(allAuctions.size() / 45.0));
            if (page > totalPages)
                page = totalPages;
        }

        switch (sort) {
            case HIGHEST_PRICE -> allAuctions.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
            case LOWEST_PRICE -> allAuctions.sort((a, b) -> Double.compare(a.getPrice(), b.getPrice()));
            case LAST_LISTED -> allAuctions.sort((a, b) -> Long.compare(a.getPostedAt(), b.getPostedAt()));
            case RECENTLY_LISTED -> allAuctions.sort((a, b) -> Long.compare(b.getPostedAt(), a.getPostedAt()));
        }

        int startIndex = (page - 1) * 45;
        int endIndex = Math.min(startIndex + 45, allAuctions.size());

        int slotIndex = 0;
        List<Integer> shownIds = new ArrayList<>();

        for (int i = startIndex; i < endIndex; i++) {
            AuctionItem ai = allAuctions.get(i);
            gui.setItem(slotIndex, createDisplayItem(ai));
            shownIds.add(ai.getId());
            slotIndex++;
        }

        trackedInventoryIds.put(gui, shownIds);

        if (page > 1) {
            gui.setItem(45, createArrow("&aʙᴀᴄᴋ", "&fClick to go to the previous page"));
        }

        if (endIndex < allAuctions.size() || page < totalPages) {
            gui.setItem(53, createArrow("&aɴᴇхᴛ", "&fClick to go to the next page"));
        }

        gui.setItem(47, createSortItem(player));
        gui.setItem(48, createFilterItem(player));
        gui.setItem(49, createRefreshItem(player));
        gui.setItem(50, createSearchItem(player));
        gui.setItem(51, createYourItemsItem(player));

        player.openInventory(gui);
    }

    private ItemStack createDisplayItem(AuctionItem auction) {
        ItemStack display = auction.getItem().clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = (meta != null && meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        if (lore == null)
            lore = new ArrayList<>();

        lore.add(ChatColor.WHITE + "Price: " + ChatColor.GREEN + "$" + abbreviatePrice(auction.getPrice()));
        lore.add(ChatColor.WHITE + "Seller: " + ChatColor.GREEN + auction.getOwnerName());

        long exp = auctionManager.getExpirationMillis();
        boolean isExpired = false;
        String timeLeft = "Never";
        if (exp > 0) {
            long now = System.currentTimeMillis();
            long end = auction.getPostedAt() + exp;
            long remaining = end - now;
            if (remaining <= 0) {
                timeLeft = "Expired";
                isExpired = true;
            } else {
                timeLeft = formatDuration(remaining);
            }
        }
        lore.add(ChatColor.WHITE + "Time Left: " + (isExpired ? ChatColor.DARK_RED : ChatColor.GREEN) + timeLeft);

        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private String abbreviatePrice(double price) {
        if (price < 1000) {
            if (price == (long) price)
                return String.format("%d", (long) price);
            return String.format("%.2f", price);
        }
        final String[] suffix = new String[] { "k", "M", "B", "T" };
        double value = price;
        int idx = -1;
        while (value >= 1000 && idx < suffix.length - 1) {
            value /= 1000.0;
            idx++;
        }
        if (idx == -1)
            return String.format("%.2f", price);
        if (value == (long) value)
            return String.format("%d%s", (long) value, suffix[idx]);
        return String.format("%.1f%s", value, suffix[idx]);
    }

    private String formatDuration(long millis) {
        if (millis <= 0)
            return "0s";
        long seconds = millis / 1000;
        long days = seconds / 86400;
        seconds %= 86400;
        long hours = seconds / 3600;
        seconds %= 3600;
        long minutes = seconds / 60;
        seconds %= 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0)
            sb.append(days).append("d ");
        if (hours > 0)
            sb.append(hours).append("h ");
        if (minutes > 0)
            sb.append(minutes).append("m ");
        sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private ItemStack createArrow(String name, String lore) {
        ItemStack arrow = new ItemStack(Material.ARROW);
        ItemMeta meta = arrow.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            meta.setLore(List.of(color(lore)));
            arrow.setItemMeta(meta);
        }
        return arrow;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private String prettifyMaterialName(String raw) {
        if (raw == null)
            return "item";
        String lower = raw.toLowerCase().replace('_', ' ');
        StringBuilder sb = new StringBuilder();
        for (String part : lower.split(" ")) {
            if (part.isEmpty())
                continue;
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }

    private ItemStack createSortItem(Player player) {
        ItemStack item = new ItemStack(Material.HOPPER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;
        meta.setDisplayName(ChatColor.GREEN + "ѕᴏʀᴛ");

        SortType selected = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);

        java.util.List<String> lore = new ArrayList<>();
        lore.add((selected == SortType.HIGHEST_PRICE ? ChatColor.GREEN : ChatColor.WHITE) + "• Highest Price");
        lore.add((selected == SortType.LOWEST_PRICE ? ChatColor.GREEN : ChatColor.WHITE) + "• Lowest Price");
        lore.add((selected == SortType.LAST_LISTED ? ChatColor.GREEN : ChatColor.WHITE) + "• Last Listed");
        lore.add((selected == SortType.RECENTLY_LISTED ? ChatColor.GREEN : ChatColor.WHITE) + "• Recently Listed");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createFilterItem(Player player) {
        ItemStack item = new ItemStack(Material.CAULDRON);
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;

        meta.setDisplayName(ChatColor.GREEN + "ꜰɪʟᴛᴇʀ");

        FilterType selected = filterPreferences.getOrDefault(player.getUniqueId(), FilterType.ALL);

        java.util.List<String> lore = new ArrayList<>();
        for (FilterType f : FilterType.values()) {
            lore.add((f == selected ? ChatColor.GREEN : ChatColor.WHITE) + "• " + f.getDisplay());
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createRefreshItem(Player player) {
        ItemStack item = new ItemStack(Material.ANVIL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;

        meta.setDisplayName(ChatColor.GREEN + "ᴀᴜᴄᴛɪᴏɴ");
        java.util.List<String> lore = new ArrayList<>();
        lore.add(ChatColor.WHITE + "Click to refresh");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createSearchItem(Player player) {
        ItemStack item = new ItemStack(Material.BIRCH_SIGN);
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;

        meta.setDisplayName(ChatColor.GREEN + "ѕᴇᴀʀᴄʜ");
        java.util.List<String> lore = new ArrayList<>();
        lore.add(ChatColor.WHITE + "Click to search");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createYourItemsItem(Player player) {
        ItemStack item = new ItemStack(Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;

        meta.setDisplayName(ChatColor.GREEN + "ʏᴏᴜʀ ɪᴛᴇᴍѕ");
        java.util.List<String> lore = new ArrayList<>();
        lore.add(ChatColor.WHITE + "Click to view the items you have listed");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean matchesFilter(AuctionItem a, FilterType f) {
        if (f == FilterType.ALL)
            return true;
        if (a == null || a.getItem() == null)
            return false;
        Material m = a.getItem().getType();
        String name = m.name();
        try {
            switch (f) {
                case BLOCKS:
                    try {
                        return m.isBlock();
                    } catch (Throwable ignored) {
                    }
                    return name.endsWith("_BLOCK") || name.endsWith("_PLANKS") || name.endsWith("_ORE")
                            || name.contains("WOOD") || name.contains("STONE") || name.contains("DIRT")
                            || name.contains("GRASS");
                case TOOLS:
                    return name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL")
                            || name.endsWith("_HOE") || name.equals("SHEARS") || name.equals("FISHING_ROD")
                            || name.equals("FLINT_AND_STEEL");
                case FOOD:
                    return name.contains("COOKED_") || name.contains("RAW_") || name.equals("BREAD")
                            || name.equals("CARROT") || name.equals("POTATO") || name.contains("FISH")
                            || name.contains("MEAT") || name.equals("APPLE") || name.endsWith("_STEAK");
                case COMBAT:
                    return name.endsWith("_SWORD") || name.equals("BOW") || name.equals("CROSSBOW")
                            || name.equals("TRIDENT") || name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                            || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS") || name.equals("SHIELD")
                            || name.equals("ARROW");
                case POTIONS:
                    return name.contains("POTION") || name.startsWith("SPLASH_") || name.startsWith("LINGERING_")
                            || name.equals("TIPPED_ARROW");
                case BOOKS:
                    return name.contains("BOOK") || name.equals("BOOK_AND_QUILL");
                case INGREDIENTS:
                    return name.contains("INGOT") || name.contains("NUGGET") || name.equals("DIAMOND")
                            || name.equals("EMERALD") || name.equals("COAL") || name.equals("REDSTONE")
                            || name.equals("LAPIS_LAZULI") || name.equals("QUARTZ");
                case UTILITIES:
                    return name.equals("BUCKET") || name.endsWith("_BUCKET") || name.equals("COMPASS")
                            || name.equals("CLOCK") || name.equals("TORCH") || name.equals("FURNACE")
                            || name.equals("CHEST") || name.equals("HOPPER");
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public void openYourItemsGUI(Player player, int page) {
        // Load ALL items from player's personal database (includes expired items)
        java.util.List<AuctionItem> all = new ArrayList<>();
        java.util.UUID playerUUID = player.getUniqueId();

        // Get ALL items from player's personal database
        try {
            java.util.List<AuctionItem> playerItems = auctionManager.getPlayerAuctions(playerUUID);
            if (playerItems != null) {
                all.addAll(playerItems);
            }
        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "Error loading your auction history.");
        }

        FilterType filter = filterPreferences.getOrDefault(player.getUniqueId(), FilterType.ALL);
        if (filter != FilterType.ALL) {
            all.removeIf(a -> !matchesFilter(a, filter));
        }

        SortType sort = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);
        switch (sort) {
            case HIGHEST_PRICE -> all.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
            case LOWEST_PRICE -> all.sort((a, b) -> Double.compare(a.getPrice(), b.getPrice()));
            case LAST_LISTED -> all.sort((a, b) -> Long.compare(a.getPostedAt(), b.getPostedAt()));
            case RECENTLY_LISTED -> all.sort((a, b) -> Long.compare(b.getPostedAt(), a.getPostedAt()));
        }

        Inventory gui = Bukkit.createInventory(null, 27, color("&8ᴀᴜᴄᴛɪᴏɴ -> ʏᴏᴜʀ ɪᴛᴇᴍѕ"));

        // Reserve the last slot (index 26) for a "Transactions" book
        int maxSlotsForItems = 26;
        int max = Math.min(maxSlotsForItems, all.size());
        List<Integer> shownIds = new ArrayList<>();

        for (int i = 0; i < max; i++) {
            AuctionItem currentItem = all.get(i);
            ItemStack disp = createDisplayItem(currentItem);
            ItemMeta dm = disp.getItemMeta();
            java.util.List<String> lore = (dm != null && dm.hasLore()) ? new ArrayList<>(dm.getLore())
                    : new ArrayList<>();
            if (lore == null)
                lore = new ArrayList<>();
            lore.add(color("&7(click to cancel)"));
            if (dm != null) {
                dm.setLore(lore);
                disp.setItemMeta(dm);
            }
            gui.setItem(i, disp);
            shownIds.add(currentItem.getId());
        }

        // Add a "Transactions" book in the last slot (index 26)
        try {
            org.bukkit.Material mat = Material.matchMaterial("BOOK_AND_QUILL");
            if (mat == null)
                mat = Material.matchMaterial("WRITABLE_BOOK");
            if (mat == null)
                mat = Material.BOOK;
            ItemStack tx = new ItemStack(mat);
            ItemMeta txm = tx.getItemMeta();
            if (txm != null) {
                txm.setDisplayName(color("&aᴛʀᴀɴѕᴀᴄᴛɪᴏɴѕ"));
                txm.setLore(List.of(color("&fClick to see your purchases and sales")));
                tx.setItemMeta(txm);
            }
            gui.setItem(26, tx);
        } catch (Exception ignored) {
        }

        trackedInventoryIds.put(gui, shownIds);
        player.openInventory(gui);
    }

    public void openConfirmListingGUI(Player player, ItemStack item, double price) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ");

        ItemStack cancel = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta cm = cancel.getItemMeta();
        if (cm != null) {
            cm.setDisplayName(color("&4ᴄᴀɴᴄᴇʟ"));
            cm.setLore(List.of(color("&fClick to cancel the sale")));
            cancel.setItemMeta(cm);
        }

        ItemStack confirm = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta cfm = confirm.getItemMeta();
        if (cfm != null) {
            cfm.setDisplayName(color("&aᴄᴏɴꜰɪʀᴍ"));
            cfm.setLore(List.of(color("&fClick to sell")));
            confirm.setItemMeta(cfm);
        }

        ItemStack display = item.clone();
        ItemMeta dm = display.getItemMeta();
        java.util.List<String> lore = (dm != null && dm.hasLore()) ? new ArrayList<>(dm.getLore()) : new ArrayList<>();
        if (lore == null)
            lore = new ArrayList<>();
        lore.add(color("&fYou're going to sell"));
        lore.add(color("&fthis item for &a$" + abbreviatePrice(price)));
        if (dm != null) {
            dm.setLore(lore);
            display.setItemMeta(dm);
        }

        gui.setItem(11, cancel);
        gui.setItem(13, display);
        gui.setItem(15, confirm);

        player.openInventory(gui);
    }

    public void openConfirmPurchaseGUI(Player player, AuctionItem ai) {
        Inventory gui = Bukkit.createInventory(null, 27, color("&8ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ"));

        ItemStack cancel = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta cm = cancel.getItemMeta();
        if (cm != null) {
            cm.setDisplayName(color("&4ᴄᴀɴᴄᴇʟ"));
            cm.setLore(List.of(color("&fClick to cancel")));
            cancel.setItemMeta(cm);
        }

        ItemStack confirm = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta cfm = confirm.getItemMeta();
        if (cfm != null) {
            cfm.setDisplayName(color("&aᴄᴏɴꜰɪʀᴍ"));
            cfm.setLore(List.of(color("&fClick to buy")));
            confirm.setItemMeta(cfm);
        }

        ItemStack display = ai.getItem().clone();
        ItemMeta dm = display.getItemMeta();
        java.util.List<String> lore = (dm != null && dm.hasLore()) ? new ArrayList<>(dm.getLore()) : new ArrayList<>();
        if (lore == null)
            lore = new ArrayList<>();
        lore.add(" ");
        lore.add(color("&fPrice: &a$" + abbreviatePrice(ai.getPrice())));
        lore.add(color("&fSeller: &a" + ai.getOwnerName()));
        long exp = auctionManager.getExpirationMillis();
        if (exp > 0) {
            long now = System.currentTimeMillis();
            long end = ai.getPostedAt() + exp;
            long remaining = Math.max(0L, end - now);
            lore.add(color("&fTime Left: &a" + formatDuration(remaining)));
        } else {
            lore.add(color("&fTime Left: &aNever"));
        }
        if (dm != null) {
            dm.setLore(lore);
            display.setItemMeta(dm);
        }

        gui.setItem(11, cancel);
        gui.setItem(13, display);
        gui.setItem(15, confirm);

        player.openInventory(gui);
    }

    public void openTransactionsGUI(Player player, int page, String searchTerm) {
        if (page < 1)
            page = 1;
        Inventory gui = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "ᴛʀᴀɴѕᴀᴄᴛɪᴏɴѕ (Page " + page + ")");
        // Load transactions (and prune expired)
        org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
        long expiration = 0L;
        try {
            expiration = auctionManager.getExpirationMillis();
        } catch (Exception ignored) {
        }
        java.util.List<org.bukkit.configuration.ConfigurationSection> transactions = new ArrayList<>();
        try {
            if (pl != null)
                transactions = TransactionsDB.loadAndPruneTransactions(pl, player.getUniqueId(), expiration);
        } catch (Exception ignored) {
        }

        // If a searchTerm is provided, filter transactions by item name or other player
        // name
        if (searchTerm != null && !searchTerm.isBlank()) {
            String q = searchTerm.toLowerCase();
            java.util.List<org.bukkit.configuration.ConfigurationSection> filtered = new ArrayList<>();
            for (org.bukkit.configuration.ConfigurationSection sec : transactions) {
                try {
                    String otherUuid = sec.getString("other_uuid", "");
                    String otherName = "";
                    if (otherUuid != null && !otherUuid.isBlank()) {
                        try {
                            java.util.UUID ou = java.util.UUID.fromString(otherUuid);
                            org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(ou);
                            if (op != null && op.getName() != null)
                                otherName = op.getName();
                        } catch (Exception ignored) {
                        }
                    }
                    ItemStack is = sec.isSet("item") ? (ItemStack) sec.get("item") : null;
                    String itemName = "";
                    if (is != null) {
                        ItemMeta im = is.getItemMeta();
                        if (im != null && im.hasDisplayName())
                            itemName = im.getDisplayName().toLowerCase();
                        else
                            itemName = (is.getType() == null ? "" : is.getType().name().toLowerCase());
                    }
                    if ((otherName != null && otherName.toLowerCase().contains(q))
                            || (itemName != null && itemName.contains(q))) {
                        filtered.add(sec);
                    }
                } catch (Exception ignored) {
                }
            }
            transactions = filtered;
        }

        // Place transaction entries (paginated) into slots 0..44
        int pageSize = 45;
        int total = transactions.size();
        int totalPages = Math.max(1, (int) Math.ceil((double) total / pageSize));
        if (page > totalPages)
            page = totalPages;
        int startIndex = (page - 1) * pageSize;
        int endIndex = Math.min(startIndex + pageSize, total);
        int guiSlot = 0;
        List<Long> timesList = new ArrayList<>();
        for (int i = startIndex; i < endIndex; i++) {
            try {
                org.bukkit.configuration.ConfigurationSection sec = transactions.get(i);
                ItemStack is = sec.isSet("item") ? (ItemStack) sec.get("item") : null;
                if (is == null)
                    is = new ItemStack(Material.BOOK);
                ItemMeta im = is.getItemMeta();
                java.util.List<String> lore = (im != null && im.hasLore()) ? new ArrayList<>(im.getLore())
                        : new ArrayList<>();
                if (lore == null)
                    lore = new ArrayList<>();
                String type = sec.getString("type", "bought");
                String otherUuid = sec.getString("other_uuid", "");
                double price = sec.getDouble("price", 0.0);
                long time = sec.getLong("time", 0L);
                long now = System.currentTimeMillis();
                long elapsed = Math.max(0L, now - time);
                String timeStr = formatDuration(elapsed) + " ago";

                String otherName = "";
                try {
                    if (otherUuid != null && !otherUuid.isBlank()) {
                        java.util.UUID ou = java.util.UUID.fromString(otherUuid);
                        org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(ou);
                        if (op != null && op.getName() != null)
                            otherName = op.getName();
                    }
                } catch (Exception ignored) {
                }

                // Get a friendly item name
                String itemName = "item";
                try {
                    if (is != null) {
                        ItemMeta imeta = is.getItemMeta();
                        if (imeta != null && imeta.hasDisplayName())
                            itemName = imeta.getDisplayName();
                        else
                            itemName = prettifyMaterialName(is.getType().name());
                    }
                } catch (Exception ignored) {
                }

                if (type.equalsIgnoreCase("bought")) {
                    // buyer's record: You bought <PLAYER_SELLER> <ITEM> for $PRICE
                    String who = otherName.isEmpty() ? "unknown" : otherName;
                    lore.add(color("&fYou bought &a" + who + " &f" + itemName + " &ffor &a$" + abbreviatePrice(price)));
                    lore.add(color("&a" + timeStr));
                } else {
                    // seller's record: <PLAYER> bought your <ITEM> for $PRICE
                    String who = otherName.isEmpty() ? "unknown" : otherName;
                    lore.add(color("&a" + who + " &fbought your " + itemName + " &ffor &a$" + abbreviatePrice(price)));
                    lore.add(color("&a" + timeStr));
                }

                if (im != null) {
                    im.setLore(lore);
                    is.setItemMeta(im);
                }
                gui.setItem(guiSlot, is);
                timesList.add(time);
                guiSlot++;
            } catch (Exception ignored) {
            }
        }

        // Track the transaction times for live updates
        try {
            trackedTransactionTimes.put(gui, timesList);
        } catch (Exception ignored) {
        }

        // Stats book (slot 48)
        try {
            ItemStack stats = new ItemStack(Material.BOOK);
            ItemMeta sm = stats.getItemMeta();
            if (sm != null) {
                sm.setDisplayName(color("&aѕᴛᴀᴛѕ"));
                java.util.List<String> lore = new ArrayList<>();
                // Totals from StatsDB
                try {
                    double totalSpent = StatsDB.getTotalSpent(
                            player.getServer().getPluginManager().getPlugin("EmporiumSurvival"), player.getUniqueId());
                    double totalMade = StatsDB.getTotalMade(
                            player.getServer().getPluginManager().getPlugin("EmporiumSurvival"), player.getUniqueId());
                    lore.add(color("&fTotal Spent: &a$" + abbreviatePrice(totalSpent)));
                    lore.add(color("&fTotal Made: &a$" + abbreviatePrice(totalMade)));
                } catch (Exception ignored) {
                    lore.add(color("&fTotal Spent: &a$" + abbreviatePrice(0)));
                    lore.add(color("&fTotal Made: &a$" + abbreviatePrice(0)));
                }
                sm.setLore(lore);
                stats.setItemMeta(sm);
            }
            gui.setItem(48, stats);
        } catch (Exception ignored) {
        }

        // Transactions (refresh) book (slot 49)
        try {
            org.bukkit.Material mat = Material.matchMaterial("BOOK_AND_QUILL");
            if (mat == null)
                mat = Material.matchMaterial("WRITABLE_BOOK");
            if (mat == null)
                mat = Material.BOOK;
            ItemStack tx = new ItemStack(mat);
            ItemMeta txm = tx.getItemMeta();
            if (txm != null) {
                txm.setDisplayName(color("&aᴛʀᴀɴѕᴀᴄᴛɪᴏɴѕ"));
                txm.setLore(List.of(color("&fClick to refresh")));
                tx.setItemMeta(txm);
            }
            gui.setItem(49, tx);
        } catch (Exception ignored) {
        }

        // Search sign (slot 50)
        try {
            ItemStack sign = new ItemStack(Material.OAK_SIGN);
            ItemMeta sigm = sign.getItemMeta();
            if (sigm != null) {
                sigm.setDisplayName(color("&aѕᴇᴀʀᴄʜ"));
                sigm.setLore(List.of(color("&fClick to search")));
                sign.setItemMeta(sigm);
            }
            gui.setItem(50, sign);
        } catch (Exception ignored) {
        }

        player.openInventory(gui);
    }

    private void openSignSearch(Player player, String context) {
        // remember which GUI initiated the search so we can reopen it correctly
        try {
            activeSearchContexts.put(player.getUniqueId(), context);
        } catch (Exception ignored) {
        }
        player.closeInventory();
        searchMode.add(player.getUniqueId());
        try {
            org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
            if (pl != null)
                player.setMetadata("emporium_search_mode", new org.bukkit.metadata.FixedMetadataValue(pl, true));
        } catch (Exception ignored) {
        }
        player.sendMessage(ChatColor.GRAY + "Type the " + ChatColor.GREEN + "item name" + ChatColor.GRAY + " or "
                + ChatColor.GREEN + "player name" + ChatColor.GRAY + " you want to search for.");
        player.sendMessage(
                ChatColor.GRAY + "Type " + ChatColor.RED + "cancel" + ChatColor.GRAY + " to exit search mode.");
        try {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
        } catch (Exception ignored) {
        }
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (searchMode.contains(player.getUniqueId())) {
            event.setCancelled(true);
            try {
                event.getRecipients().clear();
            } catch (Exception ignored) {
            }

            String message = event.getMessage();
            searchMode.remove(player.getUniqueId());
            try {
                org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                if (pl != null)
                    player.removeMetadata("emporium_search_mode", pl);
            } catch (Exception ignored) {
            }

            if (message.equalsIgnoreCase("cancel")) {
                player.sendMessage(ChatColor.RED + "Search cancelled.");
                try {
                    player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
                } catch (Exception ignored) {
                }

                org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                // clear any stored active search and context
                try {
                    activeSearches.remove(player.getUniqueId());
                } catch (Exception ignored) {
                }
                try {
                    activeSearchContexts.remove(player.getUniqueId());
                } catch (Exception ignored) {
                }
                if (pl instanceof com.emporium.survival.EmporiumSurvival) {
                    ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter()
                            .runTask(() -> openAuctionGUI(player, 1));
                } else {
                    Bukkit.getScheduler().runTask(pl, () -> openAuctionGUI(player, 1));
                }
                return;
            }

            String searchTerm = message.trim();
            try {
                activeSearches.put(player.getUniqueId(), searchTerm);
            } catch (Exception ignored) {
            }
            player.sendMessage(ChatColor.GRAY + "Searching for " + ChatColor.GREEN + searchTerm);
            // try {
            // player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
            // 1f, 1f);
            // } catch (Exception ignored) {}

            org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
            // Reopen the GUI according to the stored context (transactions vs auctions)
            String ctx = null;
            try {
                ctx = activeSearchContexts.remove(player.getUniqueId());
            } catch (Exception ignored) {
            }
            if (ctx != null && ctx.equalsIgnoreCase("transactions")) {
                if (pl instanceof com.emporium.survival.EmporiumSurvival)
                    ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter()
                            .runTask(() -> openTransactionsGUI(player, 1, searchTerm));
                else if (pl != null)
                    Bukkit.getScheduler().runTask(pl, () -> openTransactionsGUI(player, 1, searchTerm));
                else
                    openTransactionsGUI(player, 1, searchTerm);
            } else {
                if (pl instanceof com.emporium.survival.EmporiumSurvival)
                    ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter()
                            .runTask(() -> openAuctionGUI(player, 1, searchTerm));
                else if (pl != null)
                    Bukkit.getScheduler().runTask(pl, () -> openAuctionGUI(player, 1, searchTerm));
                else
                    openAuctionGUI(player, 1, searchTerm);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (title == null)
            return;

        // SKIP ALL SHOP GUIs - let ShopCommand handle them
        if (title.equals(ChatColor.DARK_GRAY + "ѕʜᴏᴘ") ||
                title.startsWith(ChatColor.DARK_GRAY + "ѕʜᴏᴘ - ") ||
                title.startsWith(ChatColor.DARK_GRAY + "ʙᴜʏɪɴɢ") ||
                title.equals(ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ")) {
            return;
        }

        // Confirm listing GUI handling
        if (title.startsWith(ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ")) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null)
                return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory()))
                return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR)
                return;

            Player p = (Player) event.getWhoClicked();
            java.util.UUID uid = p.getUniqueId();
            int slot = event.getSlot();

            if (slot == 11) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                pendingSales.remove(uid);
                p.closeInventory();
                return;
            }

            if (slot == 15) {
                PendingSale ps = pendingSales.get(uid);
                if (ps == null) {
                    p.sendMessage(ChatColor.RED + "No pending listing found.");
                    p.closeInventory();
                    return;
                }

                try {
                    int playerItems = auctionManager.getPlayerAuctions(uid).size();
                    if (playerItems >= 27) {
                        String msg = color("&cYour limitation has reached");
                        try {
                            p.sendMessage(msg);
                        } catch (Exception ignored) {
                        }
                        try {
                            p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                    new net.md_5.bungee.api.chat.TextComponent(msg));
                        } catch (Throwable ignored) {
                        }
                        try {
                            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                        } catch (Exception ignored) {
                        }
                        return;
                    }
                } catch (Exception ignored) {
                }

                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand == null || hand.getType() == Material.AIR || !hand.isSimilar(ps.item)) {
                    p.closeInventory();
                    return;
                }

                int needed = ps.item.getAmount();
                if (hand.getAmount() <= needed) {
                    p.getInventory().setItemInMainHand(null);
                } else {
                    hand.setAmount(hand.getAmount() - needed);
                }
                pendingSales.remove(uid);
                auctionManager.addAuction(uid, p.getName(), ps.item, ps.price);
                try {
                    playSound(p, Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT);
                } catch (Exception ignored) {
                }

                refreshGlobalInventories();
                try {
                    String s = activeSearches.get(p.getUniqueId());
                    openAuctionGUI(p, 1, s);
                } catch (Exception ignored) {
                }
                return;
            }
        }

        // Confirm purchase GUI handling
        if (title.equals(color("&8ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ"))) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null)
                return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory()))
                return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR)
                return;

            Player p = (Player) event.getWhoClicked();
            java.util.UUID uid = p.getUniqueId();
            int slot = event.getSlot();

            if (slot == 11) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                pendingPurchases.remove(uid);
                try {
                    String s = activeSearches.get(uid);
                    openAuctionGUI(p, 1, s);
                } catch (Exception ignored) {
                }
                return;
            }

            if (slot == 15) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                PendingPurchase pp = pendingPurchases.remove(uid);
                if (pp == null) {
                    p.sendMessage(ChatColor.RED + "No pending purchase found.");
                    p.closeInventory();
                    return;
                }

                // FIX: Find auction by ID
                AuctionItem ai = findAuctionById(pp.auctionId);
                if (ai == null) {
                    try {
                        p.sendMessage(ChatColor.RED + "This item was already bought.");
                    } catch (Exception ignored) {
                    }
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(
                                        ChatColor.RED + "This item was already bought."));
                    } catch (Throwable ignored) {
                    }
                    try {
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    } catch (Exception ignored) {
                    }

                    refreshGlobalInventories();
                    try {
                        String s = activeSearches.get(p.getUniqueId());
                        openAuctionGUI(p, 1, s);
                    } catch (Exception ignored) {
                    }
                    return;
                }

                try {
                    processAuctionPurchase(p, ai);
                } catch (Exception ignored) {
                }
                return;
            }
        }

        // Transactions GUI handling
        if (title.startsWith(ChatColor.DARK_GRAY + "ᴛʀᴀɴѕᴀᴄᴛɪᴏɴѕ")) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null)
                return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory()))
                return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR)
                return;

            Player p = (Player) event.getWhoClicked();
            int slot = event.getSlot();

            int page = 1;
            try {
                String stripped = ChatColor.stripColor(title);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Page (\\d+)").matcher(stripped);
                if (m.find())
                    page = Integer.parseInt(m.group(1));
            } catch (Exception ignored) {
            }

            if (slot == 49) {
                // Mark navigation so the close handler won't return to Your Items when we're
                // just refreshing
                try {
                    isNavigating.add(p.getUniqueId());
                } catch (Exception ignored) {
                }
                try {
                    org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                    if (pl instanceof com.emporium.survival.EmporiumSurvival)
                        ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter()
                                .runTaskLater(() -> isNavigating.remove(p.getUniqueId()), 6L);
                    else if (pl != null)
                        Bukkit.getScheduler().runTaskLater(pl, () -> isNavigating.remove(p.getUniqueId()), 6L);
                } catch (Exception ignored) {
                }
                playSound(p, Sound.ITEM_BOOK_PAGE_TURN);
                String s = activeSearches.get(p.getUniqueId());
                openTransactionsGUI(p, page, s);
                return;
            } else if (slot == 50) {
                playSound(p, Sound.ITEM_BOOK_PAGE_TURN);
                // mark navigating so close handler doesn't reopen Your Items
                try {
                    isNavigating.add(p.getUniqueId());
                } catch (Exception ignored) {
                }
                try {
                    org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                    if (pl instanceof com.emporium.survival.EmporiumSurvival)
                        ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter()
                                .runTaskLater(() -> isNavigating.remove(p.getUniqueId()), 6L);
                    else if (pl != null)
                        Bukkit.getScheduler().runTaskLater(pl, () -> isNavigating.remove(p.getUniqueId()), 6L);
                } catch (Exception ignored) {
                }
                openSignSearch(p, "transactions");
                return;
            } else {
                // Play tripwire sound for clicking transaction items (refresh/search already
                // have a sound)
                try {
                    playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                } catch (Exception ignored) {
                }
            }

            return;
        }

        if (!title.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ") && !title.contains("ᴀᴜᴄᴛɪᴏɴ"))
            return;

        event.setCancelled(true);

        if (event.getClickedInventory() == null)
            return;
        if (!event.getClickedInventory().equals(event.getView().getTopInventory()))
            return;
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR)
            return;

        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();

        int page = 1;
        try {
            String stripped = ChatColor.stripColor(title);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Page (\\d+)").matcher(stripped);
            if (m.find())
                page = Integer.parseInt(m.group(1));
        } catch (Exception ignored) {
        }

        if (slot == 45) {
            playSound(player, Sound.ITEM_BOOK_PAGE_TURN);
            String s = activeSearches.get(player.getUniqueId());
            openAuctionGUI(player, Math.max(1, page - 1), s);
            return;
        }
        if (slot == 53) {
            playSound(player, Sound.ITEM_BOOK_PAGE_TURN);
            String s = activeSearches.get(player.getUniqueId());
            openAuctionGUI(player, page + 1, s);
            return;
        }

        boolean isYourItems = title.contains("ʏᴏᴜʀ ɪᴛᴇᴍѕ") || title.contains("Your Items");

        // FIX: Get item by ID instead of slot
        Inventory top = event.getView().getTopInventory();
        List<Integer> idList = trackedInventoryIds.get(top);

        // If this is the `Your Items` GUI and the reserved Transactions book slot was
        // clicked
        if (isYourItems && slot == 26) {
            try {
                playSound((Player) event.getWhoClicked(), Sound.ITEM_BOOK_PAGE_TURN);
            } catch (Exception ignored) {
            }

            // FIX: Mark player as navigating so onInventoryClose doesn't send them back
            isNavigating.add(event.getWhoClicked().getUniqueId());

            String s = activeSearches.get(event.getWhoClicked().getUniqueId());
            openTransactionsGUI((Player) event.getWhoClicked(), 1, s);
            return;
        }

        if (idList != null && slot >= 0 && slot < idList.size()) {
            Integer itemId = idList.get(slot);
            if (itemId == null)
                return;

            // Find the auction by ID - first check main database
            AuctionItem ai = findAuctionById(itemId);

            // If not in main database and this is "Your Items", check player's personal
            // database for expired items
            if (ai == null && isYourItems) {
                try {
                    java.util.List<AuctionItem> playerItems = auctionManager.getPlayerAuctions(player.getUniqueId());
                    if (playerItems != null) {
                        for (AuctionItem pi : playerItems) {
                            if (pi.getId() == itemId) {
                                ai = pi;
                                break;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            if (ai == null) {
                player.sendMessage(ChatColor.RED + "This item no longer exists.");
                refreshGlobalInventories();
                if (isYourItems)
                    openYourItemsGUI(player, 1);
                else {
                    String s = activeSearches.get(player.getUniqueId());
                    openAuctionGUI(player, page, s);
                }
                return;
            }

            // Play a UI click when a player clicks an item in the auction GUI
            try {
                playSound(player, Sound.UI_BUTTON_CLICK);
            } catch (Exception ignored) {
            }

            if (isYourItems) {
                // Cancel Listing Logic
                ItemStack toReturn = ai.getItem().clone();
                java.util.Map<Integer, ItemStack> leftover = player.getInventory().addItem(toReturn);
                if (leftover != null && !leftover.isEmpty()) {
                    try {
                        player.sendMessage(ChatColor.RED + "Your inventory is full.");
                    } catch (Exception ignored) {
                    }
                    try {
                        player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "Your inventory is full."));
                    } catch (Throwable ignored) {
                    }
                    try {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    } catch (Exception ignored) {
                    }
                    return;
                }

                // Remove the auction
                auctionManager.removeAuction(ai);
                auctionManager.removeAuctionFromPlayerDB(ai);

                // try { player.sendMessage(ChatColor.GREEN + "Listing cancelled
                // successfully!"); } catch (Exception ignored) {}
                try {
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
                } catch (Exception ignored) {
                }

                refreshGlobalInventories();
                openYourItemsGUI(player, 1);
                return;
            } else {
                // Buy Logic
                try {
                    if (ai.getOwnerUUID() != null && ai.getOwnerUUID().equals(player.getUniqueId())) {
                        return;
                    }
                } catch (Exception ignored) {
                }

                try {
                    pendingPurchases.put(player.getUniqueId(), new PendingPurchase(ai.getId())); // FIX: Store ID
                    openConfirmPurchaseGUI(player, ai);
                } catch (Exception ignored) {
                }
                return;
            }
        }

        if (slot == 47) {
            java.util.UUID uid = player.getUniqueId();
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            SortType current = sortPreferences.getOrDefault(uid, SortType.HIGHEST_PRICE);
            SortType next = switch (current) {
                case HIGHEST_PRICE -> SortType.LOWEST_PRICE;
                case LOWEST_PRICE -> SortType.LAST_LISTED;
                case LAST_LISTED -> SortType.RECENTLY_LISTED;
                default -> SortType.HIGHEST_PRICE;
            };
            sortPreferences.put(uid, next);
            String s = activeSearches.get(uid);
            openAuctionGUI(player, page, s);
            return;
        }

        if (slot == 48) {
            java.util.UUID uid = player.getUniqueId();
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            FilterType current = filterPreferences.getOrDefault(uid, FilterType.ALL);
            FilterType[] vals = FilterType.values();
            int idx = java.util.Arrays.asList(vals).indexOf(current);
            int nextIdx = (idx + 1) % vals.length;
            FilterType next = vals[nextIdx];
            filterPreferences.put(uid, next);
            String s = activeSearches.get(uid);
            openAuctionGUI(player, page, s);
            return;
        }

        if (slot == 49) {
            playSound(player, Sound.ITEM_BOOK_PAGE_TURN);
            String s = activeSearches.get(player.getUniqueId());
            openAuctionGUI(player, page, s);
            return;
        }

        if (slot == 51) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openYourItemsGUI(player, 1);
            return;
        }

        if (slot == 50) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openSignSearch(player, "auctions");
            return;
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        String title = event.getView().getTitle();
        if (title == null)
            return;

        if (title.startsWith(ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ")) {
            try {
                Player p = (Player) event.getPlayer();
                pendingSales.remove(p.getUniqueId());
            } catch (Exception ignored) {
            }
            return;
        }

        if (title.equals(color("&8ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ"))) {
            try {
                Player p = (Player) event.getPlayer();
                pendingPurchases.remove(p.getUniqueId());
            } catch (Exception ignored) {
            }
            return;
        }

        if (title.startsWith(ChatColor.DARK_GRAY + "ᴛʀᴀɴѕᴀᴄᴛɪᴏɴѕ")) {
            try {
                Inventory top = event.getView().getTopInventory();
                trackedTransactionTimes.remove(top);
            } catch (Exception ignored) {
            }
            // After closing transactions, return the player to Your Items GUI unless we are
            // navigating (e.g. refresh)
            try {
                Player p = (Player) event.getPlayer();
                if (p != null) {
                    if (isNavigating.remove(p.getUniqueId())) {
                        return;
                    }
                    // Player closed the transactions GUI manually — clear their active search
                    try {
                        activeSearches.remove(p.getUniqueId());
                    } catch (Exception ignored) {
                    }
                    try {
                        activeSearchContexts.remove(p.getUniqueId());
                    } catch (Exception ignored) {
                    }
                    org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                    if (pl instanceof com.emporium.survival.EmporiumSurvival) {
                        ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter().runTaskLater(() -> {
                            try {
                                openYourItemsGUI(p, 1);
                            } catch (Exception ignored) {
                            }
                        }, 1L);
                    } else if (pl != null) {
                        Bukkit.getScheduler().runTaskLater(pl, () -> {
                            try {
                                openYourItemsGUI(p, 1);
                            } catch (Exception ignored) {
                            }
                        }, 1L);
                    } else {
                        try {
                            openYourItemsGUI(p, 1);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            return;
        }

        if (title.contains("ʏᴏᴜʀ ɪᴛᴇᴍѕ") || title.contains("Your Items")) {
            try {
                Inventory top = event.getView().getTopInventory();
                trackedInventoryIds.remove(top);
            } catch (Exception ignored) {
            }

            Player p = (Player) event.getPlayer();

            // FIX: Check if we are navigating to Transactions. If so, don't go back to main
            // menu.
            if (isNavigating.remove(p.getUniqueId())) {
                return;
            }

            // Player closed the Your Items GUI manually — clear their active search
            try {
                activeSearches.remove(p.getUniqueId());
            } catch (Exception ignored) {
            }
            try {
                activeSearchContexts.remove(p.getUniqueId());
            } catch (Exception ignored) {
            }

            org.bukkit.plugin.Plugin pl = Bukkit.getPluginManager().getPlugin("EmporiumSurvival");
            if (pl instanceof com.emporium.survival.EmporiumSurvival) {
                ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter().runTaskLater(() -> {
                    try {
                        openAuctionGUI(p, 1);
                    } catch (Exception ignored) {
                    }
                }, 1L);
            } else if (pl != null) {
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    try {
                        openAuctionGUI(p, 1);
                    } catch (Exception ignored) {
                    }
                }, 1L);
            } else {
                try {
                    openAuctionGUI(p, 1);
                } catch (Exception ignored) {
                }
            }
            return;
        }

        if (!title.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ") && !title.contains("ᴀᴜᴄᴛɪᴏɴ"))
            return;

        try {
            Inventory top = event.getView().getTopInventory();
            trackedInventoryIds.remove(top);
        } catch (Exception ignored) {
        }

        Player p = (Player) event.getPlayer();
        org.bukkit.plugin.Plugin pl = Bukkit.getPluginManager().getPlugin("EmporiumSurvival");
        if (pl == null) {
            try {
                sortPreferences.remove(p.getUniqueId());
                filterPreferences.remove(p.getUniqueId());
            } catch (Exception ignored) {
            }
            return;
        }

        if (pl instanceof com.emporium.survival.EmporiumSurvival) {
            ((com.emporium.survival.EmporiumSurvival) pl).getSchedulerAdapter().runTaskLater(() -> {
                try {
                    String openTitle = null;
                    try {
                        openTitle = p.getOpenInventory().getTitle();
                    } catch (Exception ignored) {
                    }
                    if (openTitle == null
                            || (!openTitle.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")
                                    && !openTitle.contains("ᴀᴜᴄᴛɪᴏɴ"))) {
                        sortPreferences.remove(p.getUniqueId());
                        filterPreferences.remove(p.getUniqueId());
                        // If the player closed the auction GUI completely, clear any stored search
                        // state
                        try {
                            activeSearches.remove(p.getUniqueId());
                        } catch (Exception ignored) {
                        }
                        try {
                            activeSearchContexts.remove(p.getUniqueId());
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }, 1L);
        } else {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                try {
                    String openTitle = null;
                    try {
                        openTitle = p.getOpenInventory().getTitle();
                    } catch (Exception ignored) {
                    }
                    if (openTitle == null
                            || (!openTitle.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")
                                    && !openTitle.contains("ᴀᴜᴄᴛɪᴏɴ"))) {
                        sortPreferences.remove(p.getUniqueId());
                        filterPreferences.remove(p.getUniqueId());
                        // If the player closed the auction GUI completely, clear any stored search
                        // state
                        try {
                            activeSearches.remove(p.getUniqueId());
                        } catch (Exception ignored) {
                        }
                        try {
                            activeSearchContexts.remove(p.getUniqueId());
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }, 1L);
        }
    }

    private void playSound(Player p, Sound s) {
        try {
            p.playSound(p.getLocation(), s, 1f, 1f);
        } catch (Exception ignored) {
        }
    }

    // Safely determine whether a Vault EconomyResponse indicates success. Uses
    // reflection
    // because different Vault/Economy implementations expose different members.
    private boolean econResponseSuccess(Object resp) {
        if (resp == null)
            return false;
        try {
            java.lang.reflect.Method m = resp.getClass().getMethod("transactionSuccess");
            Object out = m.invoke(resp);
            if (out instanceof Boolean)
                return (Boolean) out;
        } catch (Throwable ignored) {
        }
        try {
            java.lang.reflect.Method m2 = resp.getClass().getMethod("success");
            Object out = m2.invoke(resp);
            if (out instanceof Boolean)
                return (Boolean) out;
        } catch (Throwable ignored) {
        }
        try {
            java.lang.reflect.Field f = resp.getClass().getField("type");
            Object t = f.get(resp);
            if (t != null && t.toString().toUpperCase().contains("SUCCESS"))
                return true;
        } catch (Throwable ignored) {
        }
        try {
            java.lang.reflect.Method m3 = resp.getClass().getMethod("getType");
            Object t = m3.invoke(resp);
            if (t != null && t.toString().toUpperCase().contains("SUCCESS"))
                return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void processAuctionPurchase(Player buyer, AuctionItem ai) {
        if (buyer == null || ai == null)
            return;

        net.milkbowl.vault.economy.Economy econ = null;
        try {
            var reg = Bukkit.getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            if (reg != null)
                econ = reg.getProvider();
        } catch (Throwable ignored) {
        }

        double price = ai.getPrice();
        if (econ == null) {
            buyer.sendMessage(ChatColor.RED + "Economy unavailable. Cannot purchase.");
            playSound(buyer, Sound.ENTITY_VILLAGER_NO);
            return;
        }

        if (!econ.has(buyer, price)) {
            try {
                buyer.sendMessage(ChatColor.RED + "You do not have enough money to buy this item.");
            } catch (Exception ignored) {
            }
            try {
                buyer.playSound(buyer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            } catch (Exception ignored) {
            }
            try {
                buyer.closeInventory();
            } catch (Exception ignored) {
            }
            return;
        }

        ItemStack toGive = ai.getItem().clone();
        int spaceAvailable = getSpaceFor(buyer.getInventory(), toGive);
        if (spaceAvailable <= 0) {
            sendInventoryFull(buyer);
            return;
        }

        // Perform withdrawal then deposit. If deposit fails, attempt to refund the
        // buyer.
        try {
            try {
                econ.withdrawPlayer(buyer, price);
            } catch (Throwable ignored) {
            }

            java.util.UUID sellerUuid = ai.getOwnerUUID();
            org.bukkit.OfflinePlayer seller = Bukkit.getOfflinePlayer(sellerUuid);
            Object dresp = null;
            try {
                dresp = econ.depositPlayer(seller, price);
            } catch (Throwable ignored) {
            }
            boolean deposited = econResponseSuccess(dresp);
            if (!deposited) {
                try {
                    econ.depositPlayer(buyer, price);
                } catch (Throwable ignored) {
                }
            }

            // If seller is offline, record pending earnings for notification on join
            try {
                org.bukkit.entity.Player sellerOnline = (sellerUuid == null ? null : Bukkit.getPlayer(sellerUuid));
                if (sellerOnline == null || !sellerOnline.isOnline()) {
                    org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
                    if (pl != null && sellerUuid != null) {
                        try {
                            StatsDB.addPendingEarnings(pl, sellerUuid, price);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        } catch (Exception ignored) {
        }

        try {
            buyer.getInventory().addItem(toGive);
        } catch (Exception ignored) {
        }

        // Record transaction for buyer and seller
        try {
            org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
            if (pl != null) {
                java.util.UUID buyerUUID = buyer.getUniqueId();
                java.util.UUID sellerUUID = ai.getOwnerUUID();
                TransactionsDB.recordPurchase(pl, buyerUUID, sellerUUID, ai, price);
                if (sellerUUID != null)
                    TransactionsDB.recordSale(pl, sellerUUID, buyerUUID, ai, price);
                // Update stats
                StatsDB.addSpent(pl, buyerUUID, price);
                if (sellerUUID != null)
                    StatsDB.addMade(pl, sellerUUID, price);
            }
        } catch (Exception ignored) {
        }

        // Notify seller if they are online: chat, actionbar, and XP sound
        try {
            java.util.UUID sellerUUID = ai.getOwnerUUID();
            if (sellerUUID != null) {
                org.bukkit.entity.Player seller = Bukkit.getPlayer(sellerUUID);
                if (seller != null && seller.isOnline()) {
                    String itemName = "item";
                    try {
                        ItemStack it = ai.getItem();
                        if (it != null) {
                            ItemMeta im = it.getItemMeta();
                            if (im != null && im.hasDisplayName())
                                itemName = im.getDisplayName();
                            else
                                itemName = prettifyMaterialName(it.getType().name());
                        }
                    } catch (Exception ignored) {
                    }

                    String msg = color("&a" + buyer.getName() + " &7bought your " + itemName + " &7for &a$"
                            + abbreviatePrice(price));
                    try {
                        seller.sendMessage(msg);
                    } catch (Exception ignored) {
                    }
                    try {
                        seller.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(msg));
                    } catch (Throwable ignored) {
                    }
                    try {
                        seller.playSound(seller.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }

        auctionManager.removeAuction(ai);
        auctionManager.removeAuctionFromPlayerDB(ai);

        refreshGlobalInventories();
        openAuctionGUI(buyer, 1);

        try {
            buyer.playSound(buyer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        } catch (Exception ignored) {
        }
    }

    private int getSpaceFor(Inventory inv, ItemStack item) {
        int space = 0;
        int maxStack = item.getMaxStackSize();
        for (ItemStack i : inv.getStorageContents()) {
            if (i == null || i.getType() == Material.AIR) {
                space += maxStack;
            } else if (i.isSimilar(item)) {
                space += (maxStack - i.getAmount());
            }
        }
        return space;
    }

    private void sendInventoryFull(Player p) {
        String msg = color("&cYour inventory is full.");
        try {
            p.sendMessage(msg);
        } catch (Exception ignored) {
        }
        try {
            p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                    new net.md_5.bungee.api.chat.TextComponent(msg));
        } catch (Throwable ignored) {
        }
        try {
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        } catch (Exception ignored) {
        }
    }

    private double parsePrice(String s) throws NumberFormatException {
        if (s == null)
            throw new NumberFormatException();
        String in = s.trim().toLowerCase();
        if (in.isEmpty())
            throw new NumberFormatException();
        in = in.replace("$", "").replace(",", "");

        double multiplier = 1.0;
        char last = in.charAt(in.length() - 1);
        if (last == 'k' || last == 'm' || last == 'b' || last == 't') {
            in = in.substring(0, in.length() - 1);
            switch (last) {
                case 'k' -> multiplier = 1_000D;
                case 'm' -> multiplier = 1_000_000D;
                case 'b' -> multiplier = 1_000_000_000D;
                case 't' -> multiplier = 1_000_000_000_000D;
            }
        }

        double base = Double.parseDouble(in);
        return base * multiplier;
    }

    // FIX: Helper method to find auction by ID
    private AuctionItem findAuctionById(int id) {
        try {
            for (AuctionItem a : auctionManager.getAllAuctions()) {
                if (a != null && a.getId() == id) {
                    return a;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void refreshGlobalInventories() {
    }

}