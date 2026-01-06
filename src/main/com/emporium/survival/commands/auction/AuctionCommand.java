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
import org.bukkit.Sound;
import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionCommand implements CommandExecutor, Listener {

    private final AuctionManager auctionManager;
    private final java.util.Map<java.util.UUID, SortType> sortPreferences = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, FilterType> filterPreferences = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, PendingSale> pendingSales = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, PendingPurchase> pendingPurchases = new java.util.HashMap<>();
    private final ConcurrentHashMap<Inventory, List<AuctionItem>> trackedInventories = new ConcurrentHashMap<>();

    private static class PendingSale {
        public final ItemStack item;
        public final double price;
        public PendingSale(ItemStack item, double price) {
            this.item = item;
            this.price = price;
        }
    }

    private static class PendingPurchase {
        public final AuctionItem item;
        public final Inventory sourceInventory;
        public final int slot;
        public PendingPurchase(AuctionItem item, Inventory sourceInventory, int slot) {
            this.item = item; this.sourceInventory = sourceInventory; this.slot = slot;
        }
    }

    public AuctionCommand(AuctionManager auctionManager) {
        this.auctionManager = auctionManager;
        // Schedule a repeating task to update time-left lore in tracked inventories every second
        try {
            org.bukkit.plugin.Plugin pl = auctionManager.getPlugin();
            if (pl != null) {
                Bukkit.getScheduler().runTaskTimer(pl, () -> {
                    try {
                        for (java.util.Map.Entry<Inventory, List<AuctionItem>> e : trackedInventories.entrySet()) {
                            Inventory inv = e.getKey();
                            List<AuctionItem> items = e.getValue();
                            if (inv == null || items == null) continue;
                            for (int i = 0; i < items.size(); i++) {
                                try {
                                    AuctionItem ai = items.get(i);
                                    ItemStack disp = createDisplayItem(ai);
                                    try {
                                        boolean isYourItemsInv = false;
                                        for (org.bukkit.entity.HumanEntity he : inv.getViewers()) {
                                            try {
                                                if (!(he instanceof Player)) continue;
                                                String openTitle = null;
                                                try { openTitle = he.getOpenInventory().getTitle(); } catch (Exception ignored) {}
                                                if (openTitle != null && openTitle.equals(color("&8ᴀᴜᴄᴛɪᴏɴ -> ʏᴏᴜʀ ɪᴛᴇᴍѕ"))) { isYourItemsInv = true; break; }
                                            } catch (Exception ignored) {}
                                        }
                                        if (isYourItemsInv) {
                                            ItemMeta dm = disp.getItemMeta();
                                            java.util.List<String> lore = (dm != null && dm.hasLore()) ? new ArrayList<>(dm.getLore()) : new ArrayList<>();
                                            if (lore == null) lore = new ArrayList<>();
                                            // Ensure we don't add duplicate hint lines
                                            String hint = color("&7(click to cancel)");
                                            if (lore.isEmpty() || !lore.get(lore.size()-1).equals(hint)) {
                                                lore.add(hint);
                                                if (dm != null) { dm.setLore(lore); disp.setItemMeta(dm); }
                                            }
                                        }
                                    } catch (Exception ignored) {}
                                    inv.setItem(i, disp);
                                } catch (Exception ignored) {}
                            }
                        }
                    } catch (Exception ignored) {}
                }, 20L, 20L);
            }
        } catch (Exception ignored) {}
    }

    private enum SortType {
        HIGHEST_PRICE,
        LOWEST_PRICE,
        LAST_LISTED,
        RECENTLY_LISTED
    }

    private enum FilterType {
        ALL("All"),
        BLOCKS("Blocks"),
        TOOLS("Tools"),
        FOOD("Food"),
        COMBAT("Combat"),
        POTIONS("Potions"),
        BOOKS("Books"),
        INGREDIENTS("Ingredients"),
        UTILITIES("Utilities");

        private final String display;
        FilterType(String display) { this.display = display; }
        public String getDisplay() { return display; }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        
        try {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Only players can use this command.");
                return true;
            }

            // Case 1: /auction sell <price>
            if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                handleSell(player, args[1]);
                return true;
            }

            // Case 2: /auction (opens page 1)
            openAuctionGUI(player, 1);
            return true;
        } catch (Exception e) {
            try {
                if (sender instanceof Player p) p.sendMessage(ChatColor.RED + "An internal error occurred while executing the auction command.");
            } catch (Exception ignored) {}
            e.printStackTrace();
            return true;
        }
    }

    private void handleSell(Player player, String priceStr) {
        ItemStack item = player.getInventory().getItemInMainHand();
        
        // Validation: Must hold an item
        if (item == null || item.getType() == Material.AIR) {
            return;
        }
        double price;
        try {
            price = parsePrice(priceStr);
            if (price <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Invalid price. Usage: /auction sell <price> (e.g. 1k, 1m)");
            return;
        }

        // Disallow selling of ignored materials from config
        try {
            if (auctionManager.isIgnoredMaterial(item.getType())) {
                player.sendMessage(ChatColor.RED + "You cannot sell that item on the auction.");
                return;
            }
        } catch (Exception ignored) {}

        // Create a pending sale and open a confirm GUI. The item is only removed
        // from the player's inventory when they confirm the listing.
        ItemStack clone = item.clone();
        pendingSales.put(player.getUniqueId(), new PendingSale(clone, price));
        openConfirmListingGUI(player, clone, price);
    }

    public void openAuctionGUI(Player player, int page) {
        openAuctionGUI(player, page, null);
    }

    public void openAuctionGUI(Player player, int page, String searchTerm) {
        int totalPages = auctionManager.getTotalPages();
        if (totalPages == 0) totalPages = 1;
        
        // Clamp page numbers
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        // Create GUI (54 slots = Double Chest size)
        Inventory gui = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ (Page " + page + ")");

        List<AuctionItem> allAuctions = new ArrayList<>(auctionManager.getAllAuctions());

        // Apply search term filter if provided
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
            // Recompute total pages after filtering
            totalPages = Math.max(1, (int) Math.ceil(allAuctions.size() / 45.0));
            if (page > totalPages) page = totalPages;
        }

        // Apply per-player sorting preference
        SortType sort = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);
        // Apply per-player filter preference
        FilterType filter = filterPreferences.getOrDefault(player.getUniqueId(), FilterType.ALL);
        if (filter != FilterType.ALL) {
            allAuctions.removeIf(a -> !matchesFilter(a, filter));
            // Recompute total pages after filtering
            totalPages = Math.max(1, (int) Math.ceil(allAuctions.size() / 45.0));
            if (page > totalPages) page = totalPages;
        }
        switch (sort) {
            case HIGHEST_PRICE -> allAuctions.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
            case LOWEST_PRICE -> allAuctions.sort((a, b) -> Double.compare(a.getPrice(), b.getPrice()));
            case LAST_LISTED -> allAuctions.sort((a, b) -> Long.compare(a.getPostedAt(), b.getPostedAt()));
            case RECENTLY_LISTED -> allAuctions.sort((a, b) -> Long.compare(b.getPostedAt(), a.getPostedAt()));
        }
        
        // Calculate which items to show based on page
        // 45 items per page (Rows 1-5), Row 6 is for navigation
        int startIndex = (page - 1) * 45;
        int endIndex = Math.min(startIndex + 45, allAuctions.size());

        int slotIndex = 0;
        for (int i = startIndex; i < endIndex; i++) {
            gui.setItem(slotIndex, createDisplayItem(allAuctions.get(i)));
            slotIndex++;
        }

        // Track this inventory for live countdown updates
        List<AuctionItem> shown = new ArrayList<>();
        for (int i = startIndex; i < endIndex; i++) shown.add(allAuctions.get(i));
        trackedInventories.put(gui, shown);

        // --- Navigation Buttons (Row 6) ---
        
        // Previous Page Arrow (Slot 45) - show only if page > 1
        if (page > 1) {
            gui.setItem(45, createArrow("&aʙᴀᴄᴋ", "&fClick to go to the previous page"));
        }

        // Next Page Arrow (Slot 53) - show if there are more items beyond this page
        if (endIndex < allAuctions.size() || page < totalPages) {
            gui.setItem(53, createArrow("&aɴᴇхᴛ", "&fClick to go to the next page"));
        }

        // Bottom controls (sort/filter/refresh/search/your items)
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
        if (lore == null) lore = new ArrayList<>();

        // Add Auction Info to Lore (preserve existing lore and enchantments)
        // Price (abbreviated)
        lore.add(ChatColor.WHITE + "Price: " + ChatColor.GREEN + "$" + abbreviatePrice(auction.getPrice()));
        // Seller
        lore.add(ChatColor.WHITE + "Seller: " + ChatColor.GREEN + auction.getOwnerName());
        // Time left
        long exp = auctionManager.getExpirationMillis();
        String timeLeft = "Never";
        if (exp > 0) {
            long now = System.currentTimeMillis();
            long end = auction.getPostedAt() + exp;
            long remaining = Math.max(0L, end - now);
            timeLeft = formatDuration(remaining);
        }
        lore.add(ChatColor.WHITE + "Time Left: " + ChatColor.GREEN + timeLeft);

        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private String abbreviatePrice(double price) {
        if (price < 1000) {
            if (price == (long) price) return String.format("%d", (long) price);
            return String.format("%.2f", price);
        }
        final String[] suffix = new String[]{"k", "M", "B", "T"};
        double value = price;
        int idx = -1;
        while (value >= 1000 && idx < suffix.length - 1) {
            value /= 1000.0;
            idx++;
        }
        if (idx == -1) return String.format("%.2f", price);
        if (value == (long) value) return String.format("%d%s", (long) value, suffix[idx]);
        return String.format("%.1f%s", value, suffix[idx]);
    }

    private String formatDuration(long millis) {
        if (millis <= 0) return "0s";
        long seconds = millis / 1000;
        long days = seconds / 86400; seconds %= 86400;
        long hours = seconds / 3600; seconds %= 3600;
        long minutes = seconds / 60; seconds %= 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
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

    private ItemStack createSortItem(Player player) {
        ItemStack item = new ItemStack(Material.HOPPER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatColor.GREEN + "ѕᴏʀᴛ");

        SortType selected = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);

        java.util.List<String> lore = new ArrayList<>();
        // Highest Price
        lore.add((selected == SortType.HIGHEST_PRICE ? ChatColor.GREEN : ChatColor.WHITE) + "• Highest Price");
        // Lowest Price
        lore.add((selected == SortType.LOWEST_PRICE ? ChatColor.GREEN : ChatColor.WHITE) + "• Lowest Price");
        // Last Listed
        lore.add((selected == SortType.LAST_LISTED ? ChatColor.GREEN : ChatColor.WHITE) + "• Last Listed");
        // Recently Listed
        lore.add((selected == SortType.RECENTLY_LISTED ? ChatColor.GREEN : ChatColor.WHITE) + "• Recently Listed");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createFilterItem(Player player) {
        ItemStack item = new ItemStack(Material.CAULDRON);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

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
        if (meta == null) return item;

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
        if (meta == null) return item;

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
        if (meta == null) return item;

        meta.setDisplayName(ChatColor.GREEN + "ʏᴏᴜʀ ɪᴛᴇᴍѕ");
        java.util.List<String> lore = new ArrayList<>();
        lore.add(ChatColor.WHITE + "Click to view the items you have listed");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean matchesFilter(AuctionItem a, FilterType f) {
        if (f == FilterType.ALL) return true;
        if (a == null || a.getItem() == null) return false;
        Material m = a.getItem().getType();
        String name = m.name();
        try {
            switch (f) {
                case BLOCKS:
                    try { return m.isBlock(); } catch (Throwable ignored) {}
                    return name.endsWith("_BLOCK") || name.endsWith("_PLANKS") || name.endsWith("_ORE") || name.contains("WOOD") || name.contains("STONE") || name.contains("DIRT") || name.contains("GRASS");
                case TOOLS:
                    return name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE") || name.equals("SHEARS") || name.equals("FISHING_ROD") || name.equals("FLINT_AND_STEEL");
                case FOOD:
                    return name.contains("COOKED_") || name.contains("RAW_") || name.equals("BREAD") || name.equals("CARROT") || name.equals("POTATO") || name.contains("FISH") || name.contains("MEAT") || name.equals("APPLE") || name.endsWith("_STEAK");
                case COMBAT:
                    return name.endsWith("_SWORD") || name.equals("BOW") || name.equals("CROSSBOW") || name.equals("TRIDENT") || name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS") || name.equals("SHIELD") || name.equals("ARROW");
                case POTIONS:
                    return name.contains("POTION") || name.startsWith("SPLASH_") || name.startsWith("LINGERING_") || name.equals("TIPPED_ARROW");
                case BOOKS:
                    return name.contains("BOOK") || name.equals("BOOK_AND_QUILL");
                case INGREDIENTS:
                    return name.contains("INGOT") || name.contains("NUGGET") || name.equals("DIAMOND") || name.equals("EMERALD") || name.equals("COAL") || name.equals("REDSTONE") || name.equals("LAPIS_LAZULI") || name.equals("QUARTZ");
                case UTILITIES:
                    return name.equals("BUCKET") || name.endsWith("_BUCKET") || name.equals("COMPASS") || name.equals("CLOCK") || name.equals("TORCH") || name.equals("FURNACE") || name.equals("CHEST") || name.equals("HOPPER");
            }
        } catch (Exception ignored) {}
        return false;
    }

    public void openYourItemsGUI(Player player, int page) {
        java.util.List<AuctionItem> all = auctionManager.getPlayerAuctions(player.getUniqueId());

        // Apply per-player filter preference (still honored)
        FilterType filter = filterPreferences.getOrDefault(player.getUniqueId(), FilterType.ALL);
        if (filter != FilterType.ALL) {
            all.removeIf(a -> !matchesFilter(a, filter));
        }

        // Apply per-player sorting preference
        SortType sort = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);
        switch (sort) {
            case HIGHEST_PRICE -> all.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
            case LOWEST_PRICE -> all.sort((a, b) -> Double.compare(a.getPrice(), b.getPrice()));
            case LAST_LISTED -> all.sort((a, b) -> Long.compare(a.getPostedAt(), b.getPostedAt()));
            case RECENTLY_LISTED -> all.sort((a, b) -> Long.compare(b.getPostedAt(), a.getPostedAt()));
        }

        // Use a single chest GUI (27 slots) and do NOT paginate — show up to 27 items
        Inventory gui = Bukkit.createInventory(null, 27, color("&8ᴀᴜᴄᴛɪᴏɴ -> ʏᴏᴜʀ ɪᴛᴇᴍѕ"));

        int max = Math.min(27, all.size());
        for (int i = 0; i < max; i++) {
            ItemStack disp = createDisplayItem(all.get(i));
            ItemMeta dm = disp.getItemMeta();
            java.util.List<String> lore = (dm != null && dm.hasLore()) ? new ArrayList<>(dm.getLore()) : new ArrayList<>();
            if (lore == null) lore = new ArrayList<>();
            lore.add(color("&7(click to cancel)"));
            if (dm != null) { dm.setLore(lore); disp.setItemMeta(dm); }
            gui.setItem(i, disp);
        }

        // Track this inventory for live countdown updates
        List<AuctionItem> shown = new ArrayList<>();
        for (int i = 0; i < max; i++) shown.add(all.get(i));
        trackedInventories.put(gui, shown);

        player.openInventory(gui);
    }

    public void openConfirmListingGUI(Player player, ItemStack item, double price) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ");

        // Intentionally leave non-interactive slots empty so only the
        // Cancel / Item / Confirm buttons are visible.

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
        if (lore == null) lore = new ArrayList<>();
        lore.add(color("&fYou're going to sell"));
        lore.add(color("&fthis item for &a$" + abbreviatePrice(price)));
        if (dm != null) { dm.setLore(lore); display.setItemMeta(dm); }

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
        if (lore == null) lore = new ArrayList<>();
        lore.add(" ");
        lore.add(color("&fPrice: &a$" + abbreviatePrice(ai.getPrice())));
        lore.add(color("&fSeller: &a" + ai.getOwnerName()));
        // Time left
        long exp = auctionManager.getExpirationMillis();
        if (exp > 0) {
            long now = System.currentTimeMillis();
            long end = ai.getPostedAt() + exp;
            long remaining = Math.max(0L, end - now);
            lore.add(color("&fTime Left: &a" + formatDuration(remaining)));
        } else {
            lore.add(color("&fTime Left: &aNever"));
        }
        if (dm != null) { dm.setLore(lore); display.setItemMeta(dm); }

        gui.setItem(11, cancel);
        gui.setItem(13, display);
        gui.setItem(15, confirm);

        player.openInventory(gui);
    }

    private void openAnvilSearch(Player player) {
        Inventory anvil = Bukkit.createInventory(null, InventoryType.ANVIL, ChatColor.DARK_GRAY + "Search");
        ItemStack paper = new ItemStack(Material.PAPER);
        ItemMeta m = paper.getItemMeta();
        if (m != null) {
            m.setDisplayName("Search");
            paper.setItemMeta(m);
        }
        anvil.setItem(0, paper);
        player.openInventory(anvil);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (title == null) return;

        // Confirm listing GUI handling
        if (title.startsWith(ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ")) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null) return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory())) return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

            Player p = (Player) event.getWhoClicked();
            java.util.UUID uid = p.getUniqueId();
            int slot = event.getSlot();

            // Cancel
            if (slot == 11) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                pendingSales.remove(uid);
                p.closeInventory();
                return;
            }

            // Confirm
            if (slot == 15) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                PendingSale ps = pendingSales.remove(uid);
                if (ps == null) {
                    p.sendMessage(ChatColor.RED + "No pending listing found.");
                    p.closeInventory();
                    return;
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

                auctionManager.addAuction(uid, p.getName(), ps.item, ps.price);
                p.closeInventory();
                return;
            }
        }

        // Confirm purchase GUI handling
        if (title.equals(color("&8ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ"))) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null) return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory())) return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

            Player p = (Player) event.getWhoClicked();
            java.util.UUID uid = p.getUniqueId();
            int slot = event.getSlot();

            // Cancel
            if (slot == 11) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                pendingPurchases.remove(uid);
                p.closeInventory();
                return;
            }

            // Confirm
            if (slot == 15) {
                playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON);
                PendingPurchase pp = pendingPurchases.remove(uid);
                if (pp == null) {
                    p.sendMessage(ChatColor.RED + "No pending purchase found.");
                    p.closeInventory();
                    return;
                }

                // Verify the auction still exists by ID
                boolean exists = false;
                try {
                    for (AuctionItem a : auctionManager.getAllAuctions()) {
                        if (a.getId() == pp.item.getId()) { exists = true; break; }
                    }
                } catch (Exception ignored) {}
                if (!exists) {
                    try { p.sendMessage(ChatColor.RED + "This item was already bought."); } catch (Exception ignored) {}
                    try { p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "This item was already bought.")); } catch (Throwable ignored) {}
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
                    p.closeInventory();
                    return;
                }

                // Proceed with purchase
                try { processAuctionPurchase(p, pp.item, pp.slot, pp.sourceInventory); } catch (Exception ignored) {}
                p.closeInventory();
                return;
            }
        }

        if (!title.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")) return;

        event.setCancelled(true);

        if (event.getClickedInventory() == null) return;
        if (!event.getClickedInventory().equals(event.getView().getTopInventory())) return;

        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();

        // Parse current page from title
        int page = 1;
        try {
            String stripped = ChatColor.stripColor(title);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Page (\\d+)").matcher(stripped);
            if (m.find()) page = Integer.parseInt(m.group(1));
        } catch (Exception ignored) {}

        // Navigation
        if (slot == 45) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openAuctionGUI(player, Math.max(1, page - 1));
            return;
        }
        if (slot == 53) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openAuctionGUI(player, page + 1);
            return;
        }

        // If clicking a listed item in the main auction GUI, ensure it still
        // exists in the central DB (was not just bought). If it's missing,
        // notify the buyer and play villager-no.
        try {
            Inventory top = event.getView().getTopInventory();
            List<AuctionItem> list = trackedInventories.get(top);
            if (list != null && slot >= 0 && slot < list.size()) {
                AuctionItem clicked = list.get(slot);
                if (clicked != null) {
                    boolean exists = false;
                    for (AuctionItem a : auctionManager.getAllAuctions()) {
                        if (a.getId() == clicked.getId()) { exists = true; break; }
                    }
                    if (!exists) {
                        try { player.sendMessage(ChatColor.RED + "This item was already bought."); } catch (Exception ignored) {}
                        try { player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "This item was already bought.")); } catch (Throwable ignored) {}
                        try { player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
                        return;
                    }
                }
            }
        } catch (Exception ignored) {}

        // If this was a click on a listed item in the main auction GUI, handle purchase
        try {
            Inventory top = event.getView().getTopInventory();
            List<AuctionItem> list = trackedInventories.get(top);
            if (list != null && slot >= 0 && slot < list.size()) {
                AuctionItem clicked = list.get(slot);
                if (clicked != null) {
                    Player buyer = (Player) event.getWhoClicked();
                    // Do not allow buying your own item
                    try {
                        if (clicked.getOwnerUUID() != null && clicked.getOwnerUUID().equals(buyer.getUniqueId())) {
                            try { buyer.sendMessage(ChatColor.YELLOW + "You cannot buy your own listing."); } catch (Exception ignored) {}
                            return;
                        }
                    } catch (Exception ignored) {}

                    // Verify still exists in central DB by ID
                    boolean exists = false;
                    for (AuctionItem a : auctionManager.getAllAuctions()) {
                        if (a.getId() == clicked.getId()) { exists = true; break; }
                    }
                    if (!exists) {
                        try { buyer.sendMessage(ChatColor.RED + "This item was already bought."); } catch (Exception ignored) {}
                        try { buyer.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "This item was already bought.")); } catch (Throwable ignored) {}
                        try { buyer.playSound(buyer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
                        return;
                    }

                    // Open confirm purchase GUI (store pending purchase)
                    try {
                        pendingPurchases.put(buyer.getUniqueId(), new PendingPurchase(clicked, top, slot));
                        openConfirmPurchaseGUI(buyer, clicked);
                    } catch (Exception ignored) {}
                    return;
                }
            }
        } catch (Exception ignored) {}

        // Handle clicks in the "Your Items" GUI: cancel (return) listing to owner
        String strippedTitle = ChatColor.stripColor(title);
        boolean isYourItems = strippedTitle.toLowerCase().contains("your items") || title.equals(color("&8ᴀᴜᴄᴛɪᴏɴ -> ʏᴏᴜʀ ɪᴛᴇᴍѕ"));
        if (isYourItems) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null) return;
            if (!event.getClickedInventory().equals(event.getView().getTopInventory())) return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

            Inventory top = event.getView().getTopInventory();
            List<AuctionItem> list = trackedInventories.get(top);
            if (list == null) return;

            if (slot >= 0 && slot < list.size()) {
                AuctionItem ai = list.get(slot);
                if (ai == null) return;

                Player p = (Player) event.getWhoClicked();
                // Check central DB/cache to ensure the auction still exists (not already bought)
                boolean existsInCentral = false;
                try {
                    for (AuctionItem central : auctionManager.getAllAuctions()) {
                        try {
                            if (central.getOwnerUUID() != null && ai.getOwnerUUID() != null
                                    && central.getOwnerUUID().equals(ai.getOwnerUUID())
                                    && central.getPostedAt() == ai.getPostedAt()
                                    && Double.compare(central.getPrice(), ai.getPrice()) == 0) {
                                existsInCentral = true; break;
                            }
                        } catch (Exception ignored) {}
                    }
                } catch (Exception ignored) {}
                if (!existsInCentral) {
                    try { p.sendMessage(ChatColor.RED + "This item was already bought."); } catch (Exception ignored) {}
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "This item was already bought."));
                    } catch (Throwable ignored) {}
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
                    return;
                }

                // Try to return item to player's inventory
                ItemStack toReturn = ai.getItem().clone();
                java.util.Map<Integer, ItemStack> leftover = p.getInventory().addItem(toReturn);
                if (leftover != null && !leftover.isEmpty()) {
                    // Inventory full: show chat and actionbar and sound
                    try { p.sendMessage(ChatColor.RED + "Your inventory is full. Cannot cancel listing."); } catch (Exception ignored) {}
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "Your inventory is full."));
                    } catch (Throwable ignored) {}
                    try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
                    return;
                }

                // Remove from central DB and cache
                auctionManager.removeAuction(ai);
                // Remove from player's per-player DB as well
                auctionManager.removeAuctionFromPlayerDB(ai);

                // Refresh any open auction GUIs that may still display this item
                try { refreshTrackedInventoriesForAuction(ai); } catch (Exception ignored) {}

                // Update tracked list and inventory display
                list.remove(slot);
                try { top.setItem(slot, null); } catch (Exception ignored) {}
            }
            return;
        }

        // Sort button clicked: cycle sort order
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
            openAuctionGUI(player, page);
            return;
        }

        // Filter button clicked: cycle filter options
        if (slot == 48) {
            java.util.UUID uid = player.getUniqueId();
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            FilterType current = filterPreferences.getOrDefault(uid, FilterType.ALL);
            FilterType[] vals = FilterType.values();
            int idx = java.util.Arrays.asList(vals).indexOf(current);
            int nextIdx = (idx + 1) % vals.length;
            FilterType next = vals[nextIdx];
            filterPreferences.put(uid, next);
            openAuctionGUI(player, page);
            return;
        }

        // Refresh / Auction button clicked (slot 49)
        if (slot == 49) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openAuctionGUI(player, page);
            return;
        }

        // Your Items button clicked (slot 51)
        if (slot == 51) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openYourItemsGUI(player, 1);
            return;
        }

        // Search button clicked (slot 50) -> open Anvil input
        if (slot == 50) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
            openAnvilSearch(player);
            return;
        }

        // Handle anvil search input
        if (title.equals(ChatColor.DARK_GRAY + "Search")) {
            event.setCancelled(true);
            if (event.getAction() == InventoryAction.PICKUP_ALL && slot == 2) {
                ItemStack current = event.getCurrentItem();
                if (current != null && current.hasItemMeta() && current.getItemMeta().hasDisplayName()) {
                    String term = current.getItemMeta().getDisplayName();
                    player.closeInventory();
                    openAuctionGUI(player, 1, term);
                }
            }
            return;
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        String title = event.getView().getTitle();
        if (title == null) return;
        // If closing the confirm-listing GUI, cancel the pending sale
        if (title.startsWith(ChatColor.DARK_GRAY + "ᴄᴏɴꜰɪʀᴍ ʟɪѕᴛɪɴɢ")) {
            try {
                Player p = (Player) event.getPlayer();
                pendingSales.remove(p.getUniqueId());
            } catch (Exception ignored) {}
            return;
        }

        // If closing the confirm-purchase GUI, cancel the pending purchase
        if (title.equals(color("&8ᴄᴏɴꜰɪʀᴍ ᴘᴜʀᴄʜᴀѕᴇ"))) {
            try {
                Player p = (Player) event.getPlayer();
                pendingPurchases.remove(p.getUniqueId());
            } catch (Exception ignored) {}
            return;
        }
        // If closing the 'Your Items' chest GUI, reopen the main auction GUI
        String yourItemsTitle = color("&8ᴀᴜᴄᴛɪᴏɴ -> ʏᴏᴜʀ ɪᴛᴇᴍѕ");
        if (title.equals(yourItemsTitle)) {
            try {
                Inventory top = event.getView().getTopInventory();
                trackedInventories.remove(top);
            } catch (Exception ignored) {}

            Player p = (Player) event.getPlayer();
            org.bukkit.plugin.Plugin pl = Bukkit.getPluginManager().getPlugin("EmporiumSurvival");
            if (pl != null) {
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    try { openAuctionGUI(p, 1); } catch (Exception ignored) {}
                }, 1L);
            } else {
                try { openAuctionGUI(p, 1); } catch (Exception ignored) {}
            }
            return;
        }
        if (!title.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")) return;

        // Unregister tracked inventory so updater stops updating it
        try {
            Inventory top = event.getView().getTopInventory();
            trackedInventories.remove(top);
        } catch (Exception ignored) {}

        // Delay clearing preferences one tick — if the player immediately reopens
        // the auction GUI (e.g. by our click handler), the reopened inventory
        // will be detected and we won't clear the selection. Only clear when
        // the player truly closes the GUI.
        Player p = (Player) event.getPlayer();
        org.bukkit.plugin.Plugin pl = Bukkit.getPluginManager().getPlugin("EmporiumSurvival");
        if (pl == null) {
            // fallback: clear immediately
            try { sortPreferences.remove(p.getUniqueId()); filterPreferences.remove(p.getUniqueId()); } catch (Exception ignored) {}
            return;
        }

        Bukkit.getScheduler().runTaskLater(pl, () -> {
            try {
                String openTitle = null;
                try { openTitle = p.getOpenInventory().getTitle(); } catch (Exception ignored) {}
                if (openTitle == null || !openTitle.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")) {
                    sortPreferences.remove(p.getUniqueId());
                    filterPreferences.remove(p.getUniqueId());
                }
            } catch (Exception ignored) {}
        }, 1L);
    }

    private void playSound(Player p, Sound s) {
        try { p.playSound(p.getLocation(), s, 1f, 1f); } catch (Exception ignored) {}
    }

    private void processAuctionPurchase(Player buyer, AuctionItem ai, int slot, Inventory topInventory) {
        if (buyer == null || ai == null) return;

        // Get economy provider via Vault
        net.milkbowl.vault.economy.Economy econ = null;
        try {
            var reg = Bukkit.getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            if (reg != null) econ = reg.getProvider();
        } catch (Throwable ignored) {}

        double price = ai.getPrice();
        if (econ == null) {
            buyer.sendMessage(ChatColor.RED + "Economy unavailable. Cannot purchase.");
            playSound(buyer, Sound.ENTITY_VILLAGER_NO);
            return;
        }

        if (!econ.has(buyer, price)) {
            try { buyer.sendMessage(ChatColor.RED + "You do not have enough money to buy this item."); } catch (Exception ignored) {}
            try { buyer.playSound(buyer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
            return;
        }

        // Check inventory space before performing transaction
        ItemStack toGive = ai.getItem().clone();
        int spaceAvailable = getSpaceFor(buyer.getInventory(), toGive);
        if (spaceAvailable <= 0) {
            sendInventoryFull(buyer);
            return;
        }

        // Proceed with transaction: withdraw then deposit then give item
        try {
            econ.withdrawPlayer(buyer, price);
        } catch (Exception ignored) {}

        try {
            org.bukkit.OfflinePlayer seller = Bukkit.getOfflinePlayer(ai.getOwnerUUID());
            econ.depositPlayer(seller, price);
        } catch (Exception ignored) {}

        // Give item
        try { buyer.getInventory().addItem(toGive); } catch (Exception ignored) {}

        // Remove auction from central DB and player DB
        auctionManager.removeAuction(ai);
        auctionManager.removeAuctionFromPlayerDB(ai);

        // Refresh tracked inventories and remove item from this inventory
        try { refreshTrackedInventoriesForAuction(ai); } catch (Exception ignored) {}
        try { List<AuctionItem> list = trackedInventories.get(topInventory); if (list != null) { list.remove(slot); topInventory.setItem(slot, null); } } catch (Exception ignored) {}

        // Do not send success chat (per request). Play success sound only.
        try { buyer.playSound(buyer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f); } catch (Exception ignored) {}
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
        try { p.sendMessage(msg); } catch (Exception ignored) {}
        try { p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(msg)); } catch (Throwable ignored) {}
        try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); } catch (Exception ignored) {}
    }

    private double parsePrice(String s) throws NumberFormatException {
        if (s == null) throw new NumberFormatException();
        String in = s.trim().toLowerCase();
        if (in.isEmpty()) throw new NumberFormatException();
        // Remove common decorations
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

    private void refreshTrackedInventoriesForAuction(AuctionItem ai) {
        if (ai == null) return;
        try {
            for (java.util.Map.Entry<Inventory, List<AuctionItem>> e : trackedInventories.entrySet()) {
                Inventory inv = e.getKey();
                List<AuctionItem> items = e.getValue();
                if (inv == null || items == null) continue;
                boolean contains = false;
                for (AuctionItem a : items) {
                    if (a != null && a.getId() == ai.getId()) { contains = true; break; }
                }
                if (!contains) continue;

                // Refresh the GUI for each viewer of this inventory so the removed
                // auction no longer appears (reopens inventory and rebuilds content).
                for (org.bukkit.entity.HumanEntity he : inv.getViewers()) {
                    try {
                        if (!(he instanceof Player)) continue;
                        Player viewer = (Player) he;
                        String title = null;
                        try { title = viewer.getOpenInventory().getTitle(); } catch (Exception ignored) {}
                        int page = 1;
                        if (title != null) {
                            try {
                                String stripped = ChatColor.stripColor(title);
                                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Page (\\d+)").matcher(stripped);
                                if (m.find()) page = Integer.parseInt(m.group(1));
                            } catch (Exception ignored) {}
                        }
                        openAuctionGUI(viewer, page);
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }
}