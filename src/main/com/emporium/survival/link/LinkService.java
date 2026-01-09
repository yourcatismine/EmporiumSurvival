package com.emporium.survival.link;

import com.emporium.survival.EmporiumSurvival;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

public class LinkService {
    private final EmporiumSurvival plugin;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, CodeEntry> codes = new ConcurrentHashMap<>();
    private HttpServer server;
    private ExecutorService executor;

    public LinkService(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    public void start() {
        boolean linkEnabled = plugin.getConfig().getBoolean("settings.link-api.enabled", true);
        if (!linkEnabled)
            return;

        int port = plugin.getConfig().getInt("settings.link-api.port", 8081);
        String host = plugin.getConfig().getString("settings.link-api.bind-address", "0.0.0.0");
        try {
            InetSocketAddress address = new InetSocketAddress(host, port);
            server = HttpServer.create(address, 0);
            server.createContext("/emporium/link/generate", new GenerateHandler());
            executor = Executors.newCachedThreadPool();
            server.setExecutor(executor);
            server.start();
            // plugin.getLogger().info("Link API started on " + host + ":" + port);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to start Link API: " + ex.getMessage());
        }
    }

    public void stop() {
        try {
            if (server != null)
                server.stop(0);
        } catch (Throwable ignored) {
        }
        try {
            if (executor != null)
                executor.shutdownNow();
        } catch (Throwable ignored) {
        }
        codes.clear();
    }

    public boolean redeem(String rawCode, Player player) {
        if (rawCode == null || player == null)
            return false;
        String code = normalizeCode(rawCode);
        if (code == null)
            return false;

        cleanupExpired();

        CodeEntry entry = codes.get(code);
        if (entry == null)
            return false;
        if (entry.isExpired()) {
            codes.remove(code);
            return false;
        }

        try {
            Path linkedDir = plugin.getDataFolder().toPath().resolve("linked");
            Path linkedFile = linkedDir.resolve(player.getUniqueId().toString() + ".yml");
            if (Files.exists(linkedFile)) {
                player.sendMessage(ChatColor.RED + "You have already linked your account! No more rewards.");
                return false;
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Error checking linked status: " + t.getMessage());
            return false;
        }

        entry.markRedeemed(player.getName(), player.getUniqueId());
        entry.setExpiresAt(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(1));

        persistLinkedPlayer(entry.code, player.getName(), player.getUniqueId());
        return true;
    }

    private final class GenerateHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                String method = exchange.getRequestMethod();
                if (!"GET".equalsIgnoreCase(method) && !"POST".equalsIgnoreCase(method)) {
                    send(exchange, 405, "text/plain", "Method Not Allowed");
                    return;
                }
                cleanupExpired();

                Map<String, String> query = parseQuery(exchange.getRequestURI());
                boolean waitForRedeem = parseWaitFlag(query);
                String requestedCode = normalizeCode(query.get("code"));

                if (requestedCode != null) {
                    CodeEntry entry = codes.get(requestedCode);
                    if (entry == null) {
                        send(exchange, 404, "application/json", "{\"error\":\"code_not_found\"}");
                        return;
                    }
                    if (entry.isExpired()) {
                        codes.remove(requestedCode);
                        send(exchange, 410, "application/json",
                                "{\"code\":\"" + requestedCode + "\",\"status\":\"timeout\",\"expires_in\":0}");
                        return;
                    }
                    if (!waitForRedeem) {
                        send(exchange, 200, "application/json", "{\"code\":\"" + requestedCode
                                + "\",\"status\":\"pending\",\"expires_in\":" + entry.expiresInSeconds() + "}");
                        return;
                    }
                    boolean redeemed = waitForEntry(entry,
                            Math.min(TimeUnit.SECONDS.toMillis(60), entry.expiresInSeconds() * 1000L));
                    if (redeemed && entry.playerName != null) {
                        String headUrl = "https://mc-heads.net/avatar/gamertag/" + entry.playerName;
                        send(exchange, 200, "application/json",
                                "{\"code\":\"" + requestedCode + "\",\"status\":\"linked\",\"name\":\""
                                        + entry.playerName + "\",\"uuid\":\"" + entry.playerUuid + "\",\"skinhead\":\""
                                        + headUrl + "\"}");
                        codes.remove(requestedCode);
                    } else {
                        codes.remove(requestedCode);
                        send(exchange, 408, "application/json",
                                "{\"code\":\"" + requestedCode + "\",\"status\":\"timeout\",\"expires_in\":0}");
                    }
                    return;
                }

                String code = generateCode(6);
                CodeEntry entry = new CodeEntry(code, System.currentTimeMillis() + 60000L);
                codes.put(code, entry);

                if (!waitForRedeem) {
                    send(exchange, 200, "application/json", "{\"code\":\"" + code + "\",\"expires_in\":60}");
                    return;
                }
                boolean redeemed = waitForEntry(entry, 60000L);
                if (redeemed && entry.playerName != null) {
                    String headUrl = "https://mc-heads.net/avatar/gamertag/" + entry.playerName;
                    send(exchange, 200, "application/json",
                            "{\"code\":\"" + code + "\",\"status\":\"linked\",\"name\":\"" + entry.playerName
                                    + "\",\"uuid\":\"" + entry.playerUuid + "\",\"skinhead\":\"" + headUrl + "\"}");
                    codes.remove(code);
                } else {
                    codes.remove(code);
                    send(exchange, 408, "application/json",
                            "{\"code\":\"" + code + "\",\"status\":\"timeout\",\"expires_in\":0}");
                }
            } catch (Throwable t) {
                send(exchange, 500, "text/plain", "Internal Server Error");
            }
        }
    }

    private void persistLinkedPlayer(String code, String name, java.util.UUID uuid) {
        try {
            Path dataDir = plugin.getDataFolder().toPath();
            if (!Files.exists(dataDir))
                Files.createDirectories(dataDir);

            Path db = dataDir.resolve("players.db");
            String headUrl = "https://mc-heads.net/avatar/gamertag/" + name;
            String json = "{\"code\":\"" + code + "\",\"name\":\"" + name + "\",\"uuid\":\"" + uuid
                    + "\",\"skinhead\":\"" + headUrl + "\",\"linked_at\":\"" + Instant.now().toString() + "\"}\n";
            Files.writeString(db, json, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

            Path linkedDir = dataDir.resolve("linked");
            if (!Files.exists(linkedDir))
                Files.createDirectories(linkedDir);
            Path linkedFile = linkedDir.resolve(uuid.toString() + ".yml");
            String yaml = "name: \"" + name + "\"\nuuid: \"" + uuid + "\"\ncode: \"" + code + "\"\nlinked_at: \""
                    + Instant.now().toString() + "\"\n";
            Files.writeString(linkedFile, yaml, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);

            // --- REWARD LOGIC WITH FALLBACK ---
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                try {
                    // Try to find physical files first
                    File spawnerDir = new File(plugin.getDataFolder(), "spawners/spawner");

                    // DEBUG LOG: Tell console exactly where we are looking
                    if (!spawnerDir.exists()) {
                        plugin.getLogger()
                                .info("[LinkRewards] Spawner folder not found at: " + spawnerDir.getAbsolutePath());
                        plugin.getLogger().info("[LinkRewards] Using fallback rewards (Zombie/Skeleton/Creeper).");
                    }

                    List<String> availableSpawners = new ArrayList<>();

                    if (spawnerDir.exists() && spawnerDir.isDirectory()) {
                        File[] files = spawnerDir.listFiles((dir, f) -> f.toLowerCase().endsWith(".yml"));
                        if (files != null) {
                            for (File f : files) {
                                availableSpawners.add(f.getName().replace(".yml", ""));
                            }
                        }
                    }

                    // Fallback if no files found (prevents errors)
                    if (availableSpawners.isEmpty()) {
                        availableSpawners.add("zombie");
                        availableSpawners.add("skeleton");
                        availableSpawners.add("creeper");
                        availableSpawners.add("spider");
                        availableSpawners.add("cow");
                    }

                    SecureRandom rnd = new SecureRandom();
                    // Give 3 Rewards
                    for (int i = 0; i < 3; i++) {
                        String typeName = availableSpawners.get(rnd.nextInt(availableSpawners.size()));
                        String cmd = "spawner give " + name + " " + typeName + " 1";
                        plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), cmd);
                    }

                    Player player = Bukkit.getPlayer(uuid);
                    if (player != null && player.isOnline()) {
                        player.sendMessage(ChatColor.GREEN + "Account Linked! You received 3 random spawners!");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                    }
                } catch (Exception e) {
                    plugin.getLogger().severe("Failed to give rewards: " + e.getMessage());
                }
            });

        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to persist linked player: " + t.getMessage());
        }
    }

    // --- UTILS ---
    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        codes.entrySet().removeIf(e -> now > e.getValue().expiresAt);
    }

    private Map<String, String> parseQuery(URI uri) {
        Map<String, String> map = new java.util.HashMap<>();
        if (uri.getQuery() == null)
            return map;
        for (String p : uri.getQuery().split("&")) {
            String[] kv = p.split("=", 2);
            if (kv.length > 0)
                map.put(kv[0], kv.length > 1 ? kv[1] : "");
        }
        return map;
    }

    private boolean parseWaitFlag(Map<String, String> q) {
        String v = q.get("wait");
        return v != null && (v.isEmpty() || "true".equalsIgnoreCase(v) || "1".equals(v));
    }

    private String normalizeCode(String r) {
        return r == null || r.trim().isEmpty() ? null : r.trim().toUpperCase();
    }

    private String generateCode(int len) {
        char[] chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++)
            sb.append(chars[random.nextInt(chars.length)]);
        return sb.toString();
    }

    private void send(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] d = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(status, d.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(d);
        }
    }

    private boolean waitForEntry(CodeEntry e, long ms) {
        long end = System.currentTimeMillis() + Math.max(1, ms);
        synchronized (e) {
            while (!e.redeemed && !e.isExpired() && System.currentTimeMillis() < end) {
                try {
                    e.wait(Math.max(1, end - System.currentTimeMillis()));
                } catch (InterruptedException x) {
                }
            }
            return e.redeemed;
        }
    }

    private static final class CodeEntry {
        final String code;
        long expiresAt;
        boolean redeemed;
        String playerName;
        java.util.UUID playerUuid;

        CodeEntry(String c, long e) {
            this.code = c;
            this.expiresAt = e;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }

        long expiresInSeconds() {
            return Math.max(0, (expiresAt - System.currentTimeMillis()) / 1000);
        }

        void setExpiresAt(long e) {
            this.expiresAt = e;
        }

        void markRedeemed(String n, java.util.UUID u) {
            synchronized (this) {
                redeemed = true;
                playerName = n;
                playerUuid = u;
                notifyAll();
            }
        }
    }
}