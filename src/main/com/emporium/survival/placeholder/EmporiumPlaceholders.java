package com.emporium.survival.placeholder;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import com.emporium.survival.EmporiumSurvival;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.ChatColor;

import java.util.UUID;

/**
 * Placeholder expansion providing %emporium_countdown% and %emporium_keys%
 */
public class EmporiumPlaceholders extends PlaceholderExpansion {

    private final EmporiumSurvival plugin;

    public EmporiumPlaceholders(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String getIdentifier() {
        return "emporium";
    }

    @Override
    public String getAuthor() {
        return "Emporium";
    }

    @Override
    public String getVersion() {
        return "1.0";
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, String identifier) {
        if (offlinePlayer == null || identifier == null)
            return "";
        UUID uuid = offlinePlayer.getUniqueId();
        // add balance placeholder: %emporium_balance%
        if (identifier.equalsIgnoreCase("balance")) {
            var reg = plugin.getServer().getServicesManager().getRegistration(Economy.class);
            Economy econ = reg == null ? null : reg.getProvider();
            if (econ == null)
                return "0";
            double bal = econ.getBalance(offlinePlayer);
            return formatCompact(bal);
        }
        if (identifier.equalsIgnoreCase("countdown")) {
            // Format per-player countdown as Xm Ys
            com.emporium.survival.manager.PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null)
                return "";
            com.emporium.survival.manager.PlayerData pd = mgr.get(uuid);
            long secs = (pd == null) ? 0L : pd.getCountdownSeconds();
            long m = secs / 60;
            long s = secs % 60;
            return m + "m " + s + "s";
        }
        if (identifier.equalsIgnoreCase("kills")) {
            if (offlinePlayer.isOnline()) {
                return String.valueOf(((Player) offlinePlayer).getStatistic(org.bukkit.Statistic.PLAYER_KILLS));
            }
            return "0";
        }
        if (identifier.equalsIgnoreCase("deaths")) {
            if (offlinePlayer.isOnline()) {
                return String.valueOf(((Player) offlinePlayer).getStatistic(org.bukkit.Statistic.DEATHS));
            }
            return "0";
        }
        if (identifier.equalsIgnoreCase("playtime")) {
            if (offlinePlayer.isOnline()) {
                long ticks = ((Player) offlinePlayer).getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE);
                return formatPlaytime(ticks);
            }
            return "0s";
        }
        if (identifier.equalsIgnoreCase("shards")) {
            com.emporium.survival.manager.PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null)
                return "0";
            com.emporium.survival.manager.PlayerData pd = mgr.get(uuid);
            return formatCompact((pd == null) ? 0.0 : pd.getShards());
        }
        // Build placeholder -> canonical key mapping from config
        java.util.Map<String, String> placeholderMap = new java.util.HashMap<>();
        try {
            // If config provides a map of placeholder-keys, use it: placeholder-id: "Key
            // Name"
            java.util.Map<?, ?> confMap = plugin.getKeyConfig()
                    .getConfigurationSection("keys-countdown.placeholder-keys") == null
                            ? null
                            : plugin.getKeyConfig().getConfigurationSection("keys-countdown.placeholder-keys")
                                    .getValues(false);
            if (confMap != null) {
                for (java.util.Map.Entry<?, ?> e : confMap.entrySet()) {
                    String pid = String.valueOf(e.getKey()).toLowerCase();
                    String kn = String.valueOf(e.getValue());
                    pid = pid.replaceAll("%", ""); // tolerate %common_key%
                    pid = pid.replaceAll("^_+|_+$", "");
                    placeholderMap.put(pid, plugin.normalizeKeyName(kn));
                }
            }
        } catch (Throwable ignored) {
        }

        // Accept several placeholder forms:
        // - %emporium_keys% => uses configured key-reward
        // - %emporium_keys_<id>% => where <id> is key id (after keys_)
        // - %emporium_<id>% => where <id> directly maps to configured placeholder id
        if (identifier.equalsIgnoreCase("keys") || identifier.toLowerCase().startsWith("keys_")
                || placeholderMap.containsKey(identifier.toLowerCase())) {
            com.emporium.survival.manager.PlayerDataManager mgr = plugin.getPlayerDataManager();
            if (mgr == null)
                return "0";
            com.emporium.survival.manager.PlayerData pd = mgr.get(uuid);
            String keyName = null;
            if (identifier.equalsIgnoreCase("keys")) {
                keyName = plugin
                        .normalizeKeyName(plugin.getKeyConfig().getString("keys-countdown.key-reward", "Common"));
            } else if (identifier.toLowerCase().startsWith("keys_")) {
                String id = identifier.substring(5).toLowerCase();
                id = id.replace('_', ' ');
                // try to match available-keys
                java.util.List<String> avail = plugin.getKeyConfig().getStringList("keys-countdown.available-keys");
                keyName = null;
                for (String ak : avail) {
                    if (ak.equalsIgnoreCase(id) || plugin.normalizeKeyName(ak).equalsIgnoreCase(id)) {
                        keyName = plugin.normalizeKeyName(ak);
                        break;
                    }
                }
                if (keyName == null)
                    keyName = plugin.normalizeKeyName(id);
            } else {
                // direct placeholder id mapping
                keyName = placeholderMap.get(identifier.toLowerCase());
            }
            int keysCount = 0;
            if (pd != null && keyName != null)
                keysCount = pd.getKeys(keyName);
            return Integer.toString(keysCount);
        }
        return null;
    }

    private String formatCompact(double value) {
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000_000.0)
            return String.format("%.1f", value / 1_000_000_000_000.0).replaceAll("\\.0", "") + "t";
        if (abs >= 1_000_000_000.0)
            return String.format("%.1f", value / 1_000_000_000.0).replaceAll("\\.0", "") + "b";
        if (abs >= 1_000_000.0)
            return String.format("%.1f", value / 1_000_000.0).replaceAll("\\.0", "") + "m";
        if (abs >= 1_000.0)
            return String.format("%.1f", value / 1_000.0).replaceAll("\\.0", "") + "k";
        if (value == (long) value)
            return String.format("%.0f", value);
        return String.format("%.2f", value).replaceAll("(?:\\.0+)$", "");
    }

    private String formatPlaytime(long ticks) {
        long seconds = ticks / 20;
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long sec = seconds % 60;

        if (days > 0) {
            return days + "d " + hours + "h";
        } else if (hours > 0) {
            return hours + "h " + minutes + "m";
        } else {
            return minutes + "m " + sec + "s";
        }
    }
}
