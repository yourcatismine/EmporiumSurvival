package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.PlayerData;
import com.emporium.survival.manager.PlayerDataManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import net.md_5.bungee.api.ChatColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class KeyCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public KeyCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporium.admin.key")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /key give <player> <key> <amount>");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("give")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /key give <player> <key> <amount>");
                return true;
            }
            String playerName = args[1];
            String keyNameRaw = args[2];
            String amountStr = args[3];

            int amount = 0;
            try {
                amount = Integer.parseInt(amountStr);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(ChatColor.RED + "Amount must be a number.");
                return true;
            }
            if (amount <= 0) {
                sender.sendMessage(ChatColor.RED + "Amount must be positive.");
                return true;
            }

            // Resolve offline player: allow UUID or name, and fall back to provided name
            OfflinePlayer off = null;
            try {
                java.util.UUID u = java.util.UUID.fromString(playerName);
                off = Bukkit.getOfflinePlayer(u);
            } catch (IllegalArgumentException iae) {
                off = Bukkit.getOfflinePlayer(playerName);
            }
            if (off == null || off.getUniqueId() == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + playerName);
                return true;
            }
            String displayName = off.getName() != null ? off.getName() : playerName;

            // Normalize key name and match available keys
            String requested = plugin.normalizeKeyName(keyNameRaw.replace('_', ' '));
            String matched = null;
            List<String> avail = plugin.getKeyConfig().getStringList("keys-countdown.available-keys");
            for (String ak : avail) {
                if (plugin.normalizeKeyName(ak).equalsIgnoreCase(requested) || ak.equalsIgnoreCase(requested)) {
                    matched = plugin.normalizeKeyName(ak);
                    break;
                }
            }
            if (matched == null)
                matched = requested;

            PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null) {
                sender.sendMessage(ChatColor.RED + "PlayerDataManager unavailable.");
                return true;
            }
            long defaultSeconds = plugin.getKeyConfig().getLong("keys-countdown.minutes", 0) * 60L
                    + plugin.getKeyConfig().getLong("keys-countdown.seconds", 0);

            // If playerName is '*', apply to all online players
            if ("*".equals(playerName)) {
                java.util.Collection<? extends Player> online = Bukkit.getOnlinePlayers();
                if (online.isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "No online players to apply to.");
                    return true;
                }
                int count = 0;
                for (Player onlineP : online) {
                    PlayerData pd = mgr.getOrCreate(onlineP.getUniqueId(), onlineP.getName(), defaultSeconds);
                    for (int i = 0; i < amount; i++)
                        pd.addKey(matched);
                    mgr.savePlayer(onlineP.getUniqueId());
                    try {
                        String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.received",
                                "&aYou received {amount}x {key} key! Total {total}.");
                        String raw = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", onlineP.getName());
                        onlineP.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                    } catch (Throwable ignored) {
                    }
                    try {
                        String soundCfg = plugin.getKeyConfig().getString("keys-countdown.sounds.give",
                                "minecraft:block.note_block.chime");
                        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
                        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                        try {
                            org.bukkit.Sound s = org.bukkit.Sound.valueOf(enumName);
                            onlineP.playSound(onlineP.getLocation(), s, 1.0f, 1.0f);
                        } catch (Throwable t) {
                            try {
                                org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_VILLAGER_NO");
                                onlineP.playSound(onlineP.getLocation(), s2, 1.0f, 1.0f);
                            } catch (Throwable ignored2) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    count++;
                }
                sender.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        "&aGave " + amount + "x " + matched + " to " + count + " players."));
                return true;
            }

            PlayerData pd = mgr.getOrCreate(off.getUniqueId(), displayName, defaultSeconds);
            // add amount keys
            for (int i = 0; i < amount; i++)
                pd.addKey(matched);
            mgr.savePlayer(off.getUniqueId());

            try {
                String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.given",
                        "&aGave {amount}x {key} to {player}. New total: {total}.");
                String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                        .replace("{total}", Integer.toString(pd.getKeys(matched))).replace("{player}", displayName);
                msg = org.bukkit.ChatColor.translateAlternateColorCodes('&', msg);
                sender.sendMessage(msg);
            } catch (Throwable ignored) {
                sender.sendMessage(
                        ChatColor.GREEN + "Gave " + amount + " " + matched + " key(s) to " + displayName + ".");
            }
            if (off.isOnline()) {
                Player online = Bukkit.getPlayer(off.getUniqueId());
                if (online != null) {
                    // send configured message
                    try {
                        String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.received",
                                "&aYou received {amount}x {key} key! Total {total}.");
                        String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        // Work with raw template (untranslated) so we can preserve & color codes that
                        // appear immediately before '['
                        String raw = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        try {
                            int a = raw.indexOf('[');
                            int b = raw.indexOf(']', a);
                            if (a >= 0 && b > a) {
                                String beforeRaw = raw.substring(0, a);
                                String clickableRaw = raw.substring(a, b + 1);
                                String afterRaw = raw.substring(b + 1);
                                // if the char immediately before '[' is a color code marker (&x), include it
                                // into clickableRaw
                                if (beforeRaw.length() >= 2 && beforeRaw.charAt(beforeRaw.length() - 2) == '&') {
                                    String code = beforeRaw.substring(beforeRaw.length() - 2);
                                    clickableRaw = code + clickableRaw;
                                    beforeRaw = beforeRaw.substring(0, beforeRaw.length() - 2);
                                }
                                net.md_5.bungee.api.chat.TextComponent t1 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', beforeRaw));
                                net.md_5.bungee.api.chat.TextComponent t2 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', clickableRaw));
                                net.md_5.bungee.api.chat.TextComponent t3 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', afterRaw));
                                t2.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                                        net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/warp crate"));
                                t2.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                                        net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                                        new net.md_5.bungee.api.chat.ComponentBuilder("Click to teleport").create()));
                                online.spigot().sendMessage(t1, t2, t3);
                            } else {
                                online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                            }
                        } catch (Throwable ignored) {
                            online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                        }
                    } catch (Throwable ignored) {
                        online.sendMessage(ChatColor.GREEN + "You received " + amount + " " + matched + " key(s).");
                    }
                    // play configured sound, fallback to villager no
                    try {
                        String soundCfg = plugin.getKeyConfig().getString("keys-countdown.sounds.give",
                                "minecraft:block.note_block.chime");
                        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
                        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                        try {
                            org.bukkit.Sound s = org.bukkit.Sound.valueOf(enumName);
                            online.playSound(online.getLocation(), s, 1.0f, 1.0f);
                        } catch (Throwable t) {
                            try {
                                org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_VILLAGER_NO");
                                online.playSound(online.getLocation(), s2, 1.0f, 1.0f);
                            } catch (Throwable ignored2) {
                            }
                        }
                    } catch (Throwable ignored) {
                        try {
                            org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_VILLAGER_NO");
                            online.playSound(online.getLocation(), s2, 1.0f, 1.0f);
                        } catch (Throwable ignored2) {
                        }
                    }
                }
            }

            return true;
        }

        if (sub.equals("set")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /key set <player> <key> <amount>");
                return true;
            }
            String playerName = args[1];
            String keyNameRaw = args[2];
            String amountStr = args[3];
            int amount = 0;
            try {
                amount = Integer.parseInt(amountStr);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(ChatColor.RED + "Amount must be a number.");
                return true;
            }
            if (amount < 0) {
                sender.sendMessage(ChatColor.RED + "Amount must be non-negative.");
                return true;
            }
            OfflinePlayer off = null;
            try {
                java.util.UUID u = java.util.UUID.fromString(playerName);
                off = Bukkit.getOfflinePlayer(u);
            } catch (IllegalArgumentException iae) {
                off = Bukkit.getOfflinePlayer(playerName);
            }
            if (off == null || off.getUniqueId() == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + playerName);
                return true;
            }
            String displayName = off.getName() != null ? off.getName() : playerName;
            String requested = plugin.normalizeKeyName(keyNameRaw.replace('_', ' '));
            String matched = null;
            List<String> avail = plugin.getKeyConfig().getStringList("keys-countdown.available-keys");
            for (String ak : avail) {
                if (plugin.normalizeKeyName(ak).equalsIgnoreCase(requested) || ak.equalsIgnoreCase(requested)) {
                    matched = plugin.normalizeKeyName(ak);
                    break;
                }
            }
            if (matched == null)
                matched = requested;
            PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null) {
                sender.sendMessage(ChatColor.RED + "PlayerDataManager unavailable.");
                return true;
            }
            long defaultSeconds = plugin.getKeyConfig().getLong("keys-countdown.minutes", 0) * 60L
                    + plugin.getKeyConfig().getLong("keys-countdown.seconds", 0);
            // support '*' for all online players
            if ("*".equals(playerName)) {
                java.util.Collection<? extends Player> online = Bukkit.getOnlinePlayers();
                if (online.isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "No online players to apply to.");
                    return true;
                }
                for (Player op : online) {
                    PlayerData pd = mgr.getOrCreate(op.getUniqueId(), op.getName(), defaultSeconds);
                    pd.setKeys(matched, amount);
                    mgr.savePlayer(op.getUniqueId());
                }
                sender.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        "&aSet " + matched + " keys to " + amount + " for " + online.size() + " players."));
                return true;
            }

            PlayerData pd = mgr.getOrCreate(off.getUniqueId(), displayName, defaultSeconds);
            pd.setKeys(matched, amount);
            mgr.savePlayer(off.getUniqueId());
            try {
                String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.set",
                        "&aSet {player}'s {key} keys to {total}.");
                String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                        .replace("{total}", Integer.toString(pd.getKeys(matched))).replace("{player}", displayName);
                msg = org.bukkit.ChatColor.translateAlternateColorCodes('&', msg);
                sender.sendMessage(msg);
            } catch (Throwable ignored) {
                sender.sendMessage(
                        ChatColor.GREEN + "Set " + displayName + "'s " + matched + " to " + pd.getKeys(matched));
            }
            if (off.isOnline()) {
                Player online = Bukkit.getPlayer(off.getUniqueId());
                if (online != null) {
                    try {
                        String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.received",
                                "&aYou received {amount}x {key} key! Total {total}.");
                        String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        String raw = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        try {
                            int a = raw.indexOf('[');
                            int b = raw.indexOf(']', a);
                            if (a >= 0 && b > a) {
                                String beforeRaw = raw.substring(0, a);
                                String clickableRaw = raw.substring(a, b + 1);
                                String afterRaw = raw.substring(b + 1);
                                if (beforeRaw.length() >= 2 && beforeRaw.charAt(beforeRaw.length() - 2) == '&') {
                                    String code = beforeRaw.substring(beforeRaw.length() - 2);
                                    clickableRaw = code + clickableRaw;
                                    beforeRaw = beforeRaw.substring(0, beforeRaw.length() - 2);
                                }
                                net.md_5.bungee.api.chat.TextComponent t1 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', beforeRaw));
                                net.md_5.bungee.api.chat.TextComponent t2 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', clickableRaw));
                                net.md_5.bungee.api.chat.TextComponent t3 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', afterRaw));
                                t2.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                                        net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/warp crate"));
                                t2.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                                        net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                                        new net.md_5.bungee.api.chat.ComponentBuilder("Click to teleport").create()));
                                online.spigot().sendMessage(t1, t2, t3);
                            } else {
                                online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                            }
                        } catch (Throwable ignored) {
                            online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            return true;
        }

        if (sub.equals("remove")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /key remove <player> <key> <amount>");
                return true;
            }
            String playerName = args[1];
            String keyNameRaw = args[2];
            String amountStr = args[3];
            int amount = 0;
            try {
                amount = Integer.parseInt(amountStr);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(ChatColor.RED + "Amount must be a number.");
                return true;
            }
            if (amount <= 0) {
                sender.sendMessage(ChatColor.RED + "Amount must be positive.");
                return true;
            }
            OfflinePlayer off = null;
            try {
                java.util.UUID u = java.util.UUID.fromString(playerName);
                off = Bukkit.getOfflinePlayer(u);
            } catch (IllegalArgumentException iae) {
                off = Bukkit.getOfflinePlayer(playerName);
            }
            if (off == null || off.getUniqueId() == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + playerName);
                return true;
            }
            String displayName = off.getName() != null ? off.getName() : playerName;
            String requested = plugin.normalizeKeyName(keyNameRaw.replace('_', ' '));
            String matched = null;
            List<String> avail = plugin.getKeyConfig().getStringList("keys-countdown.available-keys");
            for (String ak : avail) {
                if (plugin.normalizeKeyName(ak).equalsIgnoreCase(requested) || ak.equalsIgnoreCase(requested)) {
                    matched = plugin.normalizeKeyName(ak);
                    break;
                }
            }
            if (matched == null)
                matched = requested;
            PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null) {
                sender.sendMessage(ChatColor.RED + "PlayerDataManager unavailable.");
                return true;
            }
            long defaultSeconds = plugin.getKeyConfig().getLong("keys-countdown.minutes", 0) * 60L
                    + plugin.getKeyConfig().getLong("keys-countdown.seconds", 0);
            // support '*' for all online players
            if ("*".equals(playerName)) {
                java.util.Collection<? extends Player> online = Bukkit.getOnlinePlayers();
                if (online.isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "No online players to apply to.");
                    return true;
                }
                for (Player op : online) {
                    PlayerData pd = mgr.getOrCreate(op.getUniqueId(), op.getName(), defaultSeconds);
                    int before = pd.getKeys(matched);
                    int after = Math.max(0, before - amount);
                    pd.setKeys(matched, after);
                    mgr.savePlayer(op.getUniqueId());
                }
                sender.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        "&aRemoved " + amount + "x " + matched + " from " + online.size() + " players."));
                return true;
            }

            PlayerData pd = mgr.getOrCreate(off.getUniqueId(), displayName, defaultSeconds);
            int before = pd.getKeys(matched);
            int after = Math.max(0, before - amount);
            pd.setKeys(matched, after);
            mgr.savePlayer(off.getUniqueId());
            try {
                String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.removed",
                        "&aRemoved {amount}x {key} from {player}. New total: {total}.");
                String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                        .replace("{total}", Integer.toString(pd.getKeys(matched))).replace("{player}", displayName);
                msg = org.bukkit.ChatColor.translateAlternateColorCodes('&', msg);
                sender.sendMessage(msg);
            } catch (Throwable ignored) {
                sender.sendMessage(ChatColor.GREEN + "Removed " + amount + " " + matched + " key(s) from " + displayName
                        + ". New total: " + pd.getKeys(matched));
            }
            if (off.isOnline()) {
                Player online = Bukkit.getPlayer(off.getUniqueId());
                if (online != null) {
                    try {
                        String tpl = plugin.getKeyConfig().getString("keys-countdown.messages.received",
                                "&aYou received {amount}x {key} key! Total {total}.");
                        String msg = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(-amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        String raw = tpl.replace("{key}", matched).replace("{amount}", Integer.toString(amount))
                                .replace("{total}", Integer.toString(pd.getKeys(matched)))
                                .replace("{player}", online.getName());
                        try {
                            int a = raw.indexOf('[');
                            int b = raw.indexOf(']', a);
                            if (a >= 0 && b > a) {
                                String beforeRaw = raw.substring(0, a);
                                String clickableRaw = raw.substring(a, b + 1);
                                String afterRaw = raw.substring(b + 1);
                                if (beforeRaw.length() >= 2 && beforeRaw.charAt(beforeRaw.length() - 2) == '&') {
                                    String code = beforeRaw.substring(beforeRaw.length() - 2);
                                    clickableRaw = code + clickableRaw;
                                    beforeRaw = beforeRaw.substring(0, beforeRaw.length() - 2);
                                }
                                net.md_5.bungee.api.chat.TextComponent t1 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', beforeRaw));
                                net.md_5.bungee.api.chat.TextComponent t2 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', clickableRaw));
                                net.md_5.bungee.api.chat.TextComponent t3 = new net.md_5.bungee.api.chat.TextComponent(
                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', afterRaw));
                                t2.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                                        net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/warp crate"));
                                t2.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                                        net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                                        new net.md_5.bungee.api.chat.ComponentBuilder("Click to teleport").create()));
                                online.spigot().sendMessage(t1, t2, t3);
                            } else {
                                online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                            }
                        } catch (Throwable ignored) {
                            online.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            return true;
        }

        sender.sendMessage(ChatColor.YELLOW + "Usage: /key give <player> <key> <amount>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            subs.add("give");
            subs.add("set");
            subs.add("remove");
            return subs;
        }
        if (args.length == 2) {
            List<String> names = new ArrayList<>();
            names.add("*");
            for (Player p : Bukkit.getOnlinePlayers())
                names.add(p.getName());
            return names;
        }
        if (args.length == 3) {
            // suggest available keys (normalized names)
            List<String> keys = new ArrayList<>();
            for (String ak : plugin.getKeyConfig().getStringList("keys-countdown.available-keys")) {
                keys.add(plugin.normalizeKeyName(ak));
            }
            return keys;
        }
        return Collections.emptyList();
    }
}
