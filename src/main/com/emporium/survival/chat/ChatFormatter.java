package com.emporium.survival.chat;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.entity.Player;

public class ChatFormatter {

    private final EmporiumSurvival plugin;

    public ChatFormatter(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    /**
     * Try to parse configured format into an Adventure Component (returned as
     * Object) using MiniMessage.
     * Returns null if not available or parse failed.
     */
    public Object tryParseMiniMessageAsComponent(String cfg) {
        try {
            Class<?> miniClass = Class.forName("net.kyori.adventure.text.minimessage.MiniMessage");
            Object miniInstance = null;
            try {
                miniInstance = miniClass.getMethod("miniMessage").invoke(null);
            } catch (Throwable ignored) {
            }
            if (miniInstance == null) {
                try {
                    miniInstance = miniClass.getMethod("get").invoke(null);
                } catch (Throwable ignored) {
                }
            }
            if (miniInstance == null)
                return null;

            java.lang.reflect.Method parseMethod = null;
            for (java.lang.reflect.Method m : miniClass.getMethods()) {
                if (!(m.getName().equals("deserialize") || m.getName().equals("parse")))
                    continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length >= 1 && params[0] == String.class) {
                    parseMethod = m;
                    break;
                }
            }
            if (parseMethod == null)
                return null;

            Object component = null;
            try {
                if (parseMethod.getParameterCount() == 1)
                    component = parseMethod.invoke(miniInstance, cfg);
                else
                    component = parseMethod.invoke(miniInstance, new Object[] { cfg });
            } catch (IllegalArgumentException ia) {
                try {
                    component = parseMethod.invoke(miniInstance, new Object[] { cfg, new Object[0] });
                } catch (Throwable ignored) {
                }
            }

            return component;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Format a chat message using the configured `chat-format` value.
     * Returns a BaseComponent array with hover support for the player name.
     * Supported placeholders: {prefix}, {name}, {displayname}, {message}
     */
    public net.md_5.bungee.api.chat.BaseComponent[] formatWithHover(Player player, String message) {
        if (player == null) {
            return new net.md_5.bungee.api.chat.BaseComponent[] {
                    new net.md_5.bungee.api.chat.TextComponent(formatConsole(message))
            };
        }

        String baseCfg = plugin.getChatConfig().getString("chat-format", "{prefix}{name}: {message}");
        String noPrefixCfg = plugin.getChatConfig().getString("chat-format-no-prefix", "{name}: {message}");

        // Determine prefix early
        String prefix = getPrefix(player);
        boolean prefixUnusable = (prefix == null) || prefix.trim().isEmpty() || prefix.contains("%")
                || prefix.toLowerCase().contains("luckperms");
        String cfg = prefixUnusable ? noPrefixCfg : baseCfg;
        if (prefixUnusable)
            prefix = "";

        // First allow plugin-level placeholder resolution
        try {
            cfg = plugin.resolvePlaceholders(cfg, player);
        } catch (Throwable ignored) {
        }

        // Build components
        java.util.List<net.md_5.bungee.api.chat.BaseComponent> components = new java.util.ArrayList<>();

        // Split format by {name} to know where to insert the hoverable name
        String[] parts = cfg.split("\\{name\\}", -1);

        if (parts.length == 1) {
            // No {name} placeholder, just format normally
            String formatted = formatLegacy(player, message, cfg, prefix);
            components.add(new net.md_5.bungee.api.chat.TextComponent(formatted));
        } else {
            // Process parts before name
            String beforeName = parts[0];
            beforeName = beforeName.replace("{prefix}", prefix == null ? "" : prefix);
            beforeName = beforeName.replace("{displayname}", player.getDisplayName());
            beforeName = translateColors(beforeName);

            if (!beforeName.isEmpty()) {
                components.add(new net.md_5.bungee.api.chat.TextComponent(beforeName));
            }

            // Create hoverable name component
            String nameToUse = player.getName();
            try {
                String display = player.getDisplayName();
                if (display != null) {
                    String magic = org.bukkit.ChatColor.MAGIC.toString();
                    if (display.contains(magic) || display.equals(magic + "xyza")) {
                        nameToUse = display + org.bukkit.ChatColor.RESET.toString();
                    }
                }
            } catch (Throwable ignored) {
            }

            net.md_5.bungee.api.chat.TextComponent nameComponent = new net.md_5.bungee.api.chat.TextComponent(
                    translateColors(nameToUse));

            // Add hover event
            try {
                java.util.List<String> hoverLore = plugin.getChatConfig().getStringList("hover-lore");
                if (hoverLore != null && !hoverLore.isEmpty()) {
                    StringBuilder hoverText = new StringBuilder();
                    for (int i = 0; i < hoverLore.size(); i++) {
                        String line = hoverLore.get(i);
                        line = replacePlaceholders(line, player);
                        line = translateColors(line);
                        hoverText.append(line);
                        if (i < hoverLore.size() - 1) {
                            hoverText.append("\n");
                        }
                    }

                    nameComponent.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                            net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                            new net.md_5.bungee.api.chat.ComponentBuilder(hoverText.toString()).create()));
                }

                // Add click event to view stats
                nameComponent.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                        net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND,
                        "/stats " + player.getName()));
            } catch (Throwable ignored) {
            }

