package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class AnvilCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    public AnvilCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        // No listener registration needed because we are using the native Anvil view
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.anvil.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.anvil.permission", "emporium.anvil");
        
        if (!p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.anvil.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        if (args.length >= 1) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.anvil.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        // --- THE FIX ---
        // Instead of creating a custom inventory, we open a virtual container.
        // null = no physical location (virtual)
        // true = force open (ignore distance checks)
        p.openAnvil(null, true);

        // Play open sound if configured
        String soundKey = plugin.getConfig().getString("settings.anvil.sound-open", "minecraft:block.anvil.use");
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
        String[] candidates = new String[] {"ENTITY_VILLAGER_NO", "VILLAGER_NO"};
        for (String name : candidates) {
            try {
                Sound s = Sound.valueOf(name);
                p.playSound(p.getLocation(), s, 1.0f, 1.0f);
                return;
            } catch (IllegalArgumentException ignored) {}
        }
        try {
            Sound s = Sound.valueOf("entity.villager.no".replace('.', '_').toUpperCase());
            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }
}