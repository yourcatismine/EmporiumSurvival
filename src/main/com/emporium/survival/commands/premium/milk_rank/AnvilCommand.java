package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class AnvilCommand implements CommandExecutor {

    public AnvilCommand(EmporiumSurvival plugin) {
        // No listener registration needed because we are using the native Anvil view
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cOnly players can use this command."));
            return true;
        }

        Player p = (Player) sender;
        String perm = "emporium.anvil";

        if (!p.hasPermission(perm)) {
            p.sendMessage(
                    ChatColor.translateAlternateColorCodes('&', "&fBuy <#FF4200>ᴍɪʟᴋ+&f in /store for anvil access"));
            playVillagerNo(p);
            return true;
        }

        p.openInventory(org.bukkit.Bukkit.createInventory(null, org.bukkit.event.inventory.InventoryType.ANVIL,
                ChatColor.translateAlternateColorCodes('&', "&fᴀɴᴠɪʟ")));

        // Play open sound if configured
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);

        return true;
    }

    private void playVillagerNo(Player p) {
        if (p == null)
            return;
        String[] candidates = new String[] { "ENTITY_VILLAGER_NO", "VILLAGER_NO" };
        for (String name : candidates) {
            try {
                Sound s = Sound.valueOf(name);
                p.playSound(p.getLocation(), s, 1.0f, 1.0f);
                return;
            } catch (IllegalArgumentException ignored) {
            }
        }
        try {
            Sound s = Sound.valueOf("entity.villager.no".replace('.', '_').toUpperCase());
            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }
}