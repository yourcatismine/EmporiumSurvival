package com.emporium.survival.events;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.events.AmethystItem;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.inventory.ItemStack;
import org.bukkit.entity.Player;

import java.util.List;

public class PlayerJoinEvent implements Listener {
    private final EmporiumSurvival plugin;

    public PlayerJoinEvent(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        Player p = event.getPlayer();
        String key = "amethyst_queue." + p.getUniqueId().toString();
        List<String> queue = plugin.getConfig().getStringList(key);
        if (queue == null || queue.isEmpty()) return;

        for (String itemName : queue) {
            ItemStack it = null;
            switch ((itemName == null) ? "" : itemName.toLowerCase()) {
                case "pickaxe": it = AmethystItem.createPickaxe(); break;
                case "shovel": it = AmethystItem.createShovel(); break;
                case "axe": it = AmethystItem.createAxe(); break;
                default: continue;
            }
            if (it != null) p.getInventory().addItem(it);
            String cfgMsg = plugin.getConfig().getString("amethyst_pickaxe.give-message", "&aGave Amethyst Pickaxe to {player}");
            String msg = cfgMsg.replace("{player}", p.getName());
            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
        }

        // Clear the queue for this player
        plugin.getConfig().set(key, null);
        plugin.saveConfig();
    }
}