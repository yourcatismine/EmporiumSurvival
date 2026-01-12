package com.emporium.survival.commands.admin;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.chat.ChatFormatter;
import com.emporium.survival.manager.UserSettings;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
// BukkitRunnable import removed
import net.md_5.bungee.api.ChatColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AnnounceCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private org.bukkit.scheduler.BukkitTask countdownTask = null;
    private int countdownSeconds = 0;

    public AnnounceCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("emporium.admin.announce")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to do that.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /announce <text> | /announce countdown <seconds|stop>");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("countdown")) {
            if (args.length < 2) {
                sender.sendMessage(
                        ChatColor.YELLOW + "Usage: /announce countdown <seconds> | /announce countdown stop");
                return true;
            }
            String arg = args[1].toLowerCase();
            if (arg.equals("stop")) {
                if (countdownTask != null) {
                    countdownTask.cancel();
                    countdownTask = null;
                    sender.sendMessage(ChatColor.GREEN + "Announcement countdown stopped.");
                } else {
                    sender.sendMessage(ChatColor.YELLOW + "No countdown is currently running.");
                }
                return true;
            }

            int seconds = 0;
            try {
                seconds = Integer.parseInt(arg);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(ChatColor.RED + "Seconds must be a number.");
                return true;
            }
            if (seconds <= 0) {
                sender.sendMessage(ChatColor.RED + "Seconds must be positive.");
                return true;
            }

            // Start countdown
            if (countdownTask != null)
                countdownTask.cancel();
            countdownSeconds = seconds;

            final String titleText = "&#E5D0AE&lᴀ&#E5D0AE&lɴ&#E5D0AE&lɴ&#E5D0AE&lᴏ&#E5D0AE&lᴜ&#E5D0AE&lɴ&#E5D0AE&lᴄ&#E5D0AE&lᴇ&#E5D0AE&lᴍ&#E5D0AE&lᴇ&#E5D0AE&lɴ&#E5D0AE&lᴛ&#E5D0AE&lѕ";

            countdownTask = plugin.getSchedulerAdapter().runTaskTimer(() -> {
                try {
                    if (countdownSeconds <= 0) {
                        // finish: play announcement sound and cancel
                        broadcastFinalAnnouncement(titleText);
                        if (countdownTask != null)
                            countdownTask.cancel();
                        countdownTask = null;
                        return;
                    }

                    String subtitle = "#E5D0AE" + countdownSeconds + "&f ѕᴇᴄᴏɴᴅѕ";
                    String t = colorize(titleText);
                    String s = colorize(subtitle);
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendTitle(t, s, 5, 100, 5); // show title/subtitle for 5 seconds
                        // tick sound for countdown
                        try {
                            org.bukkit.Sound sname = org.bukkit.Sound.valueOf("UI_BUTTON_CLICK");
                            p.playSound(p.getLocation(), sname, 1.0f, 1.0f);
                        } catch (Throwable t2) {
                            try {
                                org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_EXPERIENCE_ORB_PICKUP");
                                p.playSound(p.getLocation(), s2, 1.0f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    countdownSeconds -= 1;
                } catch (Throwable ignored) {
                }
            }, 0L, 20L);
            sender.sendMessage(ChatColor.GREEN + "Announcement countdown started for " + seconds + " seconds.");
            return true;
        }

        if (sub.equals("serverrestart")) {
            if (args.length < 3) {
                sender.sendMessage(
                        ChatColor.YELLOW + "Usage: /announce serverrestart <seconds|MM:SS|HH:MM:SS|1h> <reason>");
                return true;
            }
            // parse time argument
            String timeArg = args[1];
            int totalSeconds = parseTimeString(timeArg);
            if (totalSeconds <= 0) {
                sender.sendMessage(ChatColor.RED + "Invalid time format.");
                return true;
            }
            // combine remaining args as reason
            StringBuilder rs = new StringBuilder();
            for (int i = 2; i < args.length; i++) {
                if (i > 2)
                    rs.append(' ');
                rs.append(args[i]);
            }
            String reason = rs.toString();

            // start or replace existing countdown task
            if (countdownTask != null)
                countdownTask.cancel();
            countdownSeconds = totalSeconds;
            final String titleText = "&#E5D0AE&lᴀ&#E5D0AE&lɴ&#E5D0AE&lɴ&#E5D0AE&lᴏ&#E5D0AE&lᴜ&#E5D0AE&lɴ&#E5D0AE&lᴄ&#E5D0AE&lᴇ&#E5D0AE&lᴍ&#E5D0AE&lᴇ&#E5D0AE&lɴ&#E5D0AE&lᴛ&#E5D0AE&lѕ";

            // restart countdown: requires state (remaining) which is local in original
            // code.
            // Converting to use class field or effectively final wrapper.
            // Since `countdownSeconds` is instance field, we can use it, but original code
            // had `int remaining = countdownSeconds` inside Runnable to isolate it?
            // Actually, `countdownSeconds` was modified in previous lambda, but here inner
            // variable `remaining` was used.
            // I will use a custom array wrapper for state to be safe.
            final int[] restartRemaining = { countdownSeconds };

            countdownTask = plugin.getSchedulerAdapter().runTaskTimer(() -> {
                try {
                    if (restartRemaining[0] <= 0) {
                        // final: announce restart now
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.sendTitle(colorize(titleText), colorize("&c&lRestarting now!"), 5, 100, 5);
                            try {
                                org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_ENDER_DRAGON_GROWL");
                                p.playSound(p.getLocation(), s2, 1.0f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                        }
                        Bukkit.getConsoleSender().sendMessage("Server restart: " + reason);
                        if (countdownTask != null)
                            countdownTask.cancel();
                        countdownTask = null;
                        return;
                    }

                    // update action-bar only (title/subtitle shown once at start)
                    String actionBar = colorize(formatActionBarText(restartRemaining[0]));
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        // tick sound
                        try {
                            org.bukkit.Sound sname = org.bukkit.Sound.valueOf("UI_BUTTON_CLICK");
                            p.playSound(p.getLocation(), sname, 1.0f, 1.0f);
                        } catch (Throwable ignored) {
                        }
                        try {
                            net.md_5.bungee.api.chat.TextComponent ac = new net.md_5.bungee.api.chat.TextComponent(
                                    actionBar);
                            p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, ac);
                        } catch (Throwable ignored) {
                        }
                    }
                    restartRemaining[0] -= 1;
                } catch (Throwable ignored) {
                }
            }, 0L, 20L);
            sender.sendMessage(ChatColor.GREEN + "Server restart countdown started for " + totalSeconds + " seconds.");
            return true;
        }

        // Normal announcement: combine remaining args into message
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0)
                sb.append(' ');
            sb.append(args[i]);
        }
        String message = sb.toString();

        final String titleText = "&#E5D0AE&lᴀ&#E5D0AE&lɴ&#E5D0AE&lɴ&#E5D0AE&lᴏ&#E5D0AE&lᴜ&#E5D0AE&lɴ&#E5D0AE&lᴄ&#E5D0AE&lᴇ&#E5D0AE&lᴍ&#E5D0AE&lᴇ&#E5D0AE&lɴ&#E5D0AE&lᴛ&#E5D0AE&lѕ";
        String subtitle = message;

        broadcastAnnouncement(titleText, subtitle, message);

        return true;
    }

    private void broadcastAnnouncement(String rawTitle, String rawSubtitle, String chatMessage) {
        String t = colorize(rawTitle);
        String s = colorize(rawSubtitle);

        ChatFormatter cf = new ChatFormatter(plugin);

        // Title + subtitle to all players
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(t, s, 10, 70, 20);
            // play global announcement sound
            try {
                org.bukkit.Sound sname = org.bukkit.Sound.valueOf("ENTITY_ENDER_DRAGON_GROWL");
                p.playSound(p.getLocation(), sname, 1.0f, 1.0f);
            } catch (Throwable t2) {
                try {
                    org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_WITHER_SPAWN");
                    p.playSound(p.getLocation(), s2, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            }
        }

        // Chat message (do not show countdown format here)
        String chat = rawTitle + " &f- " + chatMessage;
        // convert hex and & codes
        chat = colorize(chat);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (UserSettings.isHideChat(p.getUniqueId()))
                continue;
            p.sendMessage(chat);
        }
        // console
        Bukkit.getConsoleSender().sendMessage(ChatColor.stripColor(chat));
    }

    private void broadcastFinalAnnouncement(String rawTitle) {
        // When countdown reaches zero, show the same announcement title with small
        // subtitle and play final sound
        String t = colorize(rawTitle);
        String s = colorize("&f&lGO!");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(t, s, 10, 70, 20);
            try {
                org.bukkit.Sound sname = org.bukkit.Sound.valueOf("ENTITY_ENDER_DRAGON_GROWL");
                p.playSound(p.getLocation(), sname, 1.0f, 1.0f);
            } catch (Throwable t2) {
                try {
                    org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_WITHER_SPAWN");
                    p.playSound(p.getLocation(), s2, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // convert '&#RRGGBB' or '#RRGGBB' to legacy §x and translate '&' codes
    private String colorize(String in) {
        if (in == null)
            return "";
        try {
            Pattern hexPat = Pattern.compile("(?i)&?#([A-F0-9]{6})");
            Matcher matcher = hexPat.matcher(in);
            StringBuffer sb = new StringBuffer();
            while (matcher.find()) {
                String hex = matcher.group(1).toLowerCase();
                StringBuilder repl = new StringBuilder("§x");
                for (char c : hex.toCharArray()) {
                    repl.append('§').append(c);
                }
                matcher.appendReplacement(sb, Matcher.quoteReplacement(repl.toString()));
            }
            matcher.appendTail(sb);
            in = sb.toString();
        } catch (Throwable ignored) {
        }
        return ChatColor.translateAlternateColorCodes('&', in);
    }

    private int parseTimeString(String s) {
        if (s == null)
            return -1;
        s = s.trim().toLowerCase();
        try {
            if (s.contains(":")) {
                String[] parts = s.split(":");
                if (parts.length == 3) {
                    int h = Integer.parseInt(parts[0]);
                    int m = Integer.parseInt(parts[1]);
                    int sec = Integer.parseInt(parts[2]);
                    return h * 3600 + m * 60 + sec;
                } else if (parts.length == 2) {
                    int m = Integer.parseInt(parts[0]);
                    int sec = Integer.parseInt(parts[1]);
                    return m * 60 + sec;
                }
                return -1;
            }
            char last = s.charAt(s.length() - 1);
            if (last == 's' || last == 'm' || last == 'h') {
                String num = s.substring(0, s.length() - 1);
                int v = Integer.parseInt(num);
                if (last == 's')
                    return v;
                if (last == 'm')
                    return v * 60;
                return v * 3600;
            }
            // plain seconds
            return Integer.parseInt(s);
        } catch (Throwable t) {
            return -1;
        }
    }

    private String formatActionBarText(int totalSeconds) {
        int hours = totalSeconds / 3600;
        int rem = totalSeconds % 3600;
        int minutes = rem / 60;
        int seconds = rem % 60;
        if (hours > 0) {
            return "&fRestarting in &#E5D0AE" + hours + "&f h &#E5D0AE" + minutes + "&f m &#E5D0AE" + seconds + "&f s";
        }
        if (minutes > 0) {
            return "&fRestarting in &#E5D0AE" + minutes + "&f m &#E5D0AE" + seconds + "&f s";
        }
        return "&fRestarting in &#E5D0AE" + seconds + "&f s";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            subs.add("countdown");
            subs.add("serverrestart");
            return subs;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("countdown")) {
            List<String> s = new ArrayList<>();
            s.add("stop");
            return s;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("serverrestart")) {
            List<String> s = new ArrayList<>();
            s.add("30s");
            s.add("1m");
            s.add("5m");
            s.add("1h");
            return s;
        }
        return Collections.emptyList();
    }
}
