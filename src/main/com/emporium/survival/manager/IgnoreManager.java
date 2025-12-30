package com.emporium.survival.manager;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.UUID;
import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages per-player ignore lists and persistence using SQLite.
 */
public class IgnoreManager {
    // map: player -> set of players they ignore
    private static final ConcurrentMap<UUID, Set<UUID>> ignores = new ConcurrentHashMap<>();

    public static void setIgnored(UUID by, UUID target, boolean ignored) {
        if (by == null || target == null) return;
        ignores.computeIfAbsent(by, k -> Collections.newSetFromMap(new ConcurrentHashMap<>()));
        Set<UUID> set = ignores.get(by);
        if (ignored) set.add(target); else set.remove(target);
        if (set.isEmpty()) ignores.remove(by);
    }

    public static boolean isIgnored(UUID by, UUID target) {
        if (by == null || target == null) return false;
        Set<UUID> set = ignores.get(by);
        return set != null && set.contains(target);
    }

    public static Set<UUID> getIgnored(UUID by) {
        Set<UUID> s = ignores.get(by);
        if (s == null) return Collections.emptySet();
        return Collections.unmodifiableSet(s);
    }

    private static Connection openConnection(File dataFolder) throws SQLException {
        File dir = new File(dataFolder, "server");
        if (!dir.exists()) dir.mkdirs();
        File db = new File(dir, "ignores.db");
        String url = "jdbc:sqlite:" + db.getAbsolutePath();
        return DriverManager.getConnection(url);
    }

    // Load all ignores from the SQLite DB into memory
    public static void load(File dataFolder) {
        if (dataFolder == null) return;
        try (Connection conn = openConnection(dataFolder)) {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS ignores (by_uuid TEXT NOT NULL, target_uuid TEXT NOT NULL, PRIMARY KEY(by_uuid, target_uuid))");
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT by_uuid, target_uuid FROM ignores")) {
                try (ResultSet rs = ps.executeQuery()) {
                    ignores.clear();
                    while (rs.next()) {
                        try {
                            UUID by = UUID.fromString(rs.getString("by_uuid"));
                            UUID target = UUID.fromString(rs.getString("target_uuid"));
                            ignores.computeIfAbsent(by, k -> Collections.newSetFromMap(new ConcurrentHashMap<>())).add(target);
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    // Save current ignores map into the SQLite DB (simple wipe-and-insert)
    public static void save(File dataFolder) {
        if (dataFolder == null) return;
        try (Connection conn = openConnection(dataFolder)) {
            conn.setAutoCommit(false);
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS ignores (by_uuid TEXT NOT NULL, target_uuid TEXT NOT NULL, PRIMARY KEY(by_uuid, target_uuid))");
                st.executeUpdate("DELETE FROM ignores");
            }
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO ignores(by_uuid, target_uuid) VALUES(?, ?)")) {
                for (Map.Entry<UUID, Set<UUID>> en : ignores.entrySet()) {
                    String by = en.getKey().toString();
                    for (UUID t : en.getValue()) {
                        try {
                            ps.setString(1, by);
                            ps.setString(2, t.toString());
                            ps.addBatch();
                        } catch (Throwable ignored) {}
                    }
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (Throwable ignored) {}
    }

    
}
