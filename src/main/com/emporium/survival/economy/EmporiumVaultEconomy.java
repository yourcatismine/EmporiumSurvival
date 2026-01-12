package com.emporium.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

/**
 * Minimal Vault Economy implementation backed by SQLite.
 */
public class EmporiumVaultEconomy implements Economy {

    private final EmporiumSurvival plugin;
    private final File dbFile;
    private Connection conn;

    public EmporiumVaultEconomy(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.dbFile = new File(plugin.getDataFolder(), "economy/balances/data.db");
        initDatabase();
    }

    private void initDatabase() {
        try {
            if (!dbFile.getParentFile().exists())
                dbFile.getParentFile().mkdirs();
            String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
            conn = DriverManager.getConnection(url);
            try (PreparedStatement ps = conn.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS balances (uuid TEXT PRIMARY KEY, balance REAL NOT NULL)")) {
                ps.execute();
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to initialize economy database: " + e.getMessage());
            conn = null;
        }
    }

    private synchronized double get(UUID u) {
        if (conn == null)
            return 0.0;
        try (PreparedStatement ps = conn.prepareStatement("SELECT balance FROM balances WHERE uuid = ?")) {
            ps.setString(1, u.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next())
                    return rs.getDouble(1);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to read balance: " + e.getMessage());
        }
        return 0.0;
    }

    private synchronized void set(UUID u, double v) {
        if (conn == null)
            return;
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO balances(uuid,balance) VALUES(?,?) ON CONFLICT(uuid) DO UPDATE SET balance=excluded.balance")) {
            ps.setString(1, u.toString());
            ps.setDouble(2, v);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to write balance: " + e.getMessage());
        }
    }

    public synchronized List<Map.Entry<UUID, Double>> getTopAccounts(int limit, int offset) {
        List<Map.Entry<UUID, Double>> results = new ArrayList<>();
        if (conn == null)
            return results;
        try (PreparedStatement ps = conn
                .prepareStatement(
                        "SELECT uuid, balance FROM balances WHERE balance > 0 ORDER BY balance DESC LIMIT ? OFFSET ?")) {
            ps.setInt(1, limit);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("uuid"));
                        double balance = rs.getDouble("balance");
                        results.add(new AbstractMap.SimpleEntry<>(uuid, balance));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to fetch top accounts: " + e.getMessage());
        }
        return results;
    }

    public synchronized int getRank(UUID u) {
        if (conn == null || u == null)
            return -1;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM balances WHERE balance > (SELECT balance FROM balances WHERE uuid = ?)")) {
            ps.setString(1, u.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) + 1;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to fetch rank: " + e.getMessage());
        }
        return -1;
    }

    private UUID resolveUuid(String playerName) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(playerName);
        return op == null ? null : op.getUniqueId();
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public String getName() {
        return "EmporiumVaultEconomy";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return 2;
    }

    @Override
    public String format(double amount) {
        String sym = plugin.getConfig().getString("currency-symbol", "$");
        return sym + String.format("%.2f", amount);
    }

    @Override
    public String currencyNamePlural() {
        return plugin.getConfig().getString("currency-name-plural", "Dollars");
    }

    @Override
    public String currencyNameSingular() {
        return plugin.getConfig().getString("currency-name-singular", "Dollar");
    }

    @Override
    public boolean hasAccount(String playerName) {
        UUID u = resolveUuid(playerName);
        return u != null;
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return player != null;
    }

    @Override
    public double getBalance(String playerName) {
        UUID u = resolveUuid(playerName);
        return u == null ? 0.0 : get(u);
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        return player == null ? 0.0 : get(player.getUniqueId());
    }

    @Override
    public boolean has(String playerName, double amount) {
        return getBalance(playerName) >= amount;
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        return getBalance(player) >= amount;
    }

    private EconomyResponse withdraw(UUID u, double amount) {
        if (amount < 0)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "invalid amount");
        double cur = get(u);
        if (cur < amount)
            return new EconomyResponse(0, cur, EconomyResponse.ResponseType.FAILURE, "Insufficient funds");
        double after = cur - amount;
        set(u, after);
        return new EconomyResponse(amount, after, EconomyResponse.ResponseType.SUCCESS, null);
    }

    private EconomyResponse deposit(UUID u, double amount) {
        if (amount < 0)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "invalid amount");
        double cur = get(u);
        double after = cur + amount;
        set(u, after);
        return new EconomyResponse(amount, after, EconomyResponse.ResponseType.SUCCESS, null);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        UUID u = resolveUuid(playerName);
        if (u == null)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "player not found");
        return withdraw(u, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        if (player == null)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "player null");
        return withdraw(player.getUniqueId(), amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        UUID u = resolveUuid(playerName);
        if (u == null)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "player not found");
        return deposit(u, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        if (player == null)
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "player null");
        return deposit(player.getUniqueId(), amount);
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        UUID u = resolveUuid(playerName);
        if (u == null)
            return false;
        if (get(u) == 0.0)
            set(u, 0.0);
        return true;
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        if (player == null)
            return false;
        if (get(player.getUniqueId()) == 0.0)
            set(player.getUniqueId(), 0.0);
        return true;
    }

    // World-specific variants for createPlayerAccount (added for newer Vault API
    // compatibility)
    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    // World-specific variants delegate to global implementations
    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public double getBalance(String playerName, String worldName) {
        return getBalance(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player, String worldName) {
        return getBalance(player);
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    // Bank operations unsupported
    @Override
    public EconomyResponse createBank(String name, String player) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Bank unsupported");
    }

    @Override
    public List<String> getBanks() {
        return Collections.emptyList();
    }
}
