package com.emporium.survival.chat;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PrivateMessageListener implements Listener {

    private final EmporiumSurvival plugin;
    private final Map<java.util.UUID, java.util.UUID> lastMessaged = new ConcurrentHashMap<>();
    // Chat filter copies (per-player PM state)
    private static final long COOLDOWN_TIME = 2000; // 2000ms = 2 Seconds
    private final Map<java.util.UUID, Long> pmCooldowns = new ConcurrentHashMap<>();
    private final Map<java.util.UUID, String> lastPmMessages = new ConcurrentHashMap<>();
    private YamlConfiguration settingsCfg = null;

    public PrivateMessageListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        java.util.UUID uuid = event.getPlayer().getUniqueId();
        pmCooldowns.remove(uuid);
        lastPmMessages.remove(uuid);
        lastMessaged.remove(uuid);
    }

    private String hexToLegacy(String hex) {
        String h = hex.trim();
        if (h.startsWith("#")) h = h.substring(1);
        h = h.toLowerCase();
        StringBuilder sb = new StringBuilder("§x");
        for (char c : h.toCharArray()) { sb.append('§').append(c); }
        return sb.toString();
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage();
        String lower = msg.toLowerCase();
        Player sender = e.getPlayer();
        String[] aliases = {"/msg ", "/tell ", "/w ", "/whisper ", "/t ", "/m "};
        String used = null;
        for (String a : aliases) { if (lower.startsWith(a)) { used = a; break; } }
        if (used == null) {
            if (lower.startsWith("/r ") || lower.equals("/r") || lower.startsWith("/reply ")) used = "/r ";
            else return;
        }
        e.setCancelled(true);

        if (used.equals("/r ")) {
            int idx = msg.indexOf(' ');
            if (idx == -1) { sender.sendMessage(org.bukkit.ChatColor.RED + "Usage: /r <message>"); return; }
            String message = msg.substring(idx + 1).trim();
            if (message.isEmpty()) {
                sender.sendMessage(org.bukkit.ChatColor.RED + "Usage: /r <message>");
                return;
            }
            java.util.UUID targetId = lastMessaged.get(sender.getUniqueId());
            if (targetId == null) {
                sender.sendMessage(org.bukkit.ChatColor.RED + "No one to reply to.");
                return;
            }
            Player target = Bukkit.getPlayer(targetId);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(org.bukkit.ChatColor.RED + "Player is not online.");
                return;
            }
            if (target.getUniqueId().equals(sender.getUniqueId())) {
                sender.sendMessage(org.bukkit.ChatColor.RED + "You can't message yourself.");
                return;
            }
            try {
                if (com.emporium.survival.manager.IgnoreManager.isIgnored(target.getUniqueId(), sender.getUniqueId())) {
                    sender.sendMessage(org.bukkit.ChatColor.GRAY + "You are ignored by this player");
                    return;
                }
            } catch (Throwable ignored) {}
            // Check if target has private messages disabled (reply flow)
            try {
                if (com.emporium.survival.manager.UserSettings.isPrivateMessagesDisabled(target.getUniqueId())) {
                    String notifyMsg = "&4User disabled private messages";
                    sender.sendMessage(ChatColor.translateAlternateColorCodes('&', notifyMsg));
                    try { sender.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.translateAlternateColorCodes('&', notifyMsg))); } catch (Throwable ignored) {}
                    try { sender.playSound(sender.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                    return;
                }
            } catch (Throwable ignored) {}
            // Chat filter: bypass permission
            try {
                if (!sender.hasPermission("emporium.chat.bypass")) {
                    // Cooldown check
                    long now = System.currentTimeMillis();
                    if (pmCooldowns.containsKey(sender.getUniqueId())) {
                        long last = pmCooldowns.get(sender.getUniqueId());
                        long diff = now - last;
                        if (diff < COOLDOWN_TIME) {
                            long remainingMillis = COOLDOWN_TIME - diff;
                            long secondsLeft = (remainingMillis / 1000) + 1;
                            sender.sendMessage(org.bukkit.ChatColor.RED + "Please wait " + secondsLeft + " second" + (secondsLeft != 1 ? "s" : "") + " before your next message.");
                            return;
                        }
                    }
                    // Anti-repeat check
                    if (lastPmMessages.containsKey(sender.getUniqueId())) {
                        String last = lastPmMessages.get(sender.getUniqueId());
                        if (last != null && last.equalsIgnoreCase(message)) {
                            sender.sendMessage(org.bukkit.ChatColor.RED + "Please do not repeat the same (or similar) message.");
                            return;
                        }
                    }
                    // Passed checks: update state below after sending
                }
            } catch (Throwable ignored) {}
            sendPrivate(sender, target, message);
            // update pm state
            pmCooldowns.put(sender.getUniqueId(), System.currentTimeMillis());
            lastPmMessages.put(sender.getUniqueId(), message);
            lastMessaged.put(sender.getUniqueId(), target.getUniqueId());
            lastMessaged.put(target.getUniqueId(), sender.getUniqueId());
            return;
        }

        String[] parts = msg.split(" ", 3);
        if (parts.length < 3) {
            sender.sendMessage(org.bukkit.ChatColor.RED + "Usage: /msg <player> <message>");
            return;
        }
        String targetName = parts[1];
        String message = parts[2];
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(org.bukkit.ChatColor.RED + "Player is not online.");
            return;
        }
        try {
            if (com.emporium.survival.manager.IgnoreManager.isIgnored(target.getUniqueId(), sender.getUniqueId())) {
                sender.sendMessage(org.bukkit.ChatColor.GRAY + "You are ignored by this player");
                return;
            }
        } catch (Throwable ignored) {}
        if (target.getUniqueId().equals(sender.getUniqueId())) {
            sender.sendMessage(org.bukkit.ChatColor.RED + "You can't message yourself.");
            return;
        }
        // Check if target has private messages disabled
        try {
            if (com.emporium.survival.manager.UserSettings.isPrivateMessagesDisabled(target.getUniqueId())) {
                String notifyMsg = "&cUser disabled private messages";
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&', notifyMsg));
                try { sender.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(ChatColor.translateAlternateColorCodes('&', notifyMsg))); } catch (Throwable ignored) {}
                try { sender.playSound(sender.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); } catch (Throwable ignored) {}
                return;
            }
        } catch (Throwable ignored) {}
        // Chat filter: bypass permission
        try {
            if (!sender.hasPermission("emporium.chat.bypass")) {
                long now = System.currentTimeMillis();
                if (pmCooldowns.containsKey(sender.getUniqueId())) {
                    long last = pmCooldowns.get(sender.getUniqueId());
                    long diff = now - last;
                    if (diff < COOLDOWN_TIME) {
                        long remainingMillis = COOLDOWN_TIME - diff;
                        long secondsLeft = (remainingMillis / 1000) + 1;
                        sender.sendMessage(org.bukkit.ChatColor.RED + "Please wait " + secondsLeft + " second" + (secondsLeft != 1 ? "s" : "") + " before your next message.");
                        return;
                    }
                }
                if (lastPmMessages.containsKey(sender.getUniqueId())) {
                    String last = lastPmMessages.get(sender.getUniqueId());
                    if (last != null && last.equalsIgnoreCase(message)) {
                        sender.sendMessage(org.bukkit.ChatColor.RED + "Please do not repeat the same (or similar) message.");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (target.getUniqueId().equals(sender.getUniqueId())) {
            sender.sendMessage(org.bukkit.ChatColor.RED + "You can't message yourself.");
            return;
        }
        sendPrivate(sender, target, message);
        // update pm state
        pmCooldowns.put(sender.getUniqueId(), System.currentTimeMillis());
        lastPmMessages.put(sender.getUniqueId(), message);
        lastMessaged.put(sender.getUniqueId(), target.getUniqueId());
        lastMessaged.put(target.getUniqueId(), sender.getUniqueId());
    }

    private void sendPrivate(Player sender, Player target, String message) {
        String hex = hexToLegacy("#E5D0AE");
        String arrow = "§7-> ";
        String msgPart = "§f" + message;
        String sMsg = hex + "YOU " + arrow + hex + target.getName() + ": " + msgPart;
        String tMsg = hex + sender.getName() + " " + arrow + hex + "YOU: " + msgPart;
        try { sender.sendMessage(sMsg); } catch (Throwable ignored) {}
        try { target.sendMessage(tMsg); } catch (Throwable ignored) {}
    }

    private void loadSettingsCfg() {
        if (settingsCfg != null) return;
        try {
            File sfolder = new File(plugin.getDataFolder(), "settings");
            File settingsFile = new File(plugin.getDataFolder(), "settings/config.yml");
            if (!settingsFile.exists()) {
                try {
                    java.io.InputStream is = plugin.getResource("settings/config.yml");
                    if (is != null) {
                        settingsCfg = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(is, StandardCharsets.UTF_8));
                        return;
                    }
                } catch (Throwable ignored) {}
            } else {
                settingsCfg = YamlConfiguration.loadConfiguration(settingsFile);
                return;
            }
        } catch (Throwable ignored) {}
        settingsCfg = null;
    }

    private String getSettingString(String path, String def) {
        loadSettingsCfg();
        try {
            if (settingsCfg != null && settingsCfg.contains(path)) return settingsCfg.getString(path, def);
        } catch (Throwable ignored) {}
        try { return plugin.getConfig().getString(path, def); } catch (Throwable ignored) { return def; }
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            org.bukkit.Sound sound = org.bukkit.Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }
}
