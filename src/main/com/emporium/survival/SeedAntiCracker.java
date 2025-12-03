package com.emporium.survival;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.util.List;
import java.util.Random;

/**
 * Simple seed anti-cracker listener. Blocks/handles `/seed` command attempts
 * in configured worlds for non-operator players.
 */
public class SeedAntiCracker implements Listener {

    private final JavaPlugin plugin;
    private final List<String> worlds;
    private final String action; // cancel, kick, ban, spoof
    private final long banDurationMillis;
    private final String banReason;
    private final String kickMessage;
    // Spoof config
    private final String spoofMode; // random or static
    private final String spoofStaticSeed;
    private final String spoofFormat;
    private final Random random = new Random();

    public SeedAntiCracker(JavaPlugin plugin) {
        this.plugin = plugin;
        this.worlds = plugin.getConfig().getStringList("settings.seed-anti-cracker.worlds");
        this.action = plugin.getConfig().getString("settings.seed-anti-cracker.action", "cancel").toLowerCase();
        long minutes = plugin.getConfig().getLong("settings.seed-anti-cracker.ban-duration-minutes", 0L);
        this.banDurationMillis = minutes > 0 ? minutes * 60L * 1000L : 0L;
        this.banReason = plugin.getConfig().getString("settings.seed-anti-cracker.ban-reason", "Attempted to obtain world seed");
        this.kickMessage = plugin.getConfig().getString("settings.seed-anti-cracker.kick-message", "You are not allowed to use that command.");

        // Spoof settings
        this.spoofMode = plugin.getConfig().getString("settings.seed-anti-cracker.spoof.mode", "random").toLowerCase();
        this.spoofStaticSeed = plugin.getConfig().getString("settings.seed-anti-cracker.spoof.static-seed", "1234567890123456789");
        this.spoofFormat = plugin.getConfig().getString("settings.seed-anti-cracker.spoof.message-format", "World seed: {seed}");

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message == null) return;
        String lower = message.toLowerCase().trim();

        // match commands starting with /seed (covers /seed and /seed ...)
        if (!lower.startsWith("/seed")) return;

        Player player = event.getPlayer();
        if (player.isOp()) return; // allow ops

        String worldName = player.getWorld().getName();
        if (worlds != null && !worlds.isEmpty() && !worlds.contains(worldName)) return;

        // Cancel the command and take configured action
        event.setCancelled(true);

        switch (action) {
            case "kick":
                player.kickPlayer(kickMessage);
                break;
            case "ban":
                // Try to use the BanList API; some server implementations (Paper)
                // may expect different generic types and throw a ClassCastException.
                // Fall back to OfflinePlayer#setBanned(true) if that happens.
                try {
                    BanList bl = Bukkit.getBanList(BanList.Type.NAME);
                    if (banDurationMillis > 0) {
                        Instant expiry = Instant.now().plusMillis(banDurationMillis);
                        bl.addBan(player.getName(), banReason, expiry, "SeedAntiCracker");
                    } else {
                        bl.addBan(player.getName(), banReason, (Instant) null, "SeedAntiCracker");
                    }
                } catch (ClassCastException ex) {
                    // Fallback: use console commands to ban/pardon so we avoid
                    // implementation-specific BanList issues. This works across
                    // server implementations without relying on OfflinePlayer APIs.
                    String banCmd = "ban " + player.getName() + " " + banReason;
                    try {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), banCmd);
                    } catch (Exception e) {
                        // silent fail
                    }
                    if (banDurationMillis > 0) {
                        long ticks = Math.max(1L, banDurationMillis / 50L);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            String pardCmd = "pardon " + player.getName();
                            try {
                                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), pardCmd);
                            } catch (Exception e) {
                                // silent fail
                            }
                        }, ticks);
                    }
                }
                player.kickPlayer(banReason);
                break;
            case "spoof":
                // Generate fake seed according to config
                String fakeSeed;
                if ("static".equals(spoofMode)) {
                    fakeSeed = spoofStaticSeed;
                } else {
                    // use a positive long-like decimal string
                    long v = random.nextLong();
                    if (v == Long.MIN_VALUE) v = 0;
                    fakeSeed = Long.toString(Math.abs(v));
                }
                String msg = spoofFormat.replace("{seed}", fakeSeed);
                player.sendMessage(msg);
                break;
            case "cancel":
            default:
                player.sendMessage(kickMessage);
                break;
        }
    }
}
