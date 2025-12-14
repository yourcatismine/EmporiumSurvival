package com.emporium.survival.commands.premium.milk_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class BottleXpStore implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public BottleXpStore(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.bottle.permission", "emporium.bottle");

        if (!p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        if (args.length < 2 || !args[0].equalsIgnoreCase("store")) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.usage", "&cUsage: /bottle store <levels>")));
            return true;
        }

        int levels;
        try {
            levels = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.invalid-number", "&cInvalid number of levels.")));
            playVillagerNo(p);
            return true;
        }

        if (levels <= 0) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.invalid-number", "&cInvalid number of levels.")));
            playVillagerNo(p);
            return true;
        }

        int currentLevel = p.getLevel();
        if (currentLevel < levels) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.not-enough-xp", "&cYou don't have enough XP levels.")));
            playVillagerNo(p);
            return true;
        }

        // Calculate XP points to remove
        int xpToRemove = getXpForLevel(levels);
        int currentXp = getPlayerXp(p);

        if (currentXp < xpToRemove) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.not-enough-xp", "&cYou don't have enough XP.")));
            playVillagerNo(p);
            return true;
        }

        // Remove XP
        setPlayerXp(p, currentXp - xpToRemove);

        // Give bottles
        ItemStack bottles = new ItemStack(Material.EXPERIENCE_BOTTLE, levels);
        p.getInventory().addItem(bottles);

        // Play sound
        String soundKey = plugin.getConfig().getString("settings.bottle.sound", "minecraft:entity.experience_orb.pickup");
        playSoundFromConfig(p, soundKey);

        p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.bottle.messages.success", "&aStored {levels} XP levels into bottles.").replace("{levels}", String.valueOf(levels))));

        return true;
    }

    private int getXpForLevel(int level) {
        if (level <= 16) {
            return level * level + 6 * level;
        } else if (level <= 31) {
            return (int) (2.5 * level * level - 40.5 * level + 360);
        } else {
            return (int) (4.5 * level * level - 162.5 * level + 2220);
        }
    }

    private int getPlayerXp(Player player) {
        int level = player.getLevel();
        int xp = 0;
        if (level <= 16) {
            xp = level * level + 6 * level;
        } else if (level <= 31) {
            xp = (int) (2.5 * level * level - 40.5 * level + 360);
        } else {
            xp = (int) (4.5 * level * level - 162.5 * level + 2220);
        }
        xp += (int) (player.getExp() * player.getExpToLevel());
        return xp;
    }

    private void setPlayerXp(Player player, int xp) {
        int level = 0;
        int xpForNext = 7;
        while (xp >= xpForNext) {
            xp -= xpForNext;
            level++;
            if (level <= 15) {
                xpForNext += 2;
            } else if (level <= 30) {
                xpForNext += 5;
            } else {
                xpForNext += 9;
            }
        }
        player.setLevel(level);
        player.setExp((float) xp / player.getExpToLevel());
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            if ("store".startsWith(args[0].toLowerCase())) {
                completions.add("store");
            }
        } else if (args.length == 0) {
            completions.add("store");
        }
        return completions;
    }
}
