package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CraftCommand implements CommandExecutor {

    public CraftCommand(EmporiumSurvival plugin) {
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cOnly players can use this command."));
            return true;
        }

        Player p = (Player) sender;
        String perm = "emporium.craft";
        if (!p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&fBuy <#FF4200>ᴍɪʟᴋ+&f in /store for crafting table access"));
            playVillagerNo(p);
            return true;
        }

        if (args.length >= 1) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cUsage: /craft"));
            return true;
        }

        try {
            p.openWorkbench(null, true);
        } catch (Throwable ignored) {
            try {
                // Fallback: open a 3x3 crafting inventory via Bukkit API
                p.openInventory(org.bukkit.Bukkit.createInventory(null, 9,
                        ChatColor.translateAlternateColorCodes('&', "&fᴄʀᴀғᴛɪɴɢ ᴛᴀʙʟᴇ")));
            } catch (Throwable ignored2) {
            }
        }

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
            String enumName = "entity.villager.no".replace('.', '_').toUpperCase();
            Sound s = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }
}
