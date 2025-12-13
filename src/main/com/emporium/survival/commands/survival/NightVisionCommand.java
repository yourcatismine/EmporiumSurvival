package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.ChatColor;

public class NightVisionCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    public NightVisionCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        Player p = (Player) sender;

        String perm = plugin.getConfig().getString("settings.nightvision.permission", "");
        if (perm != null && !perm.isEmpty()) {
            if (!p.hasPermission(perm)) {
                p.sendMessage(ChatColor.RED + "You do not have permission to do that.");
                return true;
            }
        }

        if (p.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
            p.removePotionEffect(PotionEffectType.NIGHT_VISION);
            String msg = plugin.getConfig().getString("settings.nightvision.message-off", "&cNight Vision disabled.");
            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
            playSoundFromConfig(p, plugin.getConfig().getString("settings.nightvision.sound-off", "minecraft:block.note_block.bass"));
        } else {
            int duration = plugin.getConfig().getInt("settings.nightvision.duration-seconds", 86400); // default 1 day
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, Math.max(1, duration) * 20, 0, false, false));
            String msg = plugin.getConfig().getString("settings.nightvision.message-on", "&aNight Vision enabled.");
            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
            playSoundFromConfig(p, plugin.getConfig().getString("settings.nightvision.sound-on", "minecraft:block.note_block.bell"));
        }

        return true;
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (soundCfg == null || soundCfg.isEmpty()) return;
        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
        try {
            org.bukkit.Sound sound = org.bukkit.Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }
}