            components.add(nameComponent);

            // Process parts after name
            if (parts.length > 1) {
                String afterName = parts[1];
                String msg = (message == null ? "" : message);
                msg = org.bukkit.ChatColor.RESET.toString() + msg;
                afterName = afterName.replace("{message}", msg);
                afterName = afterName.replace("{prefix}", prefix == null ? "" : prefix);
                afterName = afterName.replace("{displayname}", player.getDisplayName());
                afterName = translateColors(afterName);

                components.add(new net.md_5.bungee.api.chat.TextComponent(afterName));
            }
        }

        return components.toArray(new net.md_5.bungee.api.chat.BaseComponent[0]);
    }

    /**
     * Legacy format method for backward compatibility
     */
    public String format(Player player, String message) {
        if (player == null)
            return formatConsole(message);
        String baseCfg = plugin.getChatConfig().getString("chat-format", "{prefix}{name}: {message}");
        String noPrefixCfg = plugin.getChatConfig().getString("chat-format-no-prefix", "{name}: {message}");

        String prefix = getPrefix(player);
        boolean prefixUnusable = (prefix == null) || prefix.trim().isEmpty() || prefix.contains("%")
                || prefix.toLowerCase().contains("luckperms");
        String cfg = prefixUnusable ? noPrefixCfg : baseCfg;
        if (prefixUnusable)
            prefix = "";

        return formatLegacy(player, message, cfg, prefix);
    }

    private String formatLegacy(Player player, String message, String cfg, String prefix) {
        // First allow plugin-level placeholder resolution (biome, mace, etc.)
        try {
            cfg = plugin.resolvePlaceholders(cfg, player);
        } catch (Throwable ignored) {
        }

        // Basic replacements
        String nameToUse = player.getName();
        try {
            String display = player.getDisplayName();
            if (display != null) {
                String magic = org.bukkit.ChatColor.MAGIC.toString();
                if (display.contains(magic) || display.equals(magic + "xyza")) {
                    nameToUse = display + org.bukkit.ChatColor.RESET.toString();
                }
            }
        } catch (Throwable ignored) {
        }

        cfg = cfg.replace("{name}", nameToUse);
        cfg = cfg.replace("{displayname}", player.getDisplayName());
        String msg = (message == null ? "" : message);
        msg = org.bukkit.ChatColor.RESET.toString() + msg;
        cfg = cfg.replace("{message}", msg);
        cfg = cfg.replace("{prefix}", prefix == null ? "" : prefix);

        return translateColors(cfg);
    }

    private String replacePlaceholders(String text, Player player) {
        // Handle prefix intelligently - skip if it's unusable
        String prefix = getPrefix(player);
        boolean prefixUnusable = (prefix == null) || prefix.trim().isEmpty() || prefix.contains("%")
                || prefix.toLowerCase().contains("luckperms");

        // Replace %prefix%%player% pattern
        if (text.contains("%prefix%")) {
            if (prefixUnusable) {
                // Remove prefix placeholder entirely, just show player name
                text = text.replace("%prefix%%player%", "%player%");
                text = text.replace("%prefix%", "");
            } else {
                text = text.replace("%prefix%", prefix);
            }
        }

        // Replace custom placeholders
        text = text.replace("%player%", player.getName());

        // Replace money placeholder via Vault
        if (text.contains("%money%")) {
            try {
                net.milkbowl.vault.economy.Economy econ = plugin.getServer().getServicesManager()
                        .getRegistration(net.milkbowl.vault.economy.Economy.class).getProvider();
                if (econ != null) {
                    double bal = econ.getBalance(player);
                    text = text.replace("%money%", abbreviatePrice(bal));
                }
            } catch (Throwable ignored) {
            }
        }

        // Replace kills placeholder
        if (text.contains("%kills%")) {
            try {
                int kills = player.getStatistic(org.bukkit.Statistic.PLAYER_KILLS);
                text = text.replace("%kills%", String.valueOf(kills));
            } catch (Throwable ignored) {
                text = text.replace("%kills%", "0");
            }
        }

        // Replace deaths placeholder
        if (text.contains("%deaths%")) {
            try {
                int deaths = player.getStatistic(org.bukkit.Statistic.DEATHS);
                text = text.replace("%deaths%", String.valueOf(deaths));
            } catch (Throwable ignored) {
                text = text.replace("%deaths%", "0");
            }
        }

        // Replace playtime placeholder
        if (text.contains("%playtime%"))

        {
            try {
                int ticks = player.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE);
                text = text.replace("%playtime%", formatPlaytime(ticks));
            } catch (Throwable ignored) {
                text = text.replace("%playtime%", "0s");
            }
        }

        // Replace shards placeholder
        if (text.contains("%shards%")) {
            com.emporium.survival.manager.PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
            double shards = (pd != null) ? pd.getShards() : 0;
            text = text.replace("%shards%", abbreviatePrice(shards));
        }

        // Try PlaceholderAPI for advanced placeholders
        try {
            Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            java.lang.reflect.Method found = null;
            for (java.lang.reflect.Method m : papi.getMethods()) {
                if (!m.getName().equals("setPlaceholders"))
                    continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2 && params[1] == String.class
                        && params[0].isAssignableFrom(org.bukkit.OfflinePlayer.class)) {
                    found = m;
                    break;
                }
            }
            if (found != null) {
                Object out = found.invoke(null, player, text);
                if (out instanceof String) {
                    return (String) out;
                }
            }
        } catch (Throwable ignored) {
        }

        return text;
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

    private String abbreviatePrice(double price) {
        if (price < 1000) {
            if (price == (long) price)
                return String.format("%d", (long) price);
            return String.format("%.2f", price);
        }
        final String[] suffix = new String[] { "k", "M", "B", "T" };
        double value = price;
        int idx = -1;
        while (value >= 1000 && idx < suffix.length - 1) {
            value /= 1000.0;
            idx++;
        }
        if (idx == -1)
            return String.format("%.2f", price);
        if (value == (long) value)
            return String.format("%d%s", (long) value, suffix[idx]);
        return String.format("%.1f%s", value, suffix[idx]);
    }

    private String translateColors(String text) {
        // First try hex color patterns
        try {
            java.util.regex.Pattern hexPat = java.util.regex.Pattern.compile("(?i)&#([A-F0-9]{6})");
            java.util.regex.Matcher matcher = hexPat.matcher(text);
            StringBuffer sb = new StringBuffer();
            while (matcher.find()) {
                String hex = matcher.group(1).toLowerCase();
                StringBuilder repl = new StringBuilder("§x");
                for (char c : hex.toCharArray()) {
                    repl.append('§').append(c);
                }
                matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(repl.toString()));
            }
            matcher.appendTail(sb);
            text = sb.toString();
        } catch (Throwable ignored) {
        }

        return net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', text);
    }

    private String formatConsole(String message) {
        String cfg = plugin.getChatConfig().getString("chat-format", "{prefix}{name}: {message}");
        cfg = cfg.replace("{name}", "CONSOLE");
        cfg = cfg.replace("{displayname}", "CONSOLE");
        cfg = cfg.replace("{message}", message == null ? "" : message);
        cfg = cfg.replace("{prefix}", "");
        return net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', cfg);
    }

    private String getPrefix(Player player) {
        // 1) Try PlaceholderAPI %luckperms_prefix% if available (reflection to avoid
        // hard dep)
        // 1) Try LuckPerms API directly (recommended)
        try {
            try {
                net.luckperms.api.LuckPerms lp = net.luckperms.api.LuckPermsProvider.get();
                if (lp != null) {
                    net.luckperms.api.model.user.User user = lp.getUserManager().getUser(player.getUniqueId());
                    if (user != null) {
                        // If player's primary group is the server's default group, treat as no-prefix
                        String p = user.getCachedData().getMetaData().getPrefix();
                        if (p != null) {
                            String check = p.trim();
                            // If prefix appears to include placeholders, try to resolve them via
                            // PlaceholderAPI before treating as unresolved
                            if (check.contains("%") || check.toLowerCase().contains("luckperms")) {
                                try {
                                    Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
                                    java.lang.reflect.Method found = null;
                                    for (java.lang.reflect.Method m : papi.getMethods()) {
                                        if (!m.getName().equals("setPlaceholders"))
                                            continue;
                                        Class<?>[] params = m.getParameterTypes();
                                        if (params.length == 2 && params[1] == String.class
                                                && params[0].isAssignableFrom(org.bukkit.OfflinePlayer.class)) {
                                            found = m;
                                            break;
                                        }
                                        if (params.length == 3
                                                && params[0].isAssignableFrom(org.bukkit.plugin.Plugin.class)
                                                && params[1].isAssignableFrom(org.bukkit.OfflinePlayer.class)
                                                && params[2] == String.class) {
                                            found = m;
                                            break;
                                        }
                                    }
                                    if (found != null) {
                                        Object out = null;
                                        Class<?>[] params = found.getParameterTypes();
                                        if (params.length == 2)
                                            out = found.invoke(null, player, p);
                                        else
                                            out = found.invoke(null, plugin, player, p);
                                        if (out instanceof String) {
                                            String resolved = ((String) out).trim();
                                            if (!resolved.isEmpty())
                                                return (String) out;
                                        }
                                    }
                                } catch (Throwable ignored) {
                                }
                                // if resolution failed, fall through to other fallbacks
                            } else {
                                // Return original prefix (preserve any intentional trailing spaces)
                                return p;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }

        // 2) Try PlaceholderAPI %luckperms_prefix% if available (reflection fallback)
        try {
            Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            java.lang.reflect.Method found = null;
            for (java.lang.reflect.Method m : papi.getMethods()) {
                if (!m.getName().equals("setPlaceholders"))
                    continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2 && params[1] == String.class
                        && params[0].isAssignableFrom(org.bukkit.OfflinePlayer.class)) {
                    found = m; // (OfflinePlayer, String) or (Player, String)
                    break;
                }
                if (params.length == 3 && params[0].isAssignableFrom(org.bukkit.plugin.Plugin.class)
                        && params[1].isAssignableFrom(org.bukkit.OfflinePlayer.class) && params[2] == String.class) {
                    found = m; // (Plugin, OfflinePlayer, String)
                    break;
                }
            }

            if (found != null) {
                Object out = null;
                Class<?>[] params = found.getParameterTypes();
                if (params.length == 2) {
                    out = found.invoke(null, player, "%luckperms_prefix%");
                } else if (params.length == 3) {
                    out = found.invoke(null, plugin, player, "%luckperms_prefix%");
                }
                if (out instanceof String) {
                    String s = (String) out;
                    if (s != null && !s.isEmpty())
                        return s;
                }
            }
        } catch (Throwable ignored) {
        }

        // 3) Fallback to scoreboard team prefix
        try {
            org.bukkit.scoreboard.Team t = player.getScoreboard().getEntryTeam(player.getName());
            if (t != null)
                return t.getPrefix() == null ? "" : t.getPrefix();
        } catch (Throwable ignored) {
        }

        return "";
    }
}
