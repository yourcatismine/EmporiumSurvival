package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class StoreClickListener implements Listener {

    private final EmporiumSurvival plugin;

    public StoreClickListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    private String configuredTitle() {
        return ChatColor.translateAlternateColorCodes('&', plugin.getStoreConfig().getString("store.title", "&fStore"));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (!(who instanceof Player))
            return;
        String viewTitle = e.getView().getTitle();
        if (!viewTitle.equals(configuredTitle()))
            return;

        // Prevent taking/moving items from the store GUI
        e.setCancelled(true);

        int slot = e.getRawSlot();
        Inventory top = e.getView().getTopInventory();
        if (slot < 0 || slot >= top.getSize())
            return;
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR)
            return;

        // Execute configured command if present
        String key = String.valueOf(slot);
        String path = "store.items." + key + ".command";
        if (plugin.getStoreConfig().isSet(path)) {
            String cmd = plugin.getStoreConfig().getString(path, "");
            if (cmd != null && !cmd.isEmpty()) {
                if (cmd.startsWith("/"))
                    cmd = cmd.substring(1);
                try {
                    if (who instanceof Player) {
                        Player p = (Player) who;
                        // Close inventory immediately so command behavior (warps, other GUIs) works
                        try {
                            p.closeInventory();
                        } catch (Throwable ignored) {
                        }
                        final String finalCmd = cmd;
                        // Run command on next tick to ensure inventory is fully closed
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            try {
                                plugin.getServer().dispatchCommand(p, finalCmd);
                            } catch (Throwable ignored) {
                            }
                        });
                    } else {
                        plugin.getServer().dispatchCommand(who, cmd);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (who == null)
            return;
        String viewTitle = who.getOpenInventory().getTitle();
        if (!viewTitle.equals(configuredTitle()))
            return;
        e.setCancelled(true);
    }
}
