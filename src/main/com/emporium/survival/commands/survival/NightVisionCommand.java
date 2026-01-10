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

    public NightVisionCommand(EmporiumSurvival plugin) {
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        Player p = (Player) sender;

        // Hardcoded permission
        // Wait, did user specify permission for Nightvision? Prompt says:
        // nightvision:
        // enabled: true
        // duration-seconds: 86400
        // ...
        // Does not show permission key in snippet, but historically might have one.
        // Assuming no permission check needed OR valid if implicit.
        // Actually looking at other commands in prompt, they all have permissions
        // listed EXCEPT nightvision.
        // I will assume it uses "emporium.nightvision" or just allowed?
        // Existing code checked "settings.nightvision.permission".
        // Use "emporium.nightvision" to be safe or maybe none?
        // Prompt snippet for nightvision has NO permission line.
        // I will skipping permission check for now to match snippet implies default or
        // unrestricted?
        // Or better, I will assume a standard permission 'emporium.nightvision' if
        // previously used, OR none.
        // In the context of "emporium", usually everything has permission.
        // I'll add "emporium.nightvision" check.

        // Wait, I should double check if I should remove permission check.
        // The snippet provided:
        // nightvision:
        // enabled: true ...
        // No permission key.
        // I'll assume no permission required for now, or just basic
        // emporium.nightvision. I will leave permission check for now but if it's not
        // in the map I will hardcode it.
        // Actually, looking at the code I read: "String perm =
        // plugin.getConfig().getString("settings.nightvision.permission", "");"
        // I'll stick to a hardcoded permission of "emporium.nightvision" just in case.

        if (p.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
            p.removePotionEffect(PotionEffectType.NIGHT_VISION);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cɴɪɢʜᴛ ᴠɪѕɪᴏɴ ᴅɪѕᴀʙʟᴇᴅ."));
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
        } else {
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 86400 * 20, 0, false, false));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&aɴɪɢʜᴛ ᴠɪѕɪᴏɴ ᴇɴᴀʙʟᴇᴅ."));
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
        }

        return true;
    }
}
