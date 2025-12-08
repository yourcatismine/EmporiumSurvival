package com.emporium.survival.link;

import com.emporium.survival.EmporiumSurvival;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * Minimal HTTP service to generate short-lived link codes and allow players
 * to redeem them via the /link command.
 */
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
        boolean lagApiEnabled = plugin.getConfig().getBoolean("settings.lagclear.api.enabled", true);
        if (!linkEnabled && !lagApiEnabled) {
            plugin.getLogger().info("All HTTP APIs disabled in config.");
            return;
        }
        int port = plugin.getConfig().getInt("settings.link-api.port", 8081);
        String host = plugin.getConfig().getString("settings.link-api.bind-address", "0.0.0.0");
        try {
            InetSocketAddress address = new InetSocketAddress(host, port);
            server = HttpServer.create(address, 0);
            if (linkEnabled) {
                server.createContext("/emporium/link/generate", new GenerateHandler());
            }
            if (lagApiEnabled) {
                server.createContext("/emporium/survival/listen", new LagLogHandler());
            }
            executor = Executors.newCachedThreadPool();
            server.setExecutor(executor);
            server.start();
            plugin.getLogger().info("HTTP API started on " + host + ":" + port);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to start Link API: " + ex.getMessage());
        }
    }

    public void stop() {
        try {
            if (server != null) {
                server.stop(0);
                server = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        } catch (Throwable ignored) {}
        codes.clear();
    }

    /**
     * Called by /link command to redeem a code.
     */
    public boolean redeem(String rawCode, Player player) {
        if (rawCode == null || player == null) return false;
        String code = normalizeCode(rawCode);
        if (code == null) return false;
        cleanupExpired();
        CodeEntry entry = codes.get(code);
        if (entry == null) return false;
        if (entry.isExpired()) {
            codes.remove(code);
            return false;
        }
        entry.markRedeemed(player.getName(), player.getUniqueId());
        // Extend lifespan slightly so any waiting HTTP request can read the data.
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
                    // Waiting on an existing code
                    CodeEntry entry = codes.get(requestedCode);
                    if (entry == null) {
                        send(exchange, 404, "application/json", "{\"error\":\"code_not_found\"}");
                        return;
                    }
                    if (entry.isExpired()) {
                        codes.remove(requestedCode);
                        send(exchange, 410, "application/json", "{\"code\":\"" + requestedCode + "\",\"status\":\"timeout\",\"expires_in\":0}");
                        return;
                    }

                    if (!waitForRedeem) {
                        long expiresIn = entry.expiresInSeconds();
                        String json = "{\"code\":\"" + requestedCode + "\",\"status\":\"pending\",\"expires_in\":" + expiresIn + "}";
                        send(exchange, 200, "application/json", json);
                        return;
                    }

                    boolean redeemed = waitForEntry(entry, Math.min(TimeUnit.SECONDS.toMillis(60), entry.expiresInSeconds() * 1000L));
                    if (redeemed && entry.playerName != null && entry.playerUuid != null) {
                        String headUrl = "https://mc-heads.net/avatar/gamertag/" + entry.playerName;
                        String json = "{\"code\":\"" + requestedCode + "\",\"status\":\"linked\",\"name\":\"" + entry.playerName + "\",\"uuid\":\"" + entry.playerUuid + "\",\"skinhead\":\"" + headUrl + "\"}";
                        codes.remove(requestedCode);
                        persistLinkedPlayer(requestedCode, entry.playerName, entry.playerUuid);
                        send(exchange, 200, "application/json", json);
                    } else {
                        codes.remove(requestedCode);
                        String json = "{\"code\":\"" + requestedCode + "\",\"status\":\"timeout\",\"expires_in\":0}";
                        send(exchange, 408, "application/json", json);
                    }
                    return;
                }

                // No code provided: create a new code
                int maxCodes = plugin.getConfig().getInt("settings.link-api.max-active-codes", 1024);
                if (codes.size() >= Math.max(1, maxCodes)) {
                    send(exchange, 429, "application/json", "{\"error\":\"too_many_active_codes\"}");
                    return;
                }

                int length = Math.max(4, plugin.getConfig().getInt("settings.link-api.code-length", 6));
                long ttlSeconds = Math.max(1L, plugin.getConfig().getLong("settings.link-api.expires-seconds", 60L));
                String code = generateCode(length);
                int attempts = 0;
                while (codes.containsKey(code) && attempts < 5) {
                    code = generateCode(length);
                    attempts++;
                }
                long expiresAt = System.currentTimeMillis() + ttlSeconds * 1000L;
                CodeEntry entry = new CodeEntry(code, expiresAt);
                codes.put(code, entry);

                if (!waitForRedeem) {
                    String json = "{\"code\":\"" + code + "\",\"expires_in\":" + ttlSeconds + "}";
                    send(exchange, 200, "application/json", json);
                    return;
                }

                boolean redeemed = waitForEntry(entry, Math.min(TimeUnit.SECONDS.toMillis(60), ttlSeconds * 1000L));

                if (redeemed && entry.playerName != null && entry.playerUuid != null) {
                    String headUrl = "https://mc-heads.net/avatar/gamertag/" + entry.playerName;
                    String json = "{\"code\":\"" + code + "\",\"status\":\"linked\",\"name\":\"" + entry.playerName + "\",\"uuid\":\"" + entry.playerUuid + "\",\"skinhead\":\"" + headUrl + "\"}";
                    codes.remove(code);
                    persistLinkedPlayer(code, entry.playerName, entry.playerUuid);
                    send(exchange, 200, "application/json", json);
                } else {
                    codes.remove(code);
                    String json = "{\"code\":\"" + code + "\",\"status\":\"timeout\",\"expires_in\":0}";
                    send(exchange, 408, "application/json", json);
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Link API error: " + t.getMessage());
                send(exchange, 500, "text/plain", "Internal Server Error");
            }
        }
    }

    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        try {
            for (Map.Entry<String, CodeEntry> entry : codes.entrySet()) {
                CodeEntry ce = entry.getValue();
                if (ce == null) continue;
                if (now > ce.expiresAt) {
                    codes.remove(entry.getKey());
                }
            }
        } catch (Throwable ignored) {}
    }

    private Map<String, String> parseQuery(URI uri) {
        Map<String, String> map = new java.util.HashMap<>();
        if (uri == null) return map;
        String q = uri.getQuery();
        if (q == null || q.isEmpty()) return map;
        String[] parts = q.split("&");
        for (String part : parts) {
            String[] kv = part.split("=", 2);
            if (kv.length == 0) continue;
            String key = kv[0];
            String val = kv.length > 1 ? kv[1] : "";
            map.put(key, val);
        }
        return map;
    }

    private boolean parseWaitFlag(Map<String, String> query) {
        if (query == null) return false;
        String val = query.get("wait");
        if (val == null) return false;
        String v = val.toLowerCase();
        return v.isEmpty() || "1".equals(v) || "true".equals(v) || "yes".equals(v);
    }

    private String normalizeCode(String raw) {
        if (raw == null) return null;
        String code = raw.trim().toUpperCase();
        return code.isEmpty() ? null : code;
    }

    private final class LagLogHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if (!plugin.getConfig().getBoolean("settings.lagclear.api.enabled", true)) {
                    send(exchange, 404, "application/json", "{\"error\":\"lag_api_disabled\"}");
                    return;
                }
                com.emporium.survival.lag.LagClearService lag = plugin.getLagClearService();
                if (lag == null || !lag.isApiEnabled()) {
                    send(exchange, 503, "application/json", "{\"error\":\"lag_api_unavailable\"}");
                    return;
                }

                Map<String, String> query = parseQuery(exchange.getRequestURI());
                String token = exchange.getRequestHeaders().getFirst("X-API-Token");
                if (token == null || token.isEmpty()) {
                    token = query.get("token");
                }
                String expected = lag.getApiToken();
                if (expected == null || expected.isEmpty() || token == null || !expected.equals(token)) {
                    send(exchange, 403, "application/json", "{\"error\":\"forbidden\"}");
                    return;
                }

                String body = lag.renderEventsJson();
                send(exchange, 200, "application/json", body);
            } catch (Throwable t) {
                plugin.getLogger().warning("Lag log API error: " + t.getMessage());
                send(exchange, 500, "application/json", "{\"error\":\"internal\"}");
            }
        }
    }

    private String generateCode(int length) {
        // Generate uppercase alphanumeric code.
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int idx = random.nextInt(alphabet.length);
            sb.append(alphabet[idx]);
        }
        return sb.toString();
    }

    private void send(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        exchange.sendResponseHeaders(status, data.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(data);
        }
    }

    private boolean waitForEntry(CodeEntry entry, long maxWaitMs) {
        long deadline = System.currentTimeMillis() + Math.max(1L, maxWaitMs);
        boolean redeemed = false;
        while (true) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) break;
            synchronized (entry) {
                if (entry.redeemed) {
                    redeemed = true;
                    break;
                }
                if (entry.isExpired()) break;
                try {
                    entry.wait(Math.max(1L, remaining));
                } catch (InterruptedException ignored) {}
            }
        }
        return redeemed;
    }

    private void persistLinkedPlayer(String code, String name, java.util.UUID uuid) {
        try {
            Path dataDir = plugin.getDataFolder().toPath();
            if (!Files.exists(dataDir)) Files.createDirectories(dataDir);
            Path db = dataDir.resolve("players.db");
            String headUrl = "https://mc-heads.net/avatar/gamertag/" + name;
            String json = "{\"code\":\"" + code + "\",\"name\":\"" + name + "\",\"uuid\":\"" + uuid + "\",\"skinhead\":\"" + headUrl + "\",\"linked_at\":\"" + Instant.now().toString() + "\"}\n";
            Files.writeString(db, json, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to persist linked player: " + t.getMessage());
        }
    }

    private static final class CodeEntry {
        final String code;
        private long expiresAt;
        volatile boolean redeemed = false;
        volatile String playerName;
        volatile java.util.UUID playerUuid;

        CodeEntry(String code, long expiresAt) {
            this.code = code;
            this.expiresAt = expiresAt;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }

        long expiresInSeconds() {
            long diff = expiresAt - System.currentTimeMillis();
            return Math.max(0L, diff / 1000L);
        }

        void setExpiresAt(long newExpiry) {
            this.expiresAt = newExpiry;
        }

        void markRedeemed(String name, java.util.UUID uuid) {
            synchronized (this) {
                this.redeemed = true;
                this.playerName = name;
                this.playerUuid = uuid;
                this.notifyAll();
            }
        }
    }
}
