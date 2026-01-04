    package com.emporium.survival.commands.auction;

    import com.emporium.survival.manager.AuctionManager;
    import com.emporium.survival.manager.AuctionItem;
    import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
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

public class AuctionCommand implements CommandExecutor {

    private final AuctionManager auctionManager;

    public AuctionCommand(AuctionManager auctionManager) {
        this.auctionManager = auctionManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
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
        int totalPages = auctionManager.getTotalPages();
        if (totalPages == 0) totalPages = 1;
        
        // Clamp page numbers
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        // Create GUI (54 slots = Double Chest size)
        Inventory gui = Bukkit.createInventory(null, 54, "AUCTION (Page " + page + ")");

        List<AuctionItem> allAuctions = auctionManager.getAllAuctions();
        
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
}