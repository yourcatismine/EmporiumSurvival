package com.emporium.survival.manager;

import com.emporium.survival.EmporiumSurvival;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class PlayerDataManager {
    private final EmporiumSurvival plugin;
    private final Map<UUID, PlayerData> map = new ConcurrentHashMap<>();
    private final File dbFile;

    public PlayerDataManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        File data = plugin.getDataFolder();
        if (!data.exists())
            data.mkdirs();
        File playersDir = data.toPath().resolve("players").toFile();
        if (!playersDir.exists())
            playersDir.mkdirs();
        // file path players/playerdata.db
        this.dbFile = new File(playersDir, "playerdata.db");
        loadFromDisk();
    }

    private void loadFromDisk() {
        try {
            if (!dbFile.exists())
                return;
            List<String> lines = Files.readAllLines(dbFile.toPath(), StandardCharsets.UTF_8);
            for (String ln : lines) {
                if (ln == null)
                    continue;
                ln = ln.trim();
                if (ln.isEmpty())
                    continue;
                // format: uuid,name,countdownSeconds,keys,stats,shards
                String[] parts = ln.split(",", 6);
                if (parts.length < 3)
                    continue;
                try {
                    UUID u = UUID.fromString(parts[0]);
                    String name = parts[1];
                    long cd = Long.parseLong(parts[2]);
                    com.emporium.survival.manager.PlayerData pd = new com.emporium.survival.manager.PlayerData(u, name,
                            cd, 0);
                    // keys part may be legacy integer or new key=value;key2=value2 format
                    if (parts.length >= 4) {
                        String kpart = parts[3];
                        if (kpart.contains("=")) {
                            String[] pairs = kpart.split(";");
                            for (String pair : pairs) {
                                if (pair == null || pair.isEmpty())
                                    continue;
                                String[] kv = pair.split("=", 2);
                                if (kv.length != 2)
                                    continue;
                                String keyName = kv[0];
                                try {
                                    int v = Integer.parseInt(kv[1]);
                                    pd.setKeys(keyName, v);
                                } catch (Throwable ignored) {
                                }
                            }
                        } else {
                            // legacy numeric value -> assign to configured default key
                            try {
                                int v = Integer.parseInt(kpart);
                                String defaultKey = plugin.normalizeKeyName(
                                        plugin.getKeyConfig().getString("keys-countdown.key-reward", "Common"));
                                pd.setKeys(defaultKey, v);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (parts.length >= 5) {
                        try {
                            pd.setShopSpent(Double.parseDouble(parts[4]));
                        } catch (Throwable ignored) {
                        }
                    }
                    if (parts.length >= 6) {
                        try {
                            pd.setShards(Double.parseDouble(parts[5]));
                        } catch (Throwable ignored) {
                        }
                    }
                    map.put(u, pd);
                } catch (Throwable ignored) {
                }
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to read playerdata.db: " + e.getMessage());
        }
    }

    public synchronized void saveAll() {
        try {
            StringBuilder sb = new StringBuilder();
            for (PlayerData pd : map.values()) {
                sb.append(pd.getUuid().toString()).append(",")
                        .append(pd.getName().replace(',', '_')).append(",")
                        .append(pd.getCountdownSeconds()).append(",");
                // serialize keys map as key=value;key2=value2
                boolean first = true;
                for (java.util.Map.Entry<String, Integer> e : pd.getAllKeys().entrySet()) {
                    if (!first)
                        sb.append(';');
                    first = false;
                    sb.append(e.getKey()).append('=').append(e.getValue());
                }
                sb.append(",").append(String.format("%.2f", pd.getShopSpent()));
                sb.append(",").append(String.format("%.2f", pd.getShards()));
                sb.append('\n');
            }
            Files.write(dbFile.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save playerdata.db: " + e.getMessage());
        }
    }

    public synchronized void savePlayer(UUID u) {
        // write all to disk for simplicity
        saveAll();
    }

    public PlayerData get(UUID u) {
        return map.get(u);
    }

    public PlayerData getOrCreate(UUID u, String name, long defaultCountdownSeconds) {
        PlayerData pd = map.get(u);
        if (pd == null) {
            pd = new PlayerData(u, name, defaultCountdownSeconds, 0);
            map.put(u, pd);
        } else {
            pd.setName(name);
        }
        return pd;
    }
}
