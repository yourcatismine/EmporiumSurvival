package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import net.milkbowl.vault.economy.Economy;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class BalanceCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private final Pattern HEX_PATTERN = Pattern.compile("#[a-fA-F0-9]{6}");

    public BalanceCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!command.getName().equalsIgnoreCase("balance")) return false;

        var reg = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        Economy econ = reg == null ? null : reg.getProvider();
        if (econ == null) {
            sender.sendMessage(ChatColor.RED + "Economy service not available.");
            if (sender instanceof Player p) playErrorSound(p);
            return true;
        }

        // Case 1: Check Own Balance
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used by players.");
                return true;
            }
            sendBalanceResponse(sender, player, true, player.getName(), econ);
            return true;
        }

        // Case 2: Check Other Player's Balance
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);

        // CHECK: If player has never joined
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            String errorMsg = ChatColor.RED + "That user does not exist.";
            
            // 1. Send to Chat
            sender.sendMessage(errorMsg);
            
            // 2. Send to Action Bar + Sound (if sender is a player)
            if (sender instanceof Player p) {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(errorMsg));
                playErrorSound(p);
            }
            return true;
        }

        String resolvedName = target.getName() != null ? target.getName() : args[0];
        sendBalanceResponse(sender, target, false, resolvedName, econ);
        return true;
    }

    private void sendBalanceResponse(CommandSender sender, OfflinePlayer target, boolean self, String targetName, Economy econ) {
        double balance = econ.getBalance(target);
        String symbol = "$"; 
        String formattedBal = symbol + formatCompact(balance);

        String message;
        if (self) {
            message = colorize("&7You have &a" + formattedBal);
        } else {
            message = colorize("#E5D0AE" + targetName + " &7has &a" + formattedBal);
        }

        sender.sendMessage(message);

        if (sender instanceof Player player) {
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(message));
        }
    }

    private void playErrorSound(Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Exception ignored) {}
    }

    private String formatCompact(double value) {
        double abs = Math.abs(value);
        java.text.DecimalFormat df = new java.text.DecimalFormat("#.##");
        if (abs >= 1_000_000_000_000_000.0) return df.format(value / 1_000_000_000_000_000.0) + "Q";
        if (abs >= 1_000_000_000_000.0)     return df.format(value / 1_000_000_000_000.0) + "T";
        if (abs >= 1_000_000_000.0)         return df.format(value / 1_000_000_000.0) + "B";
        if (abs >= 1_000_000.0)             return df.format(value / 1_000_000.0) + "M";
        if (abs >= 1_000.0)                 return df.format(value / 1_000.0) + "k";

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
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (!command.getName().equalsIgnoreCase("balance")) return List.of();
        if (args.length == 1) {
            List<String> playerNames = Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .collect(Collectors.toList());
            return partialMatches(args[0], playerNames);
        }
        return List.of();
    }

    private List<String> partialMatches(String token, List<String> options) {
        List<String> matches = new ArrayList<>();
        StringUtil.copyPartialMatches(token == null ? "" : token, options, matches);
        return matches;
    }
}