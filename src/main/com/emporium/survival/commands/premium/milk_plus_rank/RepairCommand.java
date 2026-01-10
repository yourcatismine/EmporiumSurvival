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

    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public RepairCommand(EmporiumSurvival plugin) {
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cOnly players can use this command."));
            return true;
        }

        Player p = (Player) sender;
        String perm = "emporium.repair";
        if (!p.hasPermission(perm)) {
            p.sendMessage(
                    ChatColor.translateAlternateColorCodes('&', "&fBuy <#FF4200>ᴍɪʟᴋ+&f in /store for repair access"));
            playVillagerNo(p);
            return true;
        }

        long now = System.currentTimeMillis();
        long cooldownSeconds = 43200L; // 12 hours
        long expiry = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (now < expiry) {
            long remainingMs = expiry - now;
            long remainingSec = Math.max(0, remainingMs / 1000);
            long hours = remainingSec / 3600;
            long minutes = (remainingSec % 3600) / 60;
            String msg = "&cYou must wait {hours}h {minutes}m before repairing again.";
            msg = msg.replace("{hours}", String.valueOf(hours)).replace("{minutes}", String.valueOf(minutes));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
            playVillagerNo(p);
            return true;
        }

        ItemStack inHand = p.getInventory().getItemInMainHand();
        if (inHand == null || inHand.getType().isAir()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&fʏᴏᴜ ᴍᴜѕᴛ ʜᴏʟᴅ ᴀ ᴅᴀᴍᴀɢᴇᴅ ɪᴛᴇᴍ ᴛᴏ ʀᴇᴘᴀɪʀ."));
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
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&fᴛʜᴀᴛ ɪᴛᴇᴍ ᴅᴏᴇѕ ɴᴏᴛ ɴᴇᴇᴅ ʀᴇᴘᴀɪʀɪɴɢ."));
            return true;
        }

        // Success: set cooldown
        cooldowns.put(p.getUniqueId(), now + (cooldownSeconds * 1000L));

        p.sendMessage(ChatColor
                .translateAlternateColorCodes('&', "&aɪᴛᴇᴍ ʀᴇᴘᴀɪʀᴇᴅ. ʏᴏᴜ ᴄᴀɴ ʀᴇᴘᴀɪʀ ᴀɢᴀɪɴ ɪɴ {hours}ʜ {minutes}ᴍ.")
                .replace("{hours}", String.valueOf(cooldownSeconds / 3600))
                .replace("{minutes}", String.valueOf((cooldownSeconds % 3600) / 60)));

        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.0f);

        return true;
    }

    private void playVillagerNo(Player p) {
        if (p == null)
            return;
        try {
            p.playSound(p.getLocation(), Sound.valueOf("ENTITY_VILLAGER_NO"), 1.0f, 1.0f);
        } catch (IllegalArgumentException e) {
            try {
                p.playSound(p.getLocation(), Sound.valueOf("VILLAGER_NO"), 1.0f, 1.0f);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
