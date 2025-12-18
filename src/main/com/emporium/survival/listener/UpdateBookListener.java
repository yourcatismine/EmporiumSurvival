package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.Material;
import org.bukkit.ChatColor;
import org.bukkit.metadata.MetadataValue;

import java.util.List;

public class UpdateBookListener implements Listener {
    private final EmporiumSurvival plugin;

    public UpdateBookListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerEditBook(PlayerEditBookEvent e) {
        Player p = e.getPlayer();
        // Only process the edit if this player was marked as the update writer via /update
        if (!plugin.isPlayerMarkedAsUpdateWriter(p.getUniqueId())) return;
        try {
            BookMeta newMeta = e.getNewBookMeta();
            if (newMeta != null) {
                List<String> pages = newMeta.getPages();
                if (pages != null && !pages.isEmpty()) {
                    plugin.queueUpdateBook(pages);
                    String queuedMsg = plugin.getConfig().getString("settings.update.messages.queued", "&aUpdate queued: it will be shown to the next player who joins.");
                    p.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', queuedMsg));
                    // Play saved sound to the player who saved the update
                    try {
                        String savedCfg = plugin.getConfig().getString("settings.update.sounds.saved", "minecraft:block.note_block.bell");
                        if (savedCfg != null && !savedCfg.isEmpty()) {
                            String enumName = savedCfg.contains(":") ? savedCfg.split(":", 2)[1] : savedCfg;
                            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                            try {
                                org.bukkit.Sound snd = org.bukkit.Sound.valueOf(enumName);
                                p.playSound(p.getLocation(), snd, 1.0f, 1.0f);
                            } catch (IllegalArgumentException ignored) {}
                        }
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        // clear the mark regardless so accidental subsequent edits are ignored
        try { plugin.unmarkPlayerAsUpdateWriter(p.getUniqueId()); } catch (Throwable ignored) {}

        // Schedule restoration/clearing one tick later to allow the server to update inventories
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try {
                boolean hadGivenBook = p.hasMetadata("update_given_book");

                if (p.hasMetadata("update_prev_slot")) {
                    try {
                        java.util.List<MetadataValue> slotVals = p.getMetadata("update_prev_slot");
                        if (slotVals != null && !slotVals.isEmpty()) {
                            Object slotVal = slotVals.get(0).value();
                            int slot = (slotVal instanceof Number) ? ((Number) slotVal).intValue() : p.getInventory().getHeldItemSlot();
                            java.util.List<MetadataValue> vals = p.getMetadata("update_prev_hand");
                            Object val = (vals != null && !vals.isEmpty()) ? vals.get(0).value() : null;
                            try {
                                if (val instanceof ItemStack) {
                                    p.getInventory().setItem(slot, (ItemStack) val);
                                } else {
                                    p.getInventory().setItem(slot, null);
                                }
                                p.updateInventory();
                            } catch (Throwable ignored) {}
                        }
                    } catch (Throwable ignored) {}
                    try { p.removeMetadata("update_prev_slot", plugin); } catch (Throwable ignored) {}
                    try { p.removeMetadata("update_prev_hand", plugin); } catch (Throwable ignored) {}
                } else if (hadGivenBook) {
                    // No previous slot stored, but we flagged that we gave a book: clear the held slot
                    try { p.getInventory().setItem(p.getInventory().getHeldItemSlot(), null); p.updateInventory(); } catch (Throwable ignored) {}
                }

                if (p.hasMetadata("update_given_book")) try { p.removeMetadata("update_given_book", plugin); } catch (Throwable ignored) {}
            } catch (Throwable ignored) {}
        }, 1L);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!plugin.hasQueuedUpdateBook()) return;

        java.util.List<String> pages = plugin.pollAndClearQueuedUpdateBook();
        if (pages == null || pages.isEmpty()) return;

        // Attempt to open the book, but some auth plugins (eg. NLogin) prevent immediate UI actions.
        // Retry a few times (once per second) and fall back to placing the book in inventory.
        final java.util.List<String> finalPages = pages;
        new org.bukkit.scheduler.BukkitRunnable() {
            private int tries = 0;
            private final int maxTries = 15; // ~15 seconds
            @Override
            public void run() {
                try {
                    if (!p.isOnline()) { cancel(); return; }

                    ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
                    BookMeta meta = (BookMeta) book.getItemMeta();
                    if (meta != null) {
                        String bookTitle = plugin.getConfig().getString("settings.update.book-title", "Server Update");
                        String bookAuthorCfg = plugin.getConfig().getString("settings.update.book-author", plugin.getName());
                        meta.setTitle(bookTitle);
                        String author = ("%player%".equals(bookAuthorCfg) ? plugin.getName() : bookAuthorCfg);
                        meta.setAuthor(author);
                        String itemName = plugin.getConfig().getString("settings.update.item-name", bookTitle);
                        meta.setDisplayName(org.bukkit.ChatColor.translateAlternateColorCodes('&', itemName));
                        meta.setPages(finalPages);
                        book.setItemMeta(meta);
                    }

                    try {
                        p.openBook(book);
                        // opened successfully; play join sound and cancel retries
                        try {
                            String joinCfg = plugin.getConfig().getString("settings.update.sounds.join", "minecraft:block.note_block.snare");
                            if (joinCfg != null && !joinCfg.isEmpty()) {
                                String enumName = joinCfg.contains(":") ? joinCfg.split(":", 2)[1] : joinCfg;
                                enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                                try { org.bukkit.Sound snd = org.bukkit.Sound.valueOf(enumName); p.playSound(p.getLocation(), snd, 1.0f, 1.0f); } catch (IllegalArgumentException iae) {}
                            }
                        } catch (Throwable t) {}
                        cancel();
                        return;
                    } catch (Throwable openEx) {
                        // not opened yet (likely blocked by auth); retry
                    }

                    tries++;
                    if (tries >= maxTries) {
                        // give fallback inventory book
                        int free = p.getInventory().firstEmpty();
                        if (free >= 0) p.getInventory().setItem(free, book);
                        String joinerMsg = plugin.getConfig().getString("settings.update.messages.joiner_inventory", "&6A server update has been placed in your inventory.");
                        p.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', joinerMsg));
                        try {
                            String joinCfg = plugin.getConfig().getString("settings.update.sounds.join", "minecraft:block.note_block.snare");
                            if (joinCfg != null && !joinCfg.isEmpty()) {
                                String enumName = joinCfg.contains(":") ? joinCfg.split(":", 2)[1] : joinCfg;
                                enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                                try { org.bukkit.Sound snd = org.bukkit.Sound.valueOf(enumName); p.playSound(p.getLocation(), snd, 1.0f, 1.0f); } catch (IllegalArgumentException iae) {}
                            }
                        } catch (Throwable t) {}
                        cancel();
                    }
                } catch (Throwable ignored) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 2L, 20L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        // If player quits and still has stored previous hand metadata, clear it
        Player p = e.getPlayer();
        try {
            // ensure marking cleared
            plugin.unmarkPlayerAsUpdateWriter(p.getUniqueId());
        } catch (Throwable ignored) {}
    }
}
