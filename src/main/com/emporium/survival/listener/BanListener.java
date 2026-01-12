package com.emporium.survival.listener;

import com.emporium.survival.commands.admin.player.OffendPlugin;
import com.emporium.survival.manager.DatabaseManager;
import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class BanListener implements Listener {

    private final OffendPlugin plugin;

    public BanListener(OffendPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST)
    public void onLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();

        if (plugin.getDatabaseManager().isBanned(uuid)) {
            DatabaseManager.BanInfo info = plugin.getDatabaseManager().getBanInfo(uuid);

            if (info != null) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, formatBanMessage(info));
            } else {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, "You are banned.");
            }
        }
    }

    private String formatBanMessage(DatabaseManager.BanInfo info) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String dateStr = sdf.format(new Date(info.date));

        String ordinal = "th";
        if (info.count == 1)
            ordinal = "st";
        else if (info.count == 2)
            ordinal = "nd";
        else if (info.count == 3)
            ordinal = "rd";

        String timeLeft;
        if (info.expire == -1) {
            timeLeft = "Permanent";
        } else {
            long diff = info.expire - System.currentTimeMillis();
            long days = TimeUnit.MILLISECONDS.toDays(diff);
            long hours = TimeUnit.MILLISECONDS.toHours(diff) % 24;
            long mins = TimeUnit.MILLISECONDS.toMinutes(diff) % 60;

            if (days > 0)
                timeLeft = days + " day" + (days != 1 ? "s" : "");
            else if (hours > 0)
                timeLeft = hours + " hour" + (hours != 1 ? "s" : "");
            else
                timeLeft = mins + " minute" + (mins != 1 ? "s" : "");
        }

        String layout = plugin.getOffendConfig().getString("messages.ban_layout");

        // Fallback default if config is missing
        if (layout == null) {
            layout = "&cYou are banned from this server!\n\n" +
                    "&fBanned on: &f%banned_on%\n" +
                    "&fReason: &f%reason%\n" +
                    "&fBan ID: &b#%id%\n\n" +
                    "&fExpires in: &f%time_left%";
        }

        // For system bans (count = 0), remove the offense text from layout
        String processedLayout = layout;
        if (info.count == 0) {
            // Remove offense-related placeholders for system bans
            processedLayout = processedLayout.replaceAll("\\(%count%[^)]*offense\\)", "");
            processedLayout = processedLayout.replaceAll("\\s+\\(offense\\)", "");
        }

        return ChatColor.translateAlternateColorCodes('&', processedLayout
                .replace("%banned_on%", dateStr)
                .replace("%reason%", info.reason)
                .replace("%count%", String.valueOf(info.count))
                .replace("%ordinal%", ordinal)
                .replace("%id%", info.id)
                .replace("%time_left%", timeLeft));
    }
}