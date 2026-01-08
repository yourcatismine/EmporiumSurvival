package com.emporium.survival.commands.auction;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

public class StatsDB {

    private static File getFile(Plugin plugin, UUID uuid) {
        File dir = new File(plugin.getDataFolder(), "economy/auction/stats");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, uuid.toString() + ".db");
    }

    private static Connection getConnection(Plugin plugin, UUID uuid) throws Exception {
        File f = getFile(plugin, uuid);
        String path = f.getAbsolutePath();
        String url = "jdbc:sqlite:" + path;
        Connection conn = DriverManager.getConnection(url);
        try (Statement s = conn.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS stats (key TEXT PRIMARY KEY, value REAL)");
        }
        return conn;
    }

    public static void addSpent(Plugin plugin, UUID uuid, double amount) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "INSERT INTO stats(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = value + excluded.value";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "total_spent");
                ps.setDouble(2, amount);
                ps.executeUpdate();
            }
        } catch (Exception ignored) {}
    }

    public static void addMade(Plugin plugin, UUID uuid, double amount) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "INSERT INTO stats(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = value + excluded.value";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "total_made");
                ps.setDouble(2, amount);
                ps.executeUpdate();
            }
        } catch (Exception ignored) {}
    }

    public static double getTotalSpent(Plugin plugin, UUID uuid) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "SELECT value FROM stats WHERE key = 'total_spent' LIMIT 1";
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getDouble("value");
            }
        } catch (Exception ignored) {}
        return 0.0;
    }

    public static double getTotalMade(Plugin plugin, UUID uuid) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "SELECT value FROM stats WHERE key = 'total_made' LIMIT 1";
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getDouble("value");
            }
        } catch (Exception ignored) {}
        return 0.0;
    }

    public static void addPendingEarnings(Plugin plugin, UUID uuid, double amount) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "INSERT INTO stats(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = value + excluded.value";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "pending_earnings");
                ps.setDouble(2, amount);
                ps.executeUpdate();
            }
        } catch (Exception ignored) {}
    }

    public static double takePendingEarnings(Plugin plugin, UUID uuid) {
        try (Connection conn = getConnection(plugin, uuid)) {
            String sql = "SELECT value FROM stats WHERE key = 'pending_earnings' LIMIT 1";
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double v = rs.getDouble("value");
                    try (PreparedStatement del = conn.prepareStatement("DELETE FROM stats WHERE key = 'pending_earnings'")) {
                        del.executeUpdate();
                    } catch (Exception ignored) {}
                    return v;
                }
            }
        } catch (Exception ignored) {}
        return 0.0;
    }
}
