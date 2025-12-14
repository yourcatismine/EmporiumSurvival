package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CraftCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    public CraftCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.craft.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.craft.permission", "emporium.craft");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.craft.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        if (args.length >= 1) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.craft.messages.usage", "&cUsage: /craft")));
            return true;
        }

        try {
            p.openWorkbench(null, true);
        } catch (Throwable ignored) {
            try {
                // Fallback: open a 3x3 crafting inventory via Bukkit API
                p.openInventory(org.bukkit.Bukkit.createInventory(null, 9, ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.craft.title", "&6Crafting"))));
            } catch (Throwable ignored2) {}
        }

        String soundKey = plugin.getConfig().getString("settings.craft.sound-open", "minecraft:block.chest.open");
        playSoundFromConfig(p, soundKey);

        return true;
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void playVillagerNo(Player p) {
        if (p == null) return;
        String[] candidates = new String[]{"ENTITY_VILLAGER_NO", "VILLAGER_NO"};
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
