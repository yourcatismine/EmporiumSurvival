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

public class AuctionCommand implements CommandExecutor, Listener {

    private final AuctionManager auctionManager;
    private final java.util.Map<java.util.UUID, SortType> sortPreferences = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, FilterType> filterPreferences = new java.util.HashMap<>();

    public AuctionCommand(AuctionManager auctionManager) {
        this.auctionManager = auctionManager;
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
            player.sendMessage(ChatColor.RED + "You must be holding an item to sell it.");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(priceStr);
            if (price <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Invalid price. Usage: /auction sell <price>");
            return;
        }

        // Add to Database via Manager
        // Note: We clone the item so we save exactly what they held, even if we clear it next line
        auctionManager.addAuction(player.getUniqueId(), player.getName(), item.clone(), price);
        
        // Remove item from inventory
        player.getInventory().setItemInMainHand(null);
        
        player.sendMessage(ChatColor.GREEN + "Item listed on auction for $" + price + "!");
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

        // --- Navigation Buttons (Row 6) ---
        
        // Previous Page Arrow (Slot 45)
        if (page > 1) {
            gui.setItem(45, createArrow("PREVIOUS", "Click to go to the previous page"));
        }
        
        // Next Page Arrow (Slot 53)
        if (page < totalPages) {
            gui.setItem(53, createArrow("NEXT", "Click to go to the next page"));
        }

        // Sort button (Slot 47)
        gui.setItem(47, createSortItem(player));
        // Filter button (Slot 48)
        gui.setItem(48, createFilterItem(player));
        // Refresh / Auction button (Slot 49)
        gui.setItem(49, createRefreshItem(player));
        // Search button (Slot 50)
        gui.setItem(50, createSearchItem(player));
        // Your Items button (Slot 51)
        gui.setItem(51, createYourItemsItem(player));

        player.openInventory(gui);
    }

    private ItemStack createDisplayItem(AuctionItem auction) {
        ItemStack display = auction.getItem().clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = (meta != null && meta.hasLore()) ? meta.getLore() : new ArrayList<>();
        
        if (lore == null) lore = new ArrayList<>();

        // Add Auction Info to Lore
        lore.add(" ");
        lore.add(ChatColor.DARK_GRAY + "------------------------");
        lore.add(ChatColor.GRAY + "Seller: " + ChatColor.WHITE + auction.getOwnerName());
        lore.add(ChatColor.GRAY + "Price: " + ChatColor.GREEN + "$" + String.format("%.2f", auction.getPrice()));
        lore.add(ChatColor.DARK_GRAY + "------------------------");
        lore.add(" ");
        lore.add(ChatColor.YELLOW + "Click to purchase!");
        
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack createArrow(String name, String lore) {
        ItemStack arrow = new ItemStack(Material.ARROW);
        ItemMeta meta = arrow.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.GREEN + name);
            meta.setLore(List.of(ChatColor.GRAY + lore));
            arrow.setItemMeta(meta);
        }
        return arrow;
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

    public void openYourItemsGUI(Player player, int page) {
        java.util.List<AuctionItem> all = new ArrayList<>();
        for (AuctionItem a : auctionManager.getAllAuctions()) {
            if (a.getOwnerUUID().equals(player.getUniqueId())) all.add(a);
        }

        int totalPages = Math.max(1, (int) Math.ceil(all.size() / 45.0));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        Inventory gui = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ - Your Items (Page " + page + ")");

        // Apply per-player sorting preference
        SortType sort = sortPreferences.getOrDefault(player.getUniqueId(), SortType.HIGHEST_PRICE);
        switch (sort) {
            case HIGHEST_PRICE -> all.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
            case LOWEST_PRICE -> all.sort((a, b) -> Double.compare(a.getPrice(), b.getPrice()));
            case LAST_LISTED -> all.sort((a, b) -> Long.compare(a.getPostedAt(), b.getPostedAt()));
            case RECENTLY_LISTED -> all.sort((a, b) -> Long.compare(b.getPostedAt(), a.getPostedAt()));
        }

        int startIndex = (page - 1) * 45;
        int endIndex = Math.min(startIndex + 45, all.size());
        int slotIndex = 0;
        for (int i = startIndex; i < endIndex; i++) {
            gui.setItem(slotIndex++, createDisplayItem(all.get(i)));
        }

        if (page > 1) gui.setItem(45, createArrow("PREVIOUS", "Click to go to the previous page"));
        if (page < totalPages) gui.setItem(53, createArrow("NEXT", "Click to go to the next page"));

        // replicate bottom controls
        gui.setItem(47, createSortItem(player));
        gui.setItem(48, createFilterItem(player));
        gui.setItem(49, createRefreshItem(player));
        gui.setItem(50, createSearchItem(player));
        gui.setItem(51, createYourItemsItem(player));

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
        if (!title.startsWith(ChatColor.DARK_GRAY + "ᴀᴜᴄᴛɪᴏɴ")) return;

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
}