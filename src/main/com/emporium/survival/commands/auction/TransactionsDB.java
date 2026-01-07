package com.emporium.survival.commands.auction;

import com.emporium.survival.manager.AuctionItem;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class TransactionsDB {

    private static File getFile(Plugin plugin, UUID uuid) {
        File dir = new File(plugin.getDataFolder(), "economy/auction/transactions");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, uuid.toString() + ".db");
    }

    private static Connection getConnection(Plugin plugin, UUID uuid) throws Exception {
        File f = getFile(plugin, uuid);
        String path = f.getAbsolutePath();
        String url = "jdbc:sqlite:" + path;
        Connection conn = DriverManager.getConnection(url);
        try (Statement s = conn.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS transactions (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT, other_uuid TEXT, owner_name TEXT, price REAL, time INTEGER, item BLOB)");
        }
        return conn;
    }

    private static byte[] serializeItem(ItemStack item) throws Exception {
        if (item == null) return null;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream(); BukkitObjectOutputStream boos = new BukkitObjectOutputStream(baos)) {
            boos.writeObject(item);
            boos.flush();
            return baos.toByteArray();
        }
    }

    private static ItemStack deserializeItem(byte[] data) throws Exception {
        if (data == null) return null;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(data); BukkitObjectInputStream bois = new BukkitObjectInputStream(bais)) {
            Object o = bois.readObject();
            if (o instanceof ItemStack) return (ItemStack) o;
        }
        return null;
    }

    public static void recordPurchase(Plugin plugin, UUID buyer, UUID seller, AuctionItem ai, double price) {
        try (Connection conn = getConnection(plugin, buyer)) {
            String sql = "INSERT INTO transactions(type,other_uuid,owner_name,price,time,item) VALUES(?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "bought");
                ps.setString(2, seller == null ? "" : seller.toString());
                ps.setString(3, ai.getOwnerName());
                ps.setDouble(4, price);
                ps.setLong(5, System.currentTimeMillis());
                ps.setBytes(6, serializeItem(ai.getItem()));
                ps.executeUpdate();
            }
        } catch (Exception ignored) {}
    }

    public static void recordSale(Plugin plugin, UUID seller, UUID buyer, AuctionItem ai, double price) {
        try (Connection conn = getConnection(plugin, seller)) {
            String sql = "INSERT INTO transactions(type,other_uuid,owner_name,price,time,item) VALUES(?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "sold");
                ps.setString(2, buyer == null ? "" : buyer.toString());
                ps.setString(3, ai.getOwnerName());
                ps.setDouble(4, price);
                ps.setLong(5, System.currentTimeMillis());
                ps.setBytes(6, serializeItem(ai.getItem()));
                ps.executeUpdate();
            }
        } catch (Exception ignored) {}
    }

    public static List<ConfigurationSection> loadAndPruneTransactions(Plugin plugin, UUID uuid, long expirationMillis) {
        List<ConfigurationSection> out = new ArrayList<>();
        try (Connection conn = getConnection(plugin, uuid)) {
            long now = System.currentTimeMillis();
            if (expirationMillis > 0) {
                long threshold = now - expirationMillis;
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM transactions WHERE time <= ?")) {
                    del.setLong(1, threshold);
                    del.executeUpdate();
                }
            }

            String sql = "SELECT type,other_uuid,owner_name,price,time,item FROM transactions ORDER BY time DESC";
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        String type = rs.getString("type");
                        String other = rs.getString("other_uuid");
                        String owner = rs.getString("owner_name");
                        double price = rs.getDouble("price");
                        long time = rs.getLong("time");
                        byte[] blob = rs.getBytes("item");
                        ItemStack item = null;
                        try { item = deserializeItem(blob); } catch (Exception ignored) {}

                        YamlConfiguration tmp = new YamlConfiguration();
                        tmp.set("entry.type", type);
                        tmp.set("entry.other_uuid", other == null ? "" : other);
                        tmp.set("entry.owner_name", owner == null ? "" : owner);
                        tmp.set("entry.price", price);
                        tmp.set("entry.time", time);
                        tmp.set("entry.item", item);
                        out.add(tmp.getConfigurationSection("entry"));
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        return out;
    }
}
