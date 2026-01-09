package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.auction.utility.AuctionSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class AuctionManager {

    private final EmporiumSurvival plugin;
    private final String dbPath;
    private Connection connection;

    // In-memory cache so we don't query the DB every time we open the GUI
    private final List<AuctionItem> auctions = new ArrayList<>();
    private final java.util.Set<Material> ignoredMaterials = new java.util.HashSet<>();
    private long expirationMillis = 7L * 24 * 60 * 60 * 1000; // default 7 days
    private int purgeTaskId = -1;

    public AuctionManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        // Store the database inside the plugin data folder so it exists at runtime
        File dataDir = plugin.getDataFolder();
        if (!dataDir.exists())
            dataDir.mkdirs();
        File dbFile = new File(dataDir, "economy/auction/auctions.db");
        this.dbPath = dbFile.getAbsolutePath();

        initDatabase();
        loadAuctions();
        loadConfig();
    }

    private void loadConfig() {
        try {
            // Ensure default resource is saved if not present
            File cfgFile = new File(plugin.getDataFolder(), "economy/auction/config.yml");
            if (!cfgFile.exists()) {
                try {
                    plugin.saveResource("economy/auction/config.yml", false);
                } catch (Exception ignored) {
                }
            }

            FileConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
            java.util.List<String> list = cfg.getStringList("ignore-blocks");
            ignoredMaterials.clear();
            for (String s : list) {
                if (s == null || s.isBlank())
                    continue;
                try {
                    Material m = Material.valueOf(s.trim().toUpperCase());
                    ignoredMaterials.add(m);
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("Unknown material in auction config ignore-blocks: " + s);
                }
            }
            // expiration setting: prefer minutes (for testing) if provided, otherwise use
            // days
            long minutes = cfg.getLong("expiration-minutes", -1L);
            if (minutes > 0) {
                expirationMillis = minutes * 60L * 1000L;
                // plugin.getLogger()
                // .info("Auction ignore-blocks loaded: " + ignoredMaterials + ",
                // expiration-minutes=" + minutes);
            } else {
                long days = cfg.getLong("expiration-days", 7L);
                expirationMillis = days * 24L * 60L * 60L * 1000L;
                // plugin.getLogger()
                // .info("Auction ignore-blocks loaded: " + ignoredMaterials + ",
                // expiration-days=" + days);
            }
            // schedule periodic purge
            schedulePurgeTask();
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to load auction config.yml");
            e.printStackTrace();
        }
    }

    private void schedulePurgeTask() {
        // cancel existing
        try {
            if (purgeTaskId != -1)
                Bukkit.getScheduler().cancelTask(purgeTaskId);
        } catch (Exception ignored) {
        }

        // Run every hour (72000 ticks)
        purgeTaskId = Bukkit.getScheduler().runTaskTimer(plugin, this::purgeExpiredAuctions, 20L, 72000L).getTaskId();
        // plugin.getLogger().info("Scheduled auction purge task (every hour). TaskId="
        // + purgeTaskId);
    }

    private void initDatabase() {
        try {
            Class.forName("org.sqlite.JDBC");
            // Ensure parent directories exist
            File db = new File(dbPath);
            File parent = db.getParentFile();
            if (parent != null && !parent.exists())
                parent.mkdirs();

            connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);

            try (Statement statement = connection.createStatement()) {
                // Create table if it doesn't exist
                statement.execute("CREATE TABLE IF NOT EXISTS auctions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "owner_uuid VARCHAR(36), " +
                        "owner_name VARCHAR(16), " +
                        "item_base64 TEXT, " +
                        "price DOUBLE, " +
                        "posted_at LONG)");
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to initialize auction database!");
            e.printStackTrace();
        }
    }

    public void addAuction(UUID ownerUUID, String ownerName, ItemStack item, double price) {
        String base64Item = AuctionSerializer.itemStackToBase64(item);
        long postedAt = System.currentTimeMillis();

        // 1. Insert into Database
        String sql = "INSERT INTO auctions (owner_uuid, owner_name, item_base64, price, posted_at) VALUES (?, ?, ?, ?, ?)";

        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, ownerUUID.toString());
            ps.setString(2, ownerName);
            ps.setString(3, base64Item);
            ps.setDouble(4, price);
            ps.setLong(5, postedAt);
            ps.executeUpdate();

            // 2. Get the new ID generated by the DB
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    int id = rs.getInt(1);
                    // 3. Add to Cache
                    auctions.add(0, new AuctionItem(id, ownerUUID, ownerName, item, price, postedAt));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Could not save auction to DB!");
            e.printStackTrace();
        }

        // Also persist this auction into the player's personal DB file under
        // resources/economy/auction/players/{uuid}-auction.db for per-player records.
        try {
            saveToPlayerDatabase(ownerUUID, ownerName, base64Item, price, postedAt);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to write auction to player DB for " + ownerUUID);
            e.printStackTrace();
        }
    }

    public boolean isIgnoredMaterial(Material m) {
        return m != null && ignoredMaterials.contains(m);
    }

    private void saveToPlayerDatabase(UUID ownerUUID, String ownerName, String itemBase64, double price,
            long postedAt) {
        File playerDbFile = new File(plugin.getDataFolder(),
                "resources/economy/auction/players/" + ownerUUID.toString() + "-auction.db");
        File parent = playerDbFile.getParentFile();
        if (parent != null && !parent.exists())
            parent.mkdirs();

        String url = "jdbc:sqlite:" + playerDbFile.getAbsolutePath();

        try (Connection conn = DriverManager.getConnection(url)) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE IF NOT EXISTS auctions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "owner_uuid VARCHAR(36), " +
                        "owner_name VARCHAR(16), " +
                        "item_base64 TEXT, " +
                        "price DOUBLE, " +
                        "posted_at LONG)");
            }

            String sql = "INSERT INTO auctions (owner_uuid, owner_name, item_base64, price, posted_at) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, ownerUUID.toString());
                ps.setString(2, ownerName);
                ps.setString(3, itemBase64);
                ps.setDouble(4, price);
                ps.setLong(5, postedAt);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public void removeAuction(AuctionItem item) {
        // 1. Remove from Database using ID
        String sql = "DELETE FROM auctions WHERE id = ?";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, item.getId());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Could not remove auction from DB!");
            e.printStackTrace();
        }

        // 2. Remove from in-memory cache by matching ID (avoid object identity issues)
        try {
            int id = item.getId();
            auctions.removeIf(a -> a != null && a.getId() == id);
        } catch (Exception ignored) {
        }
    }

    public List<AuctionItem> getAllAuctions() {
        return auctions;
    }

    public int getTotalPages() {
        return (int) Math.ceil(auctions.size() / 45.0);
    }

    private void loadAuctions() {
        auctions.clear();
        String sql = "SELECT * FROM auctions ORDER BY posted_at DESC"; // Newest first

        try (Statement s = connection.createStatement();
                ResultSet rs = s.executeQuery(sql)) {

            while (rs.next()) {
                int id = rs.getInt("id");
                UUID ownerUUID = UUID.fromString(rs.getString("owner_uuid"));
                String ownerName = rs.getString("owner_name");
                String itemData = rs.getString("item_base64");
                double price = rs.getDouble("price");
                long postedAt = rs.getLong("posted_at");

                long now = System.currentTimeMillis();
                if (expirationMillis > 0 && postedAt + expirationMillis < now) {
                    // expired: remove from DB (we'll delete by id)
                    try (PreparedStatement del = connection.prepareStatement("DELETE FROM auctions WHERE id = ?")) {
                        del.setInt(1, id);
                        del.executeUpdate();
                    } catch (SQLException ex) {
                        plugin.getLogger().warning("Failed to remove expired auction id=" + id);
                    }
                    continue;
                }

                ItemStack item = AuctionSerializer.itemStackFromBase64(itemData);

                if (item != null) {
                    auctions.add(new AuctionItem(id, ownerUUID, ownerName, item, price, postedAt));
                }
            }
            plugin.getLogger().info("Loaded " + auctions.size() + " auctions from database.");

        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to load auctions from DB!");
            e.printStackTrace();
        }
    }

    public void purgeExpiredAuctions() {
        try {
            long now = System.currentTimeMillis();
            List<AuctionItem> toRemove = new ArrayList<>();
            for (AuctionItem a : new ArrayList<>(auctions)) {
                if (expirationMillis > 0 && a.getPostedAt() + expirationMillis < now)
                    toRemove.add(a);
            }

            for (AuctionItem a : toRemove) {
                plugin.getLogger().info("Purging expired auction id=" + a.getId());
                // Remove from central DB and in-memory cache so it no longer appears
                // in the global auction listings. Do NOT delete from the owner's
                // per-player DB — that file represents the player's personal
                // auction inventory and should retain the record for retrieval.
                removeAuction(a);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Error during purgeExpiredAuctions: " + e.getMessage());
        }
    }

    public java.util.List<AuctionItem> getPlayerAuctions(UUID ownerUUID) {
        java.util.List<AuctionItem> list = new ArrayList<>();
        File playerDbFile = new File(plugin.getDataFolder(),
                "resources/economy/auction/players/" + ownerUUID.toString() + "-auction.db");
        if (!playerDbFile.exists())
            return list;

        String url = "jdbc:sqlite:" + playerDbFile.getAbsolutePath();
        String sql = "SELECT * FROM auctions ORDER BY posted_at DESC";
        try (Connection conn = DriverManager.getConnection(url);
                Statement s = conn.createStatement();
                ResultSet rs = s.executeQuery(sql)) {

            while (rs.next()) {
                int id = rs.getInt("id");
                String ownerName = rs.getString("owner_name");
                String itemData = rs.getString("item_base64");
                double price = rs.getDouble("price");
                long postedAt = rs.getLong("posted_at");

                ItemStack item = AuctionSerializer.itemStackFromBase64(itemData);
                if (item != null) {
                    list.add(new AuctionItem(id, ownerUUID, ownerName, item, price, postedAt));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to read player auction DB for " + ownerUUID + ": " + e.getMessage());
        }

        return list;
    }

    public long getExpirationMillis() {
        return expirationMillis;
    }

    public EmporiumSurvival getPlugin() {
        return plugin;
    }

    public void removeAuctionFromPlayerDB(AuctionItem a) {
        try {
            File playerDbFile = new File(plugin.getDataFolder(),
                    "resources/economy/auction/players/" + a.getOwnerUUID().toString() + "-auction.db");
            if (!playerDbFile.exists())
                return;

            String itemBase64 = AuctionSerializer.itemStackToBase64(a.getItem());
            String url = "jdbc:sqlite:" + playerDbFile.getAbsolutePath();
            try (Connection conn = DriverManager.getConnection(url)) {
                String sql = "DELETE FROM auctions WHERE owner_uuid = ? AND item_base64 = ? AND price = ? AND posted_at = ?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, a.getOwnerUUID().toString());
                    ps.setString(2, itemBase64);
                    ps.setDouble(3, a.getPrice());
                    ps.setLong(4, a.getPostedAt());
                    ps.executeUpdate();
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to remove auction from player DB: " + e.getMessage());
        }
    }

    // Reload auction configuration
    public void reload() {
        loadConfig();
        plugin.getLogger().info("Auction config reloaded!");
    }

    // Close connection on server stop
    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
}