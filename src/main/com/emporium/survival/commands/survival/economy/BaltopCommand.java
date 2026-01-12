package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.economy.EmporiumVaultEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.*;

public class BaltopCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private final EmporiumVaultEconomy economy;
    private final Set<UUID> searchMode = Collections.synchronizedSet(new HashSet<>());
    private final Map<UUID, String> activeSearches = Collections.synchronizedMap(new HashMap<>());

    public BaltopCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        Economy econ = plugin.getServer().getServicesManager().getRegistration(Economy.class).getProvider();
        if (econ instanceof EmporiumVaultEconomy) {
            this.economy = (EmporiumVaultEconomy) econ;
        } else {
            this.economy = null;
            plugin.getLogger()
                    .warning("BaltopCommand requires EmporiumVaultEconomy! Currently using: " + econ.getName());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        int page = 1;

        if (economy == null) {
            player.sendMessage(ChatColor.RED + "Top balance feature is currently unavailable.");
            return true;
        }

        openBaltopGui(player, page);
        return true;
    }

    private void openBaltopGui(Player player, int page) {
        openBaltopGui(player, page, null);
    }

    private void openBaltopGui(Player player, int page, String searchTerm) {
        final int finalPage = page;
        final String finalSearch = searchTerm;

        // Asynchronously fetch data
        new BukkitRunnable() {
            @Override
            public void run() {
                int pageSize = 45;
                int offset = (finalPage - 1) * pageSize;
                List<Map.Entry<UUID, Double>> accounts = new ArrayList<>();

                if (finalSearch != null && !finalSearch.isEmpty()) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(finalSearch);
                    if (target != null && (target.hasPlayedBefore() || target.isOnline())) {
                        double bal = economy.getBalance(target);
                        if (bal > 0) {
                            accounts.add(new AbstractMap.SimpleEntry<>(target.getUniqueId(), bal));
                        }
                    }
                } else {
                    accounts = economy.getTopAccounts(pageSize, offset);
                }

                final List<Map.Entry<UUID, Double>> finalAccounts = accounts;

                if (finalAccounts.isEmpty() && finalSearch == null && finalPage > 1) {
                    player.sendMessage(ChatColor.RED + "No more data found for page " + finalPage);
                    return;
                }

                // Sync back to main thread to create and open inventory
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        String title = ChatColor.translateAlternateColorCodes('&',
                                "&8ᴍᴏѕᴛ ᴍᴏɴᴇʏ" + (finalSearch != null ? " (Search)" : " (Page " + finalPage + ")"));
                        Inventory gui = Bukkit.createInventory(new BaltopHolder(), 54, title);

                        int rankStart = offset + 1;
                        if (finalSearch != null) {
                            if (!finalAccounts.isEmpty()) {
                                rankStart = economy.getRank(finalAccounts.get(0).getKey());
                            } else {
                                rankStart = 0; // Won't be used as loop doesn't run
                            }
                        }

                        int displaySlot = 0;
                        for (int i = 0; i < finalAccounts.size(); i++) {
                            // Stop if we run out of display slots (safety)
                            if (displaySlot >= 45)
                                break;

                            Map.Entry<UUID, Double> entry = finalAccounts.get(i);
                            UUID uuid = entry.getKey();
                            double balance = entry.getValue();

                            OfflinePlayer target = Bukkit.getOfflinePlayer(uuid);
                            String name = target.getName();

                            // Filter Unknown/Null names
                            if (name == null || name.equalsIgnoreCase("Unknown")) {
                                continue;
                            }

                            // If searching, rank calculation might be different (lookup rank)
                            int rank = (finalSearch != null) ? economy.getRank(uuid) : (rankStart + i);

                            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                            SkullMeta meta = (SkullMeta) head.getItemMeta();
                            if (meta != null) {
                                meta.setOwningPlayer(target);
                                meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&a" + name));

                                String formattedBalance = formatBalance(balance);
                                List<String> lore = new ArrayList<>();
                                lore.add(ChatColor.translateAlternateColorCodes('&',
                                        "&fMoney: &7$" + formattedBalance + " &a(#" + (rank > 0 ? rank : "?") + ")"));
                                meta.setLore(lore);

                                head.setItemMeta(meta);
                            }
                            gui.setItem(displaySlot++, head);
                        }

                        // Add Refresh Button at Slot 49
                        ItemStack refresh = new ItemStack(Material.EMERALD);
                        org.bukkit.inventory.meta.ItemMeta refreshMeta = refresh.getItemMeta();
                        if (refreshMeta != null) {
                            refreshMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aᴍᴏѕᴛ ᴍᴏɴᴇʏ"));
                            List<String> refreshLore = new ArrayList<>();
                            refreshLore.add(ChatColor.translateAlternateColorCodes('&', "&fClick to refresh"));
                            refreshMeta.setLore(refreshLore);
                            refresh.setItemMeta(refreshMeta);
                        }
                        gui.setItem(49, refresh);

                        // Add User Profile at Slot 48
                        int myRank = economy.getRank(player.getUniqueId());
                        double myBalance = economy.getBalance(player);

                        ItemStack profile = new ItemStack(Material.PLAYER_HEAD);
                        SkullMeta profileMeta = (SkullMeta) profile.getItemMeta();
                        if (profileMeta != null) {
                            profileMeta.setOwningPlayer(player);
                            profileMeta.setDisplayName(
                                    ChatColor.translateAlternateColorCodes('&', "&a" + player.getName()));
                            List<String> profileLore = new ArrayList<>();
                            profileLore.add(ChatColor.translateAlternateColorCodes('&',
                                    "&fMoney: &7$" + formatBalance(myBalance) + " &a(#" + (myRank > 0 ? myRank : "?")
                                            + ")"));
                            profileMeta.setLore(profileLore);
                            profile.setItemMeta(profileMeta);
                        }
                        gui.setItem(48, profile);

                        // Add Search Button at Slot 50
                        ItemStack search = new ItemStack(Material.OAK_SIGN);
                        org.bukkit.inventory.meta.ItemMeta searchMeta = search.getItemMeta();
                        if (searchMeta != null) {
                            searchMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aѕᴇᴀʀᴄʜ"));
                            List<String> searchLore = new ArrayList<>();
                            searchLore
                                    .add(ChatColor.translateAlternateColorCodes('&', "&fClick to search for players"));
                            searchMeta.setLore(searchLore);
                            search.setItemMeta(searchMeta);
                        }
                        gui.setItem(50, search);

                        // Add Navbar Arrows
                        if (finalSearch == null) {
                            if (finalPage > 1) {
                                ItemStack back = new ItemStack(Material.ARROW);
                                org.bukkit.inventory.meta.ItemMeta backMeta = back.getItemMeta();
                                if (backMeta != null) {
                                    backMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aʙᴀᴄᴋ"));
                                    List<String> backLore = new ArrayList<>();
                                    backLore.add(ChatColor.translateAlternateColorCodes('&',
                                            "&fClick to go to the previous page"));
                                    backMeta.setLore(backLore);
                                    back.setItemMeta(backMeta);
                                }
                                gui.setItem(45, back);
                            }

                            // Simple check: if full page, assume next page exists
                            if (finalAccounts.size() >= 45) {
                                ItemStack next = new ItemStack(Material.ARROW);
                                org.bukkit.inventory.meta.ItemMeta nextMeta = next.getItemMeta();
                                if (nextMeta != null) {
                                    nextMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aɴᴇхᴛ"));
                                    List<String> nextLore = new ArrayList<>();
                                    nextLore.add(ChatColor.translateAlternateColorCodes('&',
                                            "&fClick to go to the next page"));
                                    nextMeta.setLore(nextLore);
                                    next.setItemMeta(nextMeta);
                                }
                                gui.setItem(53, next);
                            }
                        }

                        player.openInventory(gui);
                    }
                }.runTask(plugin);
            }
        }.runTaskAsynchronously(plugin);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof BaltopHolder) {
            event.setCancelled(true);

            if (event.getClickedInventory() == null
                    || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
                return;
            }
            if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) {
                return;
            }

            int slot = event.getRawSlot();
            Player player = (Player) event.getWhoClicked();

            if (slot == 49) { // Refresh
                player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
                openBaltopGui(player, 1);
            } else if (slot == 48) { // Profile
                // Prevent clicking self profile
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
                event.setCancelled(true);
            } else if (slot == 50) { // Search
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
                openSignSearch(player);
            } else if (slot == 45) { // Back
                int page = getPageFromTitle(event.getView().getTitle());
                if (page > 1) {
                    player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
                    openBaltopGui(player, page - 1);
                }
            } else if (slot == 53) { // Next
                int page = getPageFromTitle(event.getView().getTitle());
                player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
                openBaltopGui(player, page + 1);
            } else {
                // Tripwire sound for all other valid items (player heads)
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
            }
        }
    }

    private int getPageFromTitle(String title) {
        try {
            String stripped = ChatColor.stripColor(title);
            if (stripped.contains("Page")) {
                int start = stripped.indexOf("Page") + 5;
                int end = stripped.indexOf(')', start);
                if (end != -1) {
                    return Integer.parseInt(stripped.substring(start, end));
                }
            }
        } catch (Exception ignored) {
        }
        return 1;
    }

    private String formatBalance(double balance) {
        if (balance >= 1_000_000_000) {
            return String.format("%.1fB", balance / 1_000_000_000.0);
        } else if (balance >= 1_000_000) {
            return String.format("%.1fM", balance / 1_000_000.0);
        } else if (balance >= 1_000) {
            return String.format("%.2fk", balance / 1_000.0);
        } else {
            return String.format("%.2f", balance);
        }
    }

    // Helper for search sign
    private void openSignSearch(Player player) {
        player.closeInventory();
        searchMode.add(player.getUniqueId());
        player.sendMessage(ChatColor.GRAY + "Type the " + ChatColor.GREEN + "player name" + ChatColor.GRAY
                + " you want to search for.");
        player.sendMessage(
                ChatColor.GRAY + "Type " + ChatColor.RED + "cancel" + ChatColor.GRAY + " to exit search mode.");
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void onPlayerChat(org.bukkit.event.player.AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (searchMode.contains(player.getUniqueId())) {
            event.setCancelled(true);
            String message = event.getMessage();
            searchMode.remove(player.getUniqueId());

            if (message.equalsIgnoreCase("cancel")) {
                player.sendMessage(ChatColor.RED + "Search cancelled.");
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        openBaltopGui(player, 1);
                    }
                }.runTask(plugin);
                return;
            }

            String searchTerm = message.trim();
            player.sendMessage(ChatColor.GRAY + "Searching for " + ChatColor.GREEN + searchTerm);
            new BukkitRunnable() {
                @Override
                public void run() {
                    openBaltopGui(player, 1, searchTerm);
                }
            }.runTask(plugin);
        }
    }

    private static class BaltopHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
