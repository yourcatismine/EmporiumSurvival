package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.commands.survival.TpaCommand;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.Sound;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class TpaClickListener implements Listener {

    private final TpaCommand tpa;
    private final EmporiumSurvival plugin;

    public TpaClickListener(TpaCommand tpa, EmporiumSurvival plugin) {
        this.tpa = tpa;
        this.plugin = plugin;
    }

    private boolean isTpaGui(String title) {
        return title != null && title.equals(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&7ᴄᴏɴꜰɪʀᴍ ʀᴇǫᴜᴇѕᴛ"));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (!(who instanceof Player)) return;
        Player p = (Player) who;
        String title = e.getView().getTitle();
        if (!isTpaGui(title)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        Inventory top = e.getView().getTopInventory();
        if (slot < 0 || slot >= top.getSize()) return;
        ItemStack it = e.getCurrentItem();
        if (it == null) return;

        // target is stored in the head item at slot 13
        Player target = null;
        boolean resolved = false;
        try {
            ItemStack headItem = top.getItem(13);
            if (headItem != null && headItem.getType() == org.bukkit.Material.PLAYER_HEAD && headItem.hasItemMeta()) {
                org.bukkit.inventory.meta.SkullMeta sm = (org.bukkit.inventory.meta.SkullMeta) headItem.getItemMeta();
                OfflinePlayer off = sm.getOwningPlayer();
                if (off != null) { target = Bukkit.getPlayer(off.getUniqueId()); resolved = true; }
                if (target == null) {
                    // try to read the player name from the lore (we set it to &7<name>)
                    java.util.List<String> headLore = sm.getLore();
                    if (headLore != null && !headLore.isEmpty()) {
                        String raw = headLore.get(0);
                        if (raw != null) {
                            String name = net.md_5.bungee.api.ChatColor.stripColor(raw).trim();
                            if (!name.isEmpty()) {
                                target = Bukkit.getPlayerExact(name);
                                resolved = true;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // if we resolved a target but they're offline, close and notify
        if (resolved && (target == null || !target.isOnline())) {
            p.closeInventory();
            p.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&cThis user is not online"));
            try { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
            return;
        }

        // if we couldn't resolve a target (shouldn't happen normally), keep GUI open and do nothing
        if (!resolved) return;

        // allow interactions even when target is the same player (self-TP); sendRequest will silently ignore performing the teleport

        // play a GUI click sound (try several variants for compatibility)
        tryPlayGuiClick(p);

        if (slot == 10) {
            // cancel (no chat message) - play tripwire-off then close
            try { p.playSound(p.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_OFF, 0.9f, 1.0f); } catch (Throwable ignored) {}
            p.closeInventory();
            return;
        }

        if (slot == 16) {
            // confirm
            // if confirming a self-TP, just close GUI silently
            if (target.getUniqueId().equals(p.getUniqueId())) {
                p.closeInventory();
                return;
            }
            // determine whether this GUI was for a tpahere (here=true) by checking the confirm item's lore
            boolean hereFlag = false;
            try {
                java.util.List<String> lore = it.getItemMeta().getLore();
                if (lore != null) {
                    for (String line : lore) {
                        String raw = net.md_5.bungee.api.ChatColor.stripColor(line).toLowerCase();
                        if (raw.contains("tpahere")) { hereFlag = true; break; }
                    }
                }
            } catch (Throwable ignored) {}

            // for others: attempt to send the request, then show UI feedback only if it succeeded
            boolean ok = false;
            try { ok = tpa.sendRequest(p, target, hereFlag); } catch (Throwable ignored) { ok = false; }
            p.closeInventory();
            if (ok) {
                try { p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.0f); } catch (Throwable ignored) {}
                if (hereFlag) {
                    try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&7You sent a teleport here request"))); } catch (Throwable ignored) {}
                    try { p.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&fYou sent &a" + target.getName() + "&7 a teleport here request.")); } catch (Throwable ignored) {}
                } else {
                    try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&7You sent a teleport request"))); } catch (Throwable ignored) {}
                    try { p.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "&fYou sent &a" + target.getName() + "&7 a teleport request.")); } catch (Throwable ignored) {}
                }
            }
            return;
        }

    }

    private void tryPlayGuiClick(Player p) {
        if (p == null) return;
        try { p.playSound(p.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.8f, 1.0f); } catch (Throwable ignored) {}
        try { p.playSound(p.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_OFF, 0.8f, 1.0f); } catch (Throwable ignored) {}
        try { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f); } catch (Throwable ignored) {}
        // bell sound removed here so it only plays where explicitly intended
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (who == null) return;
        String title = who.getOpenInventory().getTitle();
        if (!isTpaGui(title)) return;
        e.setCancelled(true);
    }
}
