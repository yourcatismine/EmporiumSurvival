package com.emporium.survival.commands.admin.player;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.StringUtil;

import java.io.File;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MuteCommand implements CommandExecutor, Listener, TabCompleter {

    private final JavaPlugin plugin;
    private final String PREFIX = ChatColor.DARK_GRAY + toSmallCaps("security") + " " + ChatColor.RESET;
    private org.bukkit.configuration.file.FileConfiguration muteConfig;

    // Cache: UUID -> Expiry Time (Long)
    private final Map<UUID, Long> activeMuteCache = new HashMap<>();

    public MuteCommand(JavaPlugin plugin) {
        this.plugin = plugin;
        try {
            File muteDir = new File(plugin.getDataFolder(), "mute");
            if (!muteDir.exists())
                muteDir.mkdirs();
            File muteCfg = new File(muteDir, "config.yml");
            if (!muteCfg.exists())
                plugin.saveResource("mute/config.yml", false);
            muteConfig = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(muteCfg);
        } catch (Throwable ignored) {
        }

        initializeDatabase();
        loadActiveMutesIntoCache();
    }

    // --- FONT HELPER ---
    private String toSmallCaps(String input) {
        String normal = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        String small = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
        StringBuilder builder = new StringBuilder();
        for (char c : input.toCharArray()) {
            int index = normal.indexOf(c);
            builder.append(index != -1 ? small.charAt(index) : c);
        }
        return builder.toString();
    }

    // --- DATABASE ---
    private Connection getConnection() throws SQLException {
        File dbDir = new File(plugin.getDataFolder(), "mute" + File.separator + "database");
        if (!dbDir.exists())
            dbDir.mkdirs();
        File dbFile = new File(dbDir, "mutes.db");
        return DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
    }

    private void initializeDatabase() {
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            String sql = "CREATE TABLE IF NOT EXISTS mutes (" +
                    "id TEXT PRIMARY KEY, " +
                    "uuid TEXT NOT NULL, " +
                    "player_name TEXT NOT NULL, " +
                    "staff TEXT NOT NULL, " +
                    "reason TEXT, " +
                    "date TEXT, " +
                    "offense_count INTEGER, " +
                    "expiry INTEGER, " +
                    "active INTEGER" +
                    ");";
            stmt.execute(sql);
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private void loadActiveMutesIntoCache() {
        activeMuteCache.clear();
        try (Connection conn = getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT uuid, expiry FROM mutes WHERE active = 1")) {
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                activeMuteCache.put(UUID.fromString(rs.getString("uuid")), rs.getLong("expiry"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private int getPlayerOffenseCount(String uuid) {
        try (Connection conn = getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM mutes WHERE uuid = ?")) {
            ps.setString(1, uuid);
            ResultSet rs = ps.executeQuery();
            if (rs.next())
                return rs.getInt(1);
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    // --- COMMANDS ---
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("mute"))
            return handleMute(sender, args);
        if (cmd.getName().equalsIgnoreCase("unmute"))
            return handleUnmute(sender, args);
        if (cmd.getName().equalsIgnoreCase("checkmute"))
            return handleCheckMute(sender, args);
        return false;
    }

    // --- /MUTE ---
    private boolean handleMute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emporium.admin.mute")) {
            sender.sendMessage(ChatColor.DARK_GRAY + toSmallCaps("no permission"));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("usage") + ": /mute <player> <reason>");
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("player not found"));
            return true;
        }

        if (activeMuteCache.containsKey(target.getUniqueId())) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("player already muted"));
            return true;
        }

        String reason = getReason(args, 1);
        String id = generateID();
        String date = new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());

        int offense = getPlayerOffenseCount(target.getUniqueId().toString()) + 1;
        long durationMillis = getDurationForOffense(offense);
        long expiryTimestamp = (durationMillis == 0) ? 0 : System.currentTimeMillis() + durationMillis;
        String durationText = (durationMillis == 0) ? toSmallCaps("permanent") : formatDuration(durationMillis);

        try (Connection conn = getConnection();
                PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO mutes (id, uuid, player_name, staff, reason, date, offense_count, expiry, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, target.getUniqueId().toString());
            ps.setString(3, target.getName());
            ps.setString(4, sender.getName());
            ps.setString(5, reason);
            ps.setString(6, date);
            ps.setInt(7, offense);
            ps.setLong(8, expiryTimestamp);
            ps.setInt(9, 1);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
            return true;
        }

        activeMuteCache.put(target.getUniqueId(), expiryTimestamp);

        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatColor.RED + " " + toSmallCaps("system mute"));
        Bukkit.broadcastMessage(
                ChatColor.DARK_GRAY + " " + toSmallCaps("target") + ": " + ChatColor.WHITE + target.getName());
        Bukkit.broadcastMessage(
                ChatColor.DARK_GRAY + " " + toSmallCaps("offense") + ": " + ChatColor.WHITE + "#" + offense);
        Bukkit.broadcastMessage(
                ChatColor.DARK_GRAY + " " + toSmallCaps("duration") + ": " + ChatColor.WHITE + durationText);
        Bukkit.broadcastMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("reason") + ": " + ChatColor.WHITE + reason);
        Bukkit.broadcastMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("id") + ": " + ChatColor.WHITE + id);
        Bukkit.broadcastMessage("");
        return true;
    }

    // --- /UNMUTE ---
    private boolean handleUnmute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emporium.admin.unmute"))
            return true;
        if (args.length < 1) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("usage") + ": /unmute <player>");
            return true;
        }

        String targetName = args[0];
        @SuppressWarnings("deprecation")
        UUID targetUUID = Bukkit.getOfflinePlayer(targetName).getUniqueId();

        if (!activeMuteCache.containsKey(targetUUID)) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("player not muted"));
            return true;
        }

        try (Connection conn = getConnection();
                PreparedStatement ps = conn
                        .prepareStatement("UPDATE mutes SET active = 0 WHERE uuid = ? AND active = 1")) {
            ps.setString(1, targetUUID.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }

        activeMuteCache.remove(targetUUID);
        sender.sendMessage(PREFIX + ChatColor.WHITE + toSmallCaps("unmuted") + " " + targetName);

        Player target = Bukkit.getPlayer(targetUUID);
        if (target != null)
            target.sendMessage(PREFIX + ChatColor.WHITE + toSmallCaps("you have been unmuted"));
        return true;
    }

    // --- /CHECKMUTE ---
    private boolean handleCheckMute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emporium.admin.checkmute"))
            return true;
        if (args.length < 1) {
            sender.sendMessage(ChatColor.RED + toSmallCaps("usage") + ": /checkmute <id/player>");
            return true;
        }

        String input = args[0];
        String query = "SELECT * FROM mutes WHERE id = ? LIMIT 1";
        if (input.length() > 3 || input.matches(".*[a-zA-Z].*")) {
            query = "SELECT * FROM mutes WHERE player_name = ? ORDER BY date DESC LIMIT 1";
        }

        try (Connection conn = getConnection();
                PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, input);
            ResultSet rs = ps.executeQuery();

            if (!rs.next()) {
                sender.sendMessage(ChatColor.RED + toSmallCaps("no record found for") + " " + input);
                return true;
            }

            String id = rs.getString("id");
            String player = rs.getString("player_name");
            String staff = rs.getString("staff");
            String reason = rs.getString("reason");
            String date = rs.getString("date");
            int offense = rs.getInt("offense_count");
            long expiry = rs.getLong("expiry");
            boolean active = rs.getInt("active") == 1;

            if (active && expiry > 0 && System.currentTimeMillis() > expiry)
                active = false;

            sender.sendMessage("");
            sender.sendMessage(ChatColor.RED + " " + toSmallCaps("case lookup") + " #" + id);
            sender.sendMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("player") + ": " + ChatColor.WHITE + player);
            sender.sendMessage(
                    ChatColor.DARK_GRAY + " " + toSmallCaps("offense") + ": " + ChatColor.WHITE + "#" + offense);
            sender.sendMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("staff") + ": " + ChatColor.WHITE + staff);
            sender.sendMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("date") + ": " + ChatColor.WHITE + date);
            sender.sendMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("reason") + ": " + ChatColor.WHITE + reason);
            sender.sendMessage(ChatColor.DARK_GRAY + " " + toSmallCaps("status") + ": "
                    + (active ? ChatColor.RED + toSmallCaps("active") : ChatColor.WHITE + toSmallCaps("resolved")));
            sender.sendMessage("");

        } catch (SQLException e) {
            e.printStackTrace();
        }
        return true;
    }

    // --- ID GENERATOR ---
    private String generateID() {
        Random r = new Random();
        String id;
        int attempts = 0;
        do {
            int num = r.nextInt(1000);
            id = String.format("%03d", num);
            attempts++;
        } while (idExists(id) && attempts < 100);
        return id;
    }

    private boolean idExists(String id) {
        try (Connection conn = getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM mutes WHERE id = ?")) {
            ps.setString(1, id);
            return ps.executeQuery().next();
        } catch (SQLException e) {
            return false;
        }
    }

    // --- CHAT BLOCKER ---
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (activeMuteCache.containsKey(uuid)) {
            long expiry = activeMuteCache.get(uuid);
            if (expiry > 0 && System.currentTimeMillis() > expiry) {
                activeMuteCache.remove(uuid);
                ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter().runTaskAsynchronously(() -> {
                    try (Connection conn = getConnection();
                            PreparedStatement ps = conn
                                    .prepareStatement("UPDATE mutes SET active = 0 WHERE uuid = ? AND active = 1")) {
                        ps.setString(1, uuid.toString());
                        ps.executeUpdate();
                    } catch (SQLException ex) {
                        ex.printStackTrace();
                    }
                });
                return;
            }
            e.setCancelled(true);
            e.getRecipients().clear();
            e.setMessage("");
            String timeRemaining = (expiry == 0) ? toSmallCaps("permanent")
                    : formatDuration(expiry - System.currentTimeMillis());
            ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter().runTask(() -> {
                e.getPlayer().sendMessage(ChatColor.RED + toSmallCaps("you are muted"));
                e.getPlayer().sendMessage(
                        ChatColor.DARK_GRAY + toSmallCaps("remaining") + ": " + ChatColor.WHITE + timeRemaining);
            });
        }
    }

    // --- BLOCK COMMAND BYPASS ---
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent e) {
        if (!(e.getPlayer() instanceof Player))
            return;
        Player player = e.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!activeMuteCache.containsKey(uuid))
            return;

        long expiry = activeMuteCache.get(uuid);
        if (expiry > 0 && System.currentTimeMillis() > expiry) {
            activeMuteCache.remove(uuid);
            ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter().runTaskAsynchronously(() -> {
                try (Connection conn = getConnection();
                        PreparedStatement ps = conn
                                .prepareStatement("UPDATE mutes SET active = 0 WHERE uuid = ? AND active = 1")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                } catch (SQLException ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }

        String msg = e.getMessage();
        if (msg == null || msg.length() == 0)
            return;
        if (msg.charAt(0) == '/')
            msg = msg.substring(1);
        String cmd = msg.split(" ", 2)[0].toLowerCase(Locale.ROOT);

        // Commands that should be blocked for muted players
        switch (cmd) {
            case "msg":
            case "tell":
            case "say":
            case "me":
            case "teammsg":
            case "team":
                e.setCancelled(true);
                player.sendMessage(ChatColor.RED + toSmallCaps("you are muted"));
                String timeRemaining = (expiry == 0) ? toSmallCaps("permanent")
                        : formatDuration(expiry - System.currentTimeMillis());
                player.sendMessage(
                        ChatColor.DARK_GRAY + toSmallCaps("remaining") + ": " + ChatColor.WHITE + timeRemaining);
                break;
            default:
                // allow other commands
                break;
        }
    }

    // --- FAST TAB COMPLETION (FIXED) ---
    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> completions = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();

        if (cmd.getName().equalsIgnoreCase("mute")) {
            if (!sender.hasPermission("emporium.admin.mute"))
                return Collections.emptyList();

            if (args.length == 1) {
                // Shows online players to mute
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!activeMuteCache.containsKey(p.getUniqueId())) {
                        suggestions.add(p.getName());
                    }
                }
                StringUtil.copyPartialMatches(args[0], suggestions, completions);
            } else if (args.length == 2) {
                // Shows reasons from config
                List<String> reasons = (muteConfig != null) ? muteConfig.getStringList("mute-reasons")
                        : plugin.getConfig().getStringList("mute-reasons");
                if (reasons != null)
                    suggestions.addAll(reasons);
                StringUtil.copyPartialMatches(args[1], suggestions, completions);
            }
        } else if (cmd.getName().equalsIgnoreCase("unmute")) {
            if (!sender.hasPermission("emporium.admin.unmute"))
                return Collections.emptyList();

            if (args.length == 1) {
                // Show ONLY muted players
                for (UUID uuid : activeMuteCache.keySet()) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null)
                        suggestions.add(p.getName());
                    else
                        suggestions.add(Bukkit.getOfflinePlayer(uuid).getName());
                }
                StringUtil.copyPartialMatches(args[0], suggestions, completions);
            }
        } else if (cmd.getName().equalsIgnoreCase("checkmute")) {
            if (!sender.hasPermission("emporium.admin.checkmute"))
                return Collections.emptyList();

            if (args.length == 1) {
                // Suggest online players for quick lookup
                for (Player p : Bukkit.getOnlinePlayers()) {
                    suggestions.add(p.getName());
                }
                StringUtil.copyPartialMatches(args[0], suggestions, completions);
            }
        }

        Collections.sort(completions);
        return completions;
    }

    // --- UTILS ---
    private long getDurationForOffense(int offense) {
        String timeString = (muteConfig != null) ? muteConfig.getString("mute-offenses." + offense) : null;
        if (timeString == null) {
            int maxKey = 0;
            if (muteConfig != null && muteConfig.getConfigurationSection("mute-offenses") != null) {
                for (String key : muteConfig.getConfigurationSection("mute-offenses").getKeys(false)) {
                    try {
                        int keyInt = Integer.parseInt(key);
                        if (keyInt > maxKey)
                            maxKey = keyInt;
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            if (maxKey > 0 && muteConfig != null)
                timeString = muteConfig.getString("mute-offenses." + maxKey);
        }
        if (timeString == null || timeString.equalsIgnoreCase("permanent"))
            return 0;
        return parseDuration(timeString);
    }

    private long parseDuration(String str) {
        Pattern pattern = Pattern.compile("(\\d+)([mhd])");
        Matcher matcher = pattern.matcher(str);
        if (matcher.find()) {
            int value = Integer.parseInt(matcher.group(1));
            String unit = matcher.group(2);
            switch (unit) {
                case "m":
                    return value * 60 * 1000L;
                case "h":
                    return value * 60 * 60 * 1000L;
                case "d":
                    return value * 24 * 60 * 60 * 1000L;
            }
        }
        return 0;
    }

    private String formatDuration(long millis) {
        if (millis <= 0)
            return toSmallCaps("expired");
        long seconds = millis / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;
        if (days > 0)
            return days + "d " + (hours % 24) + "h";
        if (hours > 0)
            return hours + "h " + (minutes % 60) + "m";
        return minutes + "m " + (seconds % 60) + "s";
    }

    private String getReason(String[] args, int start) {
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < args.length; i++)
            sb.append(args[i]).append(" ");
        return sb.toString().trim();
    }
}