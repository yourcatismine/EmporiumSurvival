package com.emporium.survival.commands.survival.economy.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShardsCommand implements CommandExecutor, TabCompleter, Listener {

    private final EmporiumSurvival plugin;
    private final Pattern HEX_PATTERN = Pattern.compile("#[a-fA-F0-9]{6}");

    // FAST CACHE: Stores all player names in memory for instant tab completion
    private final Set<String> playerCache = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public ShardsCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;

        // Register this class as an event listener to catch new joins
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Async Cache Loading
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            for (OfflinePlayer p : Bukkit.getOfflinePlayers()) {
                if (p.getName() != null) {
                    playerCache.add(p.getName());
                }
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        playerCache.add(event.getPlayer().getName());
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        // 1. /shards - View own shards
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Console must specify a player.");
                return true;
            }
            sendBalanceMessage(player, player);
            return true;
        }

        // 2. /shards <player> - View other player's shards
        if (args.length == 1) {
            String targetName = args[0];
            // Check if it's one of the admin subcommands accidentally called with no args
            if (isAdminSubcommand(targetName)) {
                if (!sender.hasPermission("emporium.admin.shards")) {
                    sender.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
                    if (sender instanceof Player p)
                        playErrorSound(p);
                    return true;
                }
                sender.sendMessage(ChatColor.RED + "Usage: /shards <give|set|remove> <player|*> <amount>");
                if (sender instanceof Player p)
                    playErrorSound(p);
                return true;
            }

            // Otherwise, lookup player
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            if (!target.hasPlayedBefore() && !target.isOnline()) {
                String errorMsg = ChatColor.RED + "That user does not exist.";
                sender.sendMessage(errorMsg);
                if (sender instanceof Player p) {
                    playErrorSound(p);
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(errorMsg));
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
            sendBalanceMessage(sender, target);
            return true;
        }

        // 3. Admin Commands: /shards <give|set|remove> <player> <amount>
        // Check Admin Permission first
        if (!sender.hasPermission("emporium.admin.shards")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "Usage: /shards <give|set|remove> <player|*> <amount>");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        String action = args[0].toLowerCase();
        String targetName = args[1];
        String amountStr = args[2];

        double amount;
        try {
            amount = parseAmount(amountStr);
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatColor.RED + "Invalid amount format.");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        if (amount < 0) {
            sender.sendMessage(ChatColor.RED + "Amount cannot be negative.");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        String formattedAmount = formatCompact(amount);

        // --- WILDCARD LOGIC (*) ---
        if (targetName.equals("*")) {
            int count = 0;
            // Loop through ONLINE players only
            for (Player target : Bukkit.getOnlinePlayers()) {
                boolean success = processTransaction(target, amount, action);
                if (success) {
                    count++;
                    // Optional: Notify the receiver
                    target.sendMessage(
                            colorize("&7Admin updated your shards by &a" + action + "ing &5" + formattedAmount));
                }
            }

            sender.sendMessage(
                    colorize("&7Successfully applied &f" + action + " &7to &a" + count + " &7online players."));
            if (sender instanceof Player p)
                playSuccessSound(p);
            return true;
        }

        // --- SINGLE PLAYER LOGIC ---
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            String errorMsg = ChatColor.RED + "That player does not exist.";
            sender.sendMessage(errorMsg);
            if (sender instanceof Player p) {
                playErrorSound(p);
                try {
                    p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(errorMsg));
                } catch (Throwable ignored) {
                }
            }
            return true;
        }

        String resolvedName = target.getName() != null ? target.getName() : targetName;
        boolean success = processTransaction(target, amount, action);

        if (success) {
            // Send specific message for single target
            switch (action) {
                case "give" -> sender.sendMessage(
                        colorize("&7Successfully added &5" + formattedAmount + " &7shards to &f" + resolvedName));
                case "remove" -> sender.sendMessage(
                        colorize("&7Successfully removed &5" + formattedAmount + " &7shards from &f" + resolvedName));
                case "set" -> sender.sendMessage(
                        colorize("&7Successfully set &f" + resolvedName + "'s &7shards to &5" + formattedAmount));
            }
            if (sender instanceof Player p)
                playSuccessSound(p);
        } else {
            sender.sendMessage(ChatColor.RED + "An error occurred while processing the transaction.");
            if (sender instanceof Player p)
                playErrorSound(p);
        }

        return true;
    }

    private boolean isAdminSubcommand(String arg) {
        return arg.equalsIgnoreCase("give") || arg.equalsIgnoreCase("remove") || arg.equalsIgnoreCase("set");
    }

    private void sendBalanceMessage(CommandSender sender, OfflinePlayer target) {
        PlayerData pd = plugin.getPlayerDataManager().get(target.getUniqueId());
        double shards = (pd != null) ? pd.getShards() : 0;
        String formatted = formatCompact(shards);

        String targetName = target.getName() != null ? target.getName() : "Unknown";
        String message = colorize("&7" + targetName + "'s shards: &5" + formatted);

        sender.sendMessage(message);

        // Send actionbar if sender is a player
        if (sender instanceof Player p) {
            try {
                p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                        new net.md_5.bungee.api.chat.TextComponent(message));
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Helper method to handle the specific shards logic.
     * Returns true if successful, false if failed.
     */
    private boolean processTransaction(OfflinePlayer target, double amount, String action) {
        PlayerData pd = plugin.getPlayerDataManager().get(target.getUniqueId());
        // For offline players not in cache, we MUST load them or fail.
        // PlayerDataManager loads ALL at startup, so get(UUID) returns cached data or
        // null if new/never joined.

        if (pd == null) {
            // Try to force load or create if we really want, but usually PD manager handles
            // login.
            // If get returns null, they might have never played or DB error.
            return false;
        }

        switch (action) {
            case "give":
                pd.addShards(amount);
                break;

            case "remove":
                // Safely remove
                double current = pd.getShards();
                pd.setShards(Math.max(0, current - amount));
                break;

            case "set":
                pd.setShards(amount);
                break;

            default:
                return false;
        }

        plugin.getPlayerDataManager().savePlayer(target.getUniqueId());
        return true;
    }

    // --- UTILITIES ---

    private void playSuccessSound(Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        } catch (Exception ignored) {
        }
    }

    private void playErrorSound(Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Exception ignored) {
        }
    }

    private double parseAmount(String rawInput) throws NumberFormatException {
        if (rawInput == null)
            throw new NumberFormatException("null");
        String value = rawInput.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
        if (value.isEmpty())
            throw new NumberFormatException("empty");

        double multiplier = 1d;
        char lastChar = value.charAt(value.length() - 1);
        if (Character.isLetter(lastChar)) {
            switch (lastChar) {
                case 'k' -> multiplier = 1_000d;
                case 'm' -> multiplier = 1_000_000d;
                case 'b' -> multiplier = 1_000_000_000d;
                case 't' -> multiplier = 1_000_000_000_000d;
                default -> throw new NumberFormatException("unknown suffix");
            }
            value = value.substring(0, value.length() - 1);
        }
        return Double.parseDouble(value) * multiplier;
    }

    private String formatCompact(double val) {
        if (val < 1000) {
            java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
            return df.format(val);
        }
        double abs = Math.abs(val);
        java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
        if (abs >= 1_000_000_000_000_000.0)
            return df.format(val / 1_000_000_000_000_000.0) + "Q";
        if (abs >= 1_000_000_000_000.0)
            return df.format(val / 1_000_000_000_000.0) + "T";
        if (abs >= 1_000_000_000.0)
            return df.format(val / 1_000_000_000.0) + "B";
        if (abs >= 1_000_000.0)
            return df.format(val / 1_000_000.0) + "M";
        if (abs >= 1_000.0)
            return df.format(val / 1_000.0) + "k";
        return String.format("%d", (long) val);
    }

    private String colorize(String message) {
        Matcher matcher = HEX_PATTERN.matcher(message);
        while (matcher.find()) {
            String hexCode = message.substring(matcher.start(), matcher.end());
            String replaceSharp = hexCode.replace('#', 'x');
            StringBuilder builder = new StringBuilder();
            for (char c : replaceSharp.toCharArray()) {
                builder.append('&').append(c);
            }
            message = message.replace(hexCode, builder.toString());
        }
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias,
            @NotNull String[] args) {
        if (!sender.hasPermission("emporium.admin.shards"))
            return List.of();

        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], Arrays.asList("give", "set", "remove"), new ArrayList<>());
        }

        // FAST TAB COMPLETION
        if (args.length == 2) {
            // Copy cache to a new list to avoid modifying the original cache set
            List<String> suggestions = new ArrayList<>(playerCache);
            suggestions.add("*"); // Add the wildcard option
            return StringUtil.copyPartialMatches(args[1], suggestions, new ArrayList<>());
        }

        if (args.length == 3) {
            return StringUtil.copyPartialMatches(args[2], Arrays.asList("100", "1k", "10k", "1m"), new ArrayList<>());
        }
        return List.of();
    }
}
