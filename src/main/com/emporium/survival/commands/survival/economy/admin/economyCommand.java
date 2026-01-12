package com.emporium.survival.commands.survival.economy.admin;

import com.emporium.survival.EmporiumSurvival;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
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

public class economyCommand implements CommandExecutor, TabCompleter, Listener {

    private final EmporiumSurvival plugin;
    private final Pattern HEX_PATTERN = Pattern.compile("#[a-fA-F0-9]{6}");

    // FAST CACHE: Stores all player names in memory for instant tab completion
    private final Set<String> playerCache = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public economyCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;

        // Register this class as an event listener to catch new joins
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Async Cache Loading
        plugin.getSchedulerAdapter().runTaskAsynchronously(() -> {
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
        if (!sender.hasPermission("emporium.admin.economy")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "Usage: /economy <give|set|remove> <player|*> <amount>");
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

        Economy econ = plugin.getServer().getServicesManager().getRegistration(Economy.class).getProvider();
        if (econ == null) {
            sender.sendMessage(ChatColor.RED + "Economy service unavailable.");
            return true;
        }

        String formattedAmount = "$" + formatCompact(amount);

        // --- WILDCARD LOGIC (*) ---
        if (targetName.equals("*")) {
            int count = 0;
            // Loop through ONLINE players only
            for (Player target : Bukkit.getOnlinePlayers()) {
                boolean success = processTransaction(econ, target, amount, action);
                if (success) {
                    count++;
                    // Optional: Notify the receiver
                    target.sendMessage(
                            colorize("&7Admin updated your balance by &a" + action + "ing " + formattedAmount));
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
            sender.sendMessage(ChatColor.RED + "Player not found.");
            if (sender instanceof Player p)
                playErrorSound(p);
            return true;
        }

        String resolvedName = target.getName() != null ? target.getName() : targetName;
        boolean success = processTransaction(econ, target, amount, action);

        if (success) {
            // Send specific message for single target
            switch (action) {
                case "give" -> sender
                        .sendMessage(colorize("&7Successfully added &a" + formattedAmount + " &7to &f" + resolvedName));
                case "remove" -> sender.sendMessage(
                        colorize("&7Successfully removed &a" + formattedAmount + " &7from &f" + resolvedName));
                case "set" -> sender.sendMessage(
                        colorize("&7Successfully set &f" + resolvedName + "'s &7balance to &a" + formattedAmount));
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

    /**
     * Helper method to handle the specific economy logic.
     * Returns true if successful, false if failed.
     */
    private boolean processTransaction(Economy econ, OfflinePlayer target, double amount, String action) {
        EconomyResponse resp;

        switch (action) {
            case "give":
                resp = econ.depositPlayer(target, amount);
                return resp.transactionSuccess();

            case "remove":
                resp = econ.withdrawPlayer(target, amount);
                return resp.transactionSuccess();

            case "set":
                double current = econ.getBalance(target);
                econ.withdrawPlayer(target, current); // Remove all
                resp = econ.depositPlayer(target, amount); // Add new amount
                return resp.transactionSuccess();

            default:
                return false;
        }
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

    private String formatCompact(double value) {
        double abs = Math.abs(value);
        java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
        if (abs >= 1_000_000_000_000_000.0)
            return df.format(value / 1_000_000_000_000_000.0) + "Q";
        if (abs >= 1_000_000_000_000.0)
            return df.format(value / 1_000_000_000_000.0) + "T";
        if (abs >= 1_000_000_000.0)
            return df.format(value / 1_000_000_000.0) + "B";
        if (abs >= 1_000_000.0)
            return df.format(value / 1_000_000.0) + "M";
        if (abs >= 1_000.0)
            return df.format(value / 1_000.0) + "k";
        return String.format("%d", (long) value);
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
        if (!sender.hasPermission("emporium.admin.economy"))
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