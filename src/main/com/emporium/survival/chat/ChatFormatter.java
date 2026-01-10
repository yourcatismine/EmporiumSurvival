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
     * Supported placeholders: {prefix}, {name}, {displayname}, {message}
     */
    public String format(Player player, String message) {
        if (player == null)
            return formatConsole(message);
        String baseCfg = plugin.getChatConfig().getString("chat-format", "{prefix}{name}: {message}");
        String noPrefixCfg = plugin.getChatConfig().getString("chat-format-no-prefix", "{name}: {message}");

        // Determine prefix early so we can pick a different config when empty or
        // unresolved
        String prefix = getPrefix(player);
        boolean prefixUnusable = (prefix == null) || prefix.trim().isEmpty() || prefix.contains("%")
                || prefix.toLowerCase().contains("luckperms");
        String cfg = prefixUnusable ? noPrefixCfg : baseCfg;
        if (prefixUnusable)
            prefix = "";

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
                    // Append a reset after the obfuscated name so the following {message} isn't
                    // obfuscated
                    nameToUse = display + org.bukkit.ChatColor.RESET.toString();
                }
            }
        } catch (Throwable ignored) {
        }

        cfg = cfg.replace("{name}", nameToUse);
        cfg = cfg.replace("{displayname}", player.getDisplayName());
        String msg = (message == null ? "" : message);
        // Ensure chat message starts with a reset so prefix colors don't bleed into the
        // message
        msg = org.bukkit.ChatColor.RESET.toString() + msg;
        cfg = cfg.replace("{message}", msg);
        cfg = cfg.replace("{prefix}", prefix == null ? "" : prefix);

        // If MiniMessage is available, try to parse the configured format as
        // MiniMessage
        Object component = tryParseMiniMessageAsComponent(cfg);
        if (component != null) {
            // Try to serialize component to legacy string for sending via plain sendMessage
            try {
                Class<?> legacyClass = Class
                        .forName("net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer");
                java.lang.reflect.Method legacyMethod = null;
                for (java.lang.reflect.Method m : legacyClass.getMethods()) {
                    if ((m.getName().equals("legacyAmpersand") || m.getName().equals("legacySection"))
                            && m.getParameterCount() == 0) {
                        legacyMethod = m;
                        break;
                    }
                }

                if (legacyMethod != null) {
                    Object serializer = legacyMethod.invoke(null);
                    if (serializer != null) {
                        Class<?> compClass = Class.forName("net.kyori.adventure.text.Component");
                        java.lang.reflect.Method serialize = serializer.getClass().getMethod("serialize", compClass);
                        Object out = serialize.invoke(serializer, component);
                        if (out instanceof String)
                            return (String) out;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            Class<?> miniClass = Class.forName("net.kyori.adventure.text.minimessage.MiniMessage");
            // find an instance provider: miniMessage() or get()
            Object miniInstance = null;
            try {
                java.lang.reflect.Method mm = miniClass.getMethod("miniMessage");
                miniInstance = mm.invoke(null);
            } catch (NoSuchMethodException ns) {
                try {
                    java.lang.reflect.Method mm2 = miniClass.getMethod("get");
                    miniInstance = mm2.invoke(null);
                } catch (NoSuchMethodException ns2) {
                    // ignore
                }
            }

            if (miniInstance != null) {
                // nothing else here; we already attempted parse above via
                // tryParseMiniMessageAsComponent
            }
        } catch (Throwable ignored) {
        }

        // Fallback: translate common hex patterns and & codes
        try {
            // convert &#RRGGBB or #RRGGBB to legacy §x format
            java.util.regex.Pattern hexPat = java.util.regex.Pattern.compile("(?i)&?#([A-F0-9]{6})");
            java.util.regex.Matcher matcher = hexPat.matcher(cfg);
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
            cfg = sb.toString();
        } catch (Throwable ignored) {
        }

        return net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', cfg);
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
