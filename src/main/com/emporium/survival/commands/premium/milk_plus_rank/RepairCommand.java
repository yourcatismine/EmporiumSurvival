package com.emporium.survival.commands.premium.milk_plus_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RepairCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public RepairCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.repair.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.repair.permission", "emporium.repair");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.repair.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        long now = System.currentTimeMillis();
        long cooldownSeconds = plugin.getConfig().getLong("settings.repair.cooldown-seconds", 43200L);
        long expiry = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (now < expiry) {
            long remainingMs = expiry - now;
            long remainingSec = Math.max(0, remainingMs / 1000);
            long hours = remainingSec / 3600;
            long minutes = (remainingSec % 3600) / 60;
            String msg = plugin.getConfig().getString("settings.repair.messages.cooldown", "&cYou must wait {hours}h {minutes}m before repairing again.");
            msg = msg.replace("{hours}", String.valueOf(hours)).replace("{minutes}", String.valueOf(minutes));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
            playVillagerNo(p);
            return true;
        }

        ItemStack inHand = p.getInventory().getItemInMainHand();
        if (inHand == null || inHand.getType().isAir()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.repair.messages.no-item", "&cYou must hold an item to repair.")));
            playVillagerNo(p);
            return true;
        }

        ItemMeta meta = inHand.getItemMeta();
        boolean repaired = false;
        if (meta instanceof Damageable) {
            Damageable dmg = (Damageable) meta;
            if (dmg.getDamage() > 0) {
                dmg.setDamage(0);
                inHand.setItemMeta((ItemMeta) dmg);
                repaired = true;
            }
        } else {
            // Non-damageable item (like blocks) — treat as nothing to repair
            repaired = false;
        }

        if (!repaired) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.repair.messages.already", "&eThat item does not need repairing.")));
            return true;
        }

        // Success: set cooldown
        cooldowns.put(p.getUniqueId(), now + (cooldownSeconds * 1000L));

        p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.repair.messages.success", "&aItem repaired. You can repair again in {hours}h {minutes}m."))
                .replace("{hours}", String.valueOf(cooldownSeconds / 3600))
                .replace("{minutes}", String.valueOf((cooldownSeconds % 3600) / 60)));

        String soundKey = plugin.getConfig().getString("settings.repair.sound", "minecraft:block.anvil.use");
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
        } catch (IllegalArgumentException ignored) {}
    }

    private void playVillagerNo(Player p) {
        if (p == null) return;
        try {
            p.playSound(p.getLocation(), Sound.valueOf("ENTITY_VILLAGER_NO"), 1.0f, 1.0f);
        } catch (IllegalArgumentException e) {
            try { p.playSound(p.getLocation(), Sound.valueOf("VILLAGER_NO"), 1.0f, 1.0f); } catch (IllegalArgumentException ignored) {}
        }
    }
}
