package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PayCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private final Pattern HEX_PATTERN = Pattern.compile("#[a-fA-F0-9]{6}");

    public PayCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!command.getName().equalsIgnoreCase("pay")) return false;

        var reg = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        Economy econ = reg == null ? null : reg.getProvider();
        if (econ == null) {
            sender.sendMessage(ChatColor.RED + "Economy service not available.");
            return true;
        }

        if (!(sender instanceof Player payer)) {
            sender.sendMessage(ChatColor.RED + "This command can only be used by players.");
            return true;
        }

        if (args.length < 2) {
            payer.sendMessage(ChatColor.RED + "Usage: /pay <player> <amount>");
            playErrorSound(payer);
            return true;
        }

        // Allow Offline Players
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        
        // CHECK: If player has never joined
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            String errorMsg = ChatColor.RED + "That user does not exist.";
            
            // 1. Send to Chat
            payer.sendMessage(errorMsg);
            
            // 2. Send to Action Bar
            payer.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(errorMsg));
            
            // 3. Play Sound
            playErrorSound(payer);
            return true;
        }

        if (target.getUniqueId().equals(payer.getUniqueId())) {
            payer.sendMessage(ChatColor.RED + "You cannot pay yourself.");
            playErrorSound(payer);
            return true;
        }

        double amount;
        try {
            amount = parseAmount(args[1]);
        } catch (NumberFormatException e) {
            payer.sendMessage(ChatColor.RED + "Invalid amount.");
            playErrorSound(payer);
            return true;
        }

        if (amount <= 0) {
            payer.sendMessage(ChatColor.RED + "Invalid amount.");
            playErrorSound(payer);
            return true;
        }

        double payerBal = econ.getBalance(payer);
        if (payerBal < amount) {
            payer.sendMessage(ChatColor.RED + "You do not have enough money.");
            playErrorSound(payer);
            return true;
        }

        EconomyResponse resp = econ.withdrawPlayer(payer, amount);
        if (!resp.transactionSuccess()) {
            payer.sendMessage(ChatColor.RED + "Failed to withdraw funds: " + resp.errorMessage);
            playErrorSound(payer);
            return true;
        }
        
        EconomyResponse resp2 = econ.depositPlayer(target, amount);
        if (!resp2.transactionSuccess()) {
            econ.depositPlayer(payer, amount);
            payer.sendMessage(ChatColor.RED + "Failed to send funds: " + resp2.errorMessage);
            playErrorSound(payer);
            return true;
        }

        // --- SUCCESS ---
        String symbol = "$"; 
        String formattedAmount = symbol + formatCompact(amount);
        String targetName = target.getName() != null ? target.getName() : args[0];

        // Payer Message
        String payerMsg = colorize("&7You paid #E5D0AE" + targetName + " &a" + formattedAmount + "&7.");
        payer.sendMessage(payerMsg);
        payer.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(payerMsg));

        // Receiver Message (Only if online)
        if (target.isOnline()) {
            Player onlineTarget = target.getPlayer();
            if (onlineTarget != null) {
                String targetMsg = colorize("#E5D0AE" + payer.getName() + " &7paid you &a" + formattedAmount + "&7.");
                onlineTarget.sendMessage(targetMsg);
                onlineTarget.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(targetMsg));

                try {
                    onlineTarget.playSound(onlineTarget.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
                } catch (Exception ignored) {}
            }
        }

        return true;
    }

    private void playErrorSound(Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Exception ignored) {}
    }

    private double parseAmount(String rawInput) throws NumberFormatException {
        if (rawInput == null) throw new NumberFormatException("null");
        String value = rawInput.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
        if (value.isEmpty()) throw new NumberFormatException("empty");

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
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!command.getName().equalsIgnoreCase("pay")) return List.of();
        if (args.length == 1) {
            List<String> players = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
            return partialMatches(args[0], players);
        }
        if (args.length == 2) {
            return partialMatches(args[1], List.of("100", "1k", "10k", "1m"));
        }
        return List.of();
    }

    private List<String> partialMatches(String token, List<String> options) {
        List<String> matches = new ArrayList<>();
        StringUtil.copyPartialMatches(token == null ? "" : token, options, matches);
        return matches;
    }
}