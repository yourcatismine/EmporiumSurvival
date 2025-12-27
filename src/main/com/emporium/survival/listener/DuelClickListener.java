package com.emporium.survival.listener;

import com.emporium.survival.commands.DuelCommand;
import com.emporium.survival.EmporiumSurvival;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;

public class DuelClickListener implements Listener {

    private final DuelCommand duel;
    private final EmporiumSurvival plugin;

    public DuelClickListener(DuelCommand duel, EmporiumSurvival plugin) {
        this.duel = duel;
        this.plugin = plugin;
    }

    private String title() {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', duel.cfgString("gui.title", "&8ᴅᴜᴇʟ ᴄᴏɴꜰɪʀᴍᴀᴛɪᴏɴ"));
    }

    @EventHandler
    public void onInvClick(InventoryClickEvent e) {
        if (e.getView() == null) return;
        if (!e.getView().getTitle().equals(title())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        try {
            if (slot == 11) {
                try { p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_OFF, 1.0f, 1.0f); } catch (Throwable ignored) {}
                duel.denyChallenge(p);
            } else if (slot == 15) {
                try { p.playSound(p.getLocation(), "minecraft:block.note_block.bell", 1.0f, 1.0f); } catch (Throwable ignored) {}
                duel.acceptChallenge(p);
            }
        } catch (Throwable ignored) {}
    }
}
