package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class DatabaseManager {

    private final String url;
    private Connection connection;

    public DatabaseManager(EmporiumSurvival plugin) {
        File offendDir = new File(plugin.getDataFolder(), "offend");
        if (!offendDir.exists())
            offendDir.mkdirs();

        File dbDir = new File(offendDir, "database");
        if (!dbDir.exists())
            dbDir.mkdirs();

        File dbFile = new File(dbDir, "bannedplayers.db");
        this.url = "jdbc:sqlite:" + dbFile.getAbsolutePath();

        try {
            Class.forName("org.sqlite.JDBC");
            initTables();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void initTables() throws SQLException {
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS active_bans (" +
                    "uuid TEXT PRIMARY KEY, " +
                    "player_name TEXT, " +
                    "ban_id TEXT, " +
                    "reason_key TEXT, " +
                    "display_reason TEXT, " +
                    "offense_count INTEGER, " +
                    "banned_on LONG, " +
                    "expires_at LONG, " +
                    "banned_by TEXT" +
                    ")");

            // Migration: Ensure 'reason_key' exists for older databases
            try {
                stmt.execute("ALTER TABLE active_bans ADD COLUMN reason_key TEXT");
            } catch (SQLException ignored) {
                // Column likely already exists
            }

            stmt.execute("CREATE TABLE IF NOT EXISTS history (" +
                    "uuid TEXT, " +
                    "reason_key TEXT, " +
                    "count INTEGER, " +
                    "PRIMARY KEY(uuid, reason_key)" +
                    ")");
        }
    }

    public Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            connection = DriverManager.getConnection(url);
        }
        return connection;
    }

    // --- Ban Operations ---

    public void addBan(UUID uuid, String playerName, String banId, String reasonKey, String displayReason, int count,
            long bannedOn, long expiresAt, String bannedBy) {
        String sql = "INSERT OR REPLACE INTO active_bans (uuid, player_name, ban_id, reason_key, display_reason, offense_count, banned_on, expires_at, banned_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.setString(2, playerName);
            pstmt.setString(3, banId);
            pstmt.setString(4, reasonKey);
            pstmt.setString(5, displayReason);
            pstmt.setInt(6, count);
            pstmt.setLong(7, bannedOn);
            pstmt.setLong(8, expiresAt);
            pstmt.setString(9, bannedBy);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public boolean isBanned(UUID uuid) {
        String sql = "SELECT expires_at FROM active_bans WHERE uuid = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                long expires = rs.getLong("expires_at");
                if (expires == -1 || expires > System.currentTimeMillis()) {
                    return true;
                } else {
                    removeBan(uuid);
                    return false;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    public void removeBan(UUID uuid) {
        String sql = "DELETE FROM active_bans WHERE uuid = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public BanInfo getBanInfo(UUID uuid) {
        String sql = "SELECT * FROM active_bans WHERE uuid = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                if (rs.next()) {
                    return new BanInfo(
                            rs.getString("uuid"),
                            rs.getString("ban_id"),
                            rs.getString("player_name"),
                            rs.getString("reason_key"),
                            rs.getString("display_reason"),
                            rs.getInt("offense_count"),
                            rs.getLong("banned_on"),
                            rs.getLong("expires_at"),
                            rs.getString("banned_by"));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public BanInfo getBanInfoById(String banId) {
        String sql = "SELECT * FROM active_bans WHERE ban_id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, banId);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                if (rs.next()) {
                    return new BanInfo(
                            rs.getString("uuid"),
                            rs.getString("ban_id"),
                            rs.getString("player_name"),
                            rs.getString("reason_key"),
                            rs.getString("display_reason"),
                            rs.getInt("offense_count"),
                            rs.getLong("banned_on"),
                            rs.getLong("expires_at"),
                            rs.getString("banned_by"));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public BanInfo getBanInfoByName(String name) {
        // Case-insensitive search
        String sql = "SELECT * FROM active_bans WHERE player_name COLLATE NOCASE = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, name);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                return new BanInfo(
                        rs.getString("uuid"),
                        rs.getString("ban_id"),
                        rs.getString("player_name"),
                        rs.getString("reason_key"),
                        rs.getString("display_reason"),
                        rs.getInt("offense_count"),
                        rs.getLong("banned_on"),
                        rs.getLong("expires_at"),
                        rs.getString("banned_by"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
            Bukkit.getConsoleSender()
                    .sendMessage(org.bukkit.ChatColor.RED + "[Offend] DB Error in getBanInfoByName: " + e.getMessage());
        }
        return null;
    }

    public void removeBan(String name) {
        try (Connection conn = getConnection();
                PreparedStatement ps = conn
                        .prepareStatement("DELETE FROM active_bans WHERE player_name COLLATE NOCASE = ?")) {
            ps.setString(1, name);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public List<String> getBannedPlayerNames() {
        List<String> names = new ArrayList<>();
        String sql = "SELECT player_name FROM active_bans";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            ResultSet rs = pstmt.executeQuery();
            while (rs.next()) {
                String name = rs.getString("player_name");
                if (name != null)
                    names.add(name);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return names;
    }

    // --- History Operations ---

    public int getOffenseCount(UUID uuid, String reasonKey) {
        String sql = "SELECT count FROM history WHERE uuid = ? AND reason_key = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.setString(2, reasonKey);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next())
                return rs.getInt("count");
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    // NEW METHOD: Directly sets count (faster than incrementing via SQL)
    public void setOffenseCount(UUID uuid, String reasonKey, int count) {
        String sql = "INSERT OR REPLACE INTO history (uuid, reason_key, count) VALUES (?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.setString(2, reasonKey);
            pstmt.setInt(3, count);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void resetOffenseCount(String uuid, String reasonKey) {
        String sql = "DELETE FROM history WHERE uuid = ? AND reason_key = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid);
            pstmt.setString(2, reasonKey);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static class BanInfo {
        public String uuid; // Added
        public String id;
        public String playerName;
        public String reasonKey; // Added
        public String reason;
        public int count;
        public long date;
        public long expire;
        public String bannedBy;

        public BanInfo(String uuid, String id, String name, String rKey, String r, int c, long d, long e, String by) {
            this.uuid = uuid;
            this.id = id;
            this.playerName = name;
            this.reasonKey = rKey;
            this.reason = r;
            this.count = c;
            this.date = d;
            this.expire = e;
            this.bannedBy = by;
        }
    }
}