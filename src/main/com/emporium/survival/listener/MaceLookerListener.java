package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public class MaceLookerListener implements Listener {
    private final EmporiumSurvival plugin;
    private final String maceName;
    private final long maceCheckIntervalMs;
    private final Map<UUID, Long> nextCheck = new HashMap<>();

    public MaceLookerListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.maceName = plugin.getConfig().getString("settings.mace.item-name", "Mace");
        this.maceCheckIntervalMs = Math.max(50L, plugin.getConfig().getLong("settings.mace.check-interval-ticks", 20L) * 50L);

        // initial scan of online players
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    checkAndUpdate(p);
                }
            }
        }.runTask(plugin);
    }

    private boolean isHoldingMace(Player p) {
        // Use the plugin's inventory-wide check so we find the mace even if it's not in hand.
        return plugin.isPlayerHoldingMace(p);
    }

    private boolean shouldThrottle(Player p) {
        long now = System.currentTimeMillis();
        Long next = nextCheck.get(p.getUniqueId());
        if (next != null && now < next) {
            return true;
        }
        nextCheck.put(p.getUniqueId(), now + maceCheckIntervalMs);
        return false;
    }

    private boolean itemIsMace(ItemStack it) {
        if (it == null) return false;
        String needle = (maceName == null) ? "" : maceName.toLowerCase();
        try {
            if (it.hasItemMeta()) {
                ItemMeta meta = it.getItemMeta();
                if (meta != null && meta.hasDisplayName()) {
                    String display = ChatColor.stripColor(meta.getDisplayName()).toLowerCase();
                    if (!needle.isEmpty() && display.contains(needle)) return true;
                }
            }
        } catch (Throwable ignored) {}

        // fallback: match by material name (e.g. MACE)
        try {
            String mat = (it.getType() == null) ? "" : it.getType().name().toLowerCase();
            if (!needle.isEmpty() && mat.contains(needle)) return true;
        } catch (Throwable ignored) {}

        return false;
    }

    private void checkAndUpdate(Player p) {
        if (shouldThrottle(p)) return;
        boolean holds = isHoldingMace(p);
        java.util.UUID current = plugin.getMaceHolder();
        if (holds) {
                if (current == null) {
                // no current holder -> become holder
                plugin.setMaceHolder(p.getUniqueId());
                // apply lore to this player's Mace items
                try { plugin.applyMaceLoreToPlayer(p); } catch (Throwable ignored) {}
            } else if (!current.equals(p.getUniqueId())) {
                // there is already a holder -> remove this player's mace items (self-destruct)
                plugin.removeMaceFromPlayer(p);
                try {
                    p.sendMessage(org.bukkit.ChatColor.RED + "Your Mace resisted you and was destroyed (only one Mace can exist)." );
                    p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
                } catch (Throwable ignored) {}
            }
        } else {
            // If this player was holder but no longer has the mace anywhere, clear.
            if (current != null && current.equals(p.getUniqueId()) && !plugin.isPlayerHoldingMace(p)) {
                plugin.clearMaceHolder();
            }
        }
    }

    @EventHandler
    public void onItemHeld(PlayerItemHeldEvent ev) {
        Player p = ev.getPlayer();
        // check after a short tick because some clients may update slightly later
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent ev) {
        if (!(ev.getWhoClicked() instanceof Player)) return;
        Player p = (Player) ev.getWhoClicked();
        // Prevent placing the Mace into any container (including ender chest/top inventories)
        try {
            org.bukkit.inventory.Inventory clicked = ev.getClickedInventory();
            org.bukkit.inventory.Inventory top = ev.getView().getTopInventory();
            ItemStack cursor = ev.getCursor();
            ItemStack current = ev.getCurrentItem();
            boolean topIsAnvil = top != null && top.getType() == InventoryType.ANVIL;

            // If player is trying to place the mace into a top inventory (container)
            if (clicked != null && top != null && !clicked.equals(p.getInventory()) && !topIsAnvil) {
                // placing via cursor
                if (itemIsMace(cursor)) {
                    ev.setCancelled(true);
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot put the Mace into containers.");
                    return;
                }
            }

            // Shift-click from player inventory into container
            if (ev.isShiftClick()) {
                // current is the item that would be moved
                if (itemIsMace(current)) {
                    // destination would be top inventory (if top != player's inventory)
                    if (top != null && !top.equals(p.getInventory()) && !topIsAnvil) {
                        ev.setCancelled(true);
                        p.sendMessage(org.bukkit.ChatColor.RED + "You cannot put the Mace into containers.");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}

        // Run the normal rescan/update shortly after the click
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent ev) {
        if (!(ev.getWhoClicked() instanceof Player)) return;
        Player p = (Player) ev.getWhoClicked();
        try {
            ItemStack cursor = ev.getOldCursor();
            if (itemIsMace(cursor)) {
                org.bukkit.inventory.Inventory top = ev.getView().getTopInventory();
                if (top != null && top.getType() == InventoryType.ANVIL) return; // allow anvil use
                // If any target slot is in the top inventory (container), cancel
                for (int raw : ev.getRawSlots()) {
                    if (raw >= 0 && raw < top.getSize()) {
                        ev.setCancelled(true);
                        p.sendMessage(org.bukkit.ChatColor.RED + "You cannot put the Mace into containers.");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onInventoryMove(InventoryMoveItemEvent ev) {
        try {
            ItemStack item = ev.getItem();
            if (itemIsMace(item)) {
                ev.setCancelled(true);
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent ev) {
        try {
            if (ev.getRightClicked() instanceof ItemFrame) {
                Player p = ev.getPlayer();
                ItemStack inHand = p.getInventory().getItemInMainHand();
                if (itemIsMace(inHand)) {
                    ev.setCancelled(true);
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot put the Mace into containers or frames.");
                }
                ItemStack off = p.getInventory().getItemInOffHand();
                if (itemIsMace(off)) {
                    ev.setCancelled(true);
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot put the Mace into containers or frames.");
                }
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent ev) {
        Player p = ev.getPlayer();
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent ev) {
        if (!(ev.getEntity() instanceof Player)) return;
        Player p = (Player) ev.getEntity();
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent ev) {
        Player p = ev.getPlayer();
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent ev) {
        Player p = ev.getPlayer();
        new BukkitRunnable() {
            @Override
            public void run() {
                checkAndUpdate(p);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent ev) {
        nextCheck.remove(ev.getPlayer().getUniqueId());
        // Do not clear the mace holder on quit so placeholders can still show the last holder while offline.
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent ev) {
        try {
            if (ev.getRecipe() == null) return;
            ItemStack result = ev.getRecipe().getResult();
            if (itemIsMace(result)) {
                // allow prepare only when no mace exists anywhere
                if (plugin.maceExistsAnywhere()) {
                    ev.getInventory().setResult(null);
                }
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onCraft(CraftItemEvent ev) {
        try {
            if (ev.getRecipe() == null) return;
            ItemStack result = ev.getRecipe().getResult();
            if (itemIsMace(result)) {
                java.util.UUID current = plugin.getMaceHolder();
                if (plugin.maceExistsAnywhere()) {
                    ev.setCancelled(true);
                    if (ev.getWhoClicked() instanceof Player) {
                        Player p = (Player) ev.getWhoClicked();
                        p.sendMessage(org.bukkit.ChatColor.RED + "You cannot craft the Mace because someone else already holds it.");
                    }
                } else {
                    // No current holder: allow craft, but schedule a rescan next tick to claim the mace for the crafter
                    if (ev.getWhoClicked() instanceof Player) {
                        Player p = (Player) ev.getWhoClicked();
                        new BukkitRunnable() {
                            @Override
                            public void run() {
                                try {
                                    // Rescan will set the holder to the player who crafted it
                                    plugin.rescanMaceHolder();
                                } catch (Throwable ignored) {}
                            }
                        }.runTaskLater(plugin, 1L);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
}
