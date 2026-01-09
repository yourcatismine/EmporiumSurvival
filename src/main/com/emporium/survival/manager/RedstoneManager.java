package com.emporium.survival.manager;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.ClickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class RedstoneManager implements Listener, CommandExecutor {

    // --- CONFIGURATION THRESHOLDS (Events per Second) ---
    // You can adjust these numbers. I ordered them logically: Higher number = More
    // Lag.

    // "Massive Lag Machine" - Disables for 60 seconds
    private static final int THRESHOLD_MASSIVE = 3000;

    // "2nd Lag Machine" - Disables for 20 seconds
    private static final int THRESHOLD_WARNING = 1500;

    // ----------------------------------------------------

    private final JavaPlugin plugin;

    // Storage for counts and disabled chunks (Using String key "world:x:z" for
    // Tracking
    private final Map<String, Integer> chunkRedstoneCounts = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> temporarilyDisabledChunks = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.List<AlertEvent> alertHistory = new java.util.concurrent.CopyOnWriteArrayList<>();
    private long lastBroadcastTime = 0;
    // GUI viewer tracking
    private final java.util.Set<java.util.UUID> guiViewers = new java.util.HashSet<>();
    // Track last notification time per chunk to prevent spam
    private final Map<String, Long> lastNotificationTime = new java.util.concurrent.ConcurrentHashMap<>();
    // Track last notification time per player (to prevent multi-chunk spam)
    private final Map<java.util.UUID, Long> playerNotificationCooldown = new java.util.concurrent.ConcurrentHashMap<>();

    // Inner class to store alert events
    private static class AlertEvent {
        final Chunk chunk;
        final int count;
        final long timestamp;
        final AlertType type;
        final String nearestPlayer;

        AlertEvent(Chunk chunk, int count, AlertType type, String nearestPlayer) {
            this.chunk = chunk;
            this.count = count;
            this.timestamp = System.currentTimeMillis();
            this.type = type;
            this.nearestPlayer = nearestPlayer;
        }
    }

    private enum AlertType {
        MASSIVE("&cᴍᴀѕѕɪᴠᴇ ʜɪɢʜ ᴛʜʀᴇѕʜᴏʟᴅ", org.bukkit.Material.REDSTONE_BLOCK),
        WARNING("&cʜɪɢʜ ᴛʜʀᴇѕʜᴏʟᴅ", org.bukkit.Material.REDSTONE),
        FARM("&cꜰᴀʀᴍ ʀᴇᴅѕᴛᴏɴᴇ", org.bukkit.Material.WHEAT);

        final String displayName;
        final org.bukkit.Material material;

        AlertType(String displayName, org.bukkit.Material material) {
            this.displayName = displayName;
            this.material = material;
        }
    }

    public RedstoneManager(JavaPlugin plugin) {
        this.plugin = plugin;

        // Register the event listener
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Register command executor
        if (plugin.getCommand("rdst") != null) {
            plugin.getCommand("rdst").setExecutor(this);
        }

        // Start the monitoring task (Runs every 1 second / 20 ticks)
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkThresholds, 20L, 20L);

        // Start live GUI update task (Runs every 1 second / 20 ticks)
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateLiveGUI, 20L, 20L);

        // plugin.getLogger().info("RedstoneManager has been enabled!");
    }

    /**
     * Main Logic: Checks redstone counts every second and applies rules.
     */
    private void checkThresholds() {
        for (Map.Entry<String, Integer> entry : chunkRedstoneCounts.entrySet()) {
            String chunkKey = entry.getKey();
            int count = entry.getValue();

            // Parse chunk from key logic
            String[] parts = chunkKey.split(":");
            if (parts.length != 3)
                continue;

            org.bukkit.World world = Bukkit.getWorld(parts[0]);
            if (world == null)
                continue;

            int x = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            Chunk chunk = world.getChunkAt(x, z);

            String nearestPlayer = findNearestPlayer(chunk);

            // Skip if chunk is already disabled
            if (temporarilyDisabledChunks.containsKey(chunkKey)) {
                continue;
            }

            // --- RULE 1: Massive Lag Machine (60s Disable) ---
            if (count >= THRESHOLD_MASSIVE) {
                // Only notify if not already notified recently (prevent spam)
                Long lastNotified = lastNotificationTime.get(chunkKey);
                if (lastNotified == null || System.currentTimeMillis() - lastNotified > 60000) {
                    temporarilyDisabledChunks.put(chunkKey, System.currentTimeMillis() + 60000);
                    notifyNearbyPlayers(chunk, 60);
                    lastNotificationTime.put(chunkKey, System.currentTimeMillis());
                    alertHistory.add(new AlertEvent(chunk, count, AlertType.MASSIVE, nearestPlayer));

                    if (System.currentTimeMillis() - lastBroadcastTime > 20000) {
                        broadcastAlert("Massive high threshold detected at", chunk, count, THRESHOLD_MASSIVE, 60);
                        lastBroadcastTime = System.currentTimeMillis();
                    }

                    plugin.getLogger().warning(
                            "Massive Lag Machine disabled for 60s at " + formatLocation(chunk) + " (Count: " + count
                                    + ")");
                }
            }
            // --- RULE 2: 2nd Lag Machine (20s Disable) ---
            else if (count >= THRESHOLD_WARNING) {
                // Only notify if not already notified recently (prevent spam)
                Long lastNotified = lastNotificationTime.get(chunkKey);
                if (lastNotified == null || System.currentTimeMillis() - lastNotified > 20000) {
                    temporarilyDisabledChunks.put(chunkKey, System.currentTimeMillis() + 20000);
                    notifyNearbyPlayers(chunk, 20);
                    lastNotificationTime.put(chunkKey, System.currentTimeMillis());
                    alertHistory.add(new AlertEvent(chunk, count, AlertType.WARNING, nearestPlayer));

                    if (System.currentTimeMillis() - lastBroadcastTime > 20000) {
                        broadcastAlert("High threshold detected at", chunk, count, THRESHOLD_WARNING, 20);
                        lastBroadcastTime = System.currentTimeMillis();
                    }
                }
            }
        }

        // Clear counts for the next second
        chunkRedstoneCounts.clear();

        // Cleanup old temp bans
        temporarilyDisabledChunks.entrySet().removeIf(entry -> System.currentTimeMillis() > entry.getValue());

        // Cleanup old alerts (keep only for 1 hour)
        alertHistory.removeIf(alert -> System.currentTimeMillis() - alert.timestamp > 3600000);
    }

    /**
     * Find the nearest player to a chunk
     */
    private String findNearestPlayer(Chunk chunk) {
        org.bukkit.Location chunkCenter = new org.bukkit.Location(
                chunk.getWorld(),
                chunk.getX() * 16 + 8,
                64,
                chunk.getZ() * 16 + 8);

        Player nearest = null;
        double minDist = Double.MAX_VALUE;

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getWorld().equals(chunk.getWorld()))
                continue;
            double dist = p.getLocation().distance(chunkCenter);
            if (dist < minDist) {
                minDist = dist;
                nearest = p;
            }
        }

        return nearest != null ? nearest.getName() : "Unknown";
    }

    /**
     * Notify all nearby players that their area has been disabled
     */
    private void notifyNearbyPlayers(Chunk chunk, int seconds) {
        int searchRadius = 3; // chunks
        long now = System.currentTimeMillis();
        long cooldown = 30000; // 30 second cooldown per player

        for (int dx = -searchRadius; dx <= searchRadius; dx++) {
            for (int dz = -searchRadius; dz <= searchRadius; dz++) {
                try {
                    Chunk nearChunk = chunk.getWorld().getChunkAt(chunk.getX() + dx, chunk.getZ() + dz);
                    for (org.bukkit.entity.Entity entity : nearChunk.getEntities()) {
                        if (entity instanceof org.bukkit.entity.Player) {
                            org.bukkit.entity.Player player = (org.bukkit.entity.Player) entity;

                            // Check per-player cooldown
                            Long lastNotified = playerNotificationCooldown.get(player.getUniqueId());
                            if (lastNotified != null && now - lastNotified < cooldown) {
                                continue; // Skip this player, they were notified recently
                            }

                            // Send notification
                            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                                    "&cYour area has been flagged by our &fSystem\n&cHigh redstone threshold has detected to your area.\n&cYour redstones has been disabled for &a"
                                            + seconds + "s"));
                            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 1.0f);

                            // Update player cooldown
                            playerNotificationCooldown.put(player.getUniqueId(), now);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * Update live GUI countdown timers every second
     */
    private void updateLiveGUI() {
        for (java.util.UUID uuid : new java.util.HashSet<>(guiViewers)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                guiViewers.remove(uuid);
                continue;
            }

            // Check if they still have the GUI open
            String title = player.getOpenInventory().getTitle();
            if (!title.contains("ʀᴇᴅѕᴛᴏɴᴇ ᴍᴀɴᴀɢᴇʀ")) {
                guiViewers.remove(uuid);
                continue;
            }

            // Update the items in their inventory
            org.bukkit.inventory.Inventory inv = player.getOpenInventory().getTopInventory();

            // Get deduplicated alerts
            java.util.List<AlertEvent> recentAlerts = new java.util.ArrayList<>(alertHistory);
            recentAlerts.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));

            java.util.Map<String, AlertEvent> uniqueAlerts = new java.util.LinkedHashMap<>();
            for (AlertEvent alert : recentAlerts) {
                String chunkKey = alert.chunk.getWorld().getName() + ":" + alert.chunk.getX() + ":"
                        + alert.chunk.getZ();
                if (!uniqueAlerts.containsKey(chunkKey)) {
                    uniqueAlerts.put(chunkKey, alert);
                }
            }

            int slot = 0;
            for (AlertEvent alert : uniqueAlerts.values()) {
                if (slot >= 45)
                    break;

                org.bukkit.inventory.ItemStack item = inv.getItem(slot);
                if (item != null && item.getType() != org.bukkit.Material.AIR) {
                    org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
                    if (meta != null) {
                        // Update only the time lore (3rd line, index 2)
                        java.util.List<String> lore = meta.getLore();
                        if (lore != null && lore.size() >= 3) {
                            lore.set(2, color("&f" + formatTimeAgo(alert.timestamp)));
                            meta.setLore(lore);
                            item.setItemMeta(meta);
                        }
                    }
                }
                slot++;
            }
        }
    }

    /**
     * Event Handler: Detects redstone updates.
     */
    @EventHandler

    public void onRedstone(BlockRedstoneEvent event) {
        Chunk chunk = event.getBlock().getChunk();
        String chunkKey = chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();

        // 1. Check Temp Ban
        if (temporarilyDisabledChunks.containsKey(chunkKey)) {
            if (System.currentTimeMillis() < temporarilyDisabledChunks.get(chunkKey)) {
                // Fully disable redstone by setting both old and new current to 0
                event.setNewCurrent(0);
                // Also prevent the redstone from updating at all
                if (event.getOldCurrent() > 0) {
                    event.setNewCurrent(0);
                }
                return;
            } else {
                temporarilyDisabledChunks.remove(chunkKey); // Time is up, unban
            }
        }

        // 2. Count Activity
        chunkRedstoneCounts.put(chunkKey, chunkRedstoneCounts.getOrDefault(chunkKey, 0) + 1);
    }

    /**
     * Command Handler: /redstone gui and /unbanredstone
     */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;

        // Handle /rdst
        if (command.getName().equalsIgnoreCase("rdst")) {
            if (!player.hasPermission("redstonemanager.admin")) {
                player.sendMessage(ChatColor.RED + "You do not have permission.");
                return true;
            }
            openRedstoneGUI(player);
            return true;
        }

        return false;
    }

    /**
     * Opens a GUI showing redstone status for the current chunk
     */
    private void openRedstoneGUI(Player player) {
        org.bukkit.inventory.Inventory gui = Bukkit.createInventory(null, 54,
                color("&8ʀᴇᴅѕᴛᴏɴᴇ ᴍᴀɴᴀɢᴇʀ"));

        // Display recent alerts (sorted by most recent first)
        java.util.List<AlertEvent> recentAlerts = new java.util.ArrayList<>(alertHistory);
        recentAlerts.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));

        // Deduplicate by chunk - only show the most recent alert per chunk
        java.util.Map<String, AlertEvent> uniqueAlerts = new java.util.LinkedHashMap<>();
        for (AlertEvent alert : recentAlerts) {
            String chunkKey = alert.chunk.getWorld().getName() + ":" + alert.chunk.getX() + ":" + alert.chunk.getZ();
            if (!uniqueAlerts.containsKey(chunkKey)) {
                uniqueAlerts.put(chunkKey, alert);
            }
        }

        int slot = 0; // Start from slot 0

        for (AlertEvent alert : uniqueAlerts.values()) {
            if (slot >= 45)
                break; // Don't fill bottom row (slots 45-53)

            org.bukkit.inventory.ItemStack alertItem = new org.bukkit.inventory.ItemStack(alert.type.material);
            org.bukkit.inventory.meta.ItemMeta alertMeta = alertItem.getItemMeta();
            if (alertMeta != null) {
                alertMeta.setDisplayName(color(alert.type.displayName));
                java.util.List<String> alertLore = new java.util.ArrayList<>();
                alertLore.add(color("&fNear Players: &7" + alert.nearestPlayer));
                alertLore.add(color("&fThreshold: &7" + alert.count));
                alertLore.add(color("&f" + formatTimeAgo(alert.timestamp)));
                alertLore.add(color("&7(Click to teleport)"));
                alertMeta.setLore(alertLore);
                alertItem.setItemMeta(alertMeta);
            }
            gui.setItem(slot++, alertItem);
        }

        // Refresh button at slot 49 (bottom row, middle)
        org.bukkit.inventory.ItemStack refresh = new org.bukkit.inventory.ItemStack(org.bukkit.Material.MILK_BUCKET);
        org.bukkit.inventory.meta.ItemMeta refreshMeta = refresh.getItemMeta();
        if (refreshMeta != null) {
            refreshMeta.setDisplayName(color("&7ʀᴇꜰʀᴇѕʜ"));
            refreshMeta.setLore(java.util.List.of(color("&fClick to refresh")));
            refresh.setItemMeta(refreshMeta);
        }
        gui.setItem(49, refresh);

        guiViewers.add(player.getUniqueId());
        player.openInventory(gui);
    }

    /**
     * Format time ago (e.g. "3d 59m 59s")
     */
    private String formatTimeAgo(long timestamp) {
        long elapsed = System.currentTimeMillis() - timestamp;
        long seconds = elapsed / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;

        if (days > 0) {
            return days + "d " + (hours % 24) + "h " + (minutes % 60) + "m";
        } else if (hours > 0) {
            return hours + "h " + (minutes % 60) + "m " + (seconds % 60) + "s";
        } else if (minutes > 0) {
            return minutes + "m " + (seconds % 60) + "s";
        } else {
            return seconds + "s ago";
        }
    }

    // Helper to translate color codes
    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    // Helper to print location nicely
    private String formatLocation(Chunk chunk) {
        return "X:" + (chunk.getX() * 16) + " Z:" + (chunk.getZ() * 16);
    }

    /**
     * Handle clicks in the Redstone Manager GUI
     */
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (!title.contains("ʀᴇᴅѕᴛᴏɴᴇ ᴍᴀɴᴀɢᴇʀ"))
            return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player))
            return;
        Player player = (Player) event.getWhoClicked();

        int slot = event.getRawSlot();

        // Only handle clicks in the top inventory (GUI), not player inventory
        if (slot < 0 || slot >= 54)
            return;

        // Only play sound if there's an actual item in the slot
        if (event.getCurrentItem() != null && event.getCurrentItem().getType() != org.bukkit.Material.AIR) {
            try {
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
            } catch (Exception ignored) {
            }
        }

        // Handle refresh button (slot 49)
        if (slot == 49) {
            openRedstoneGUI(player);
            return;
        }

        // Handle alert clicks (slots 0-44, bottom row is empty except refresh)
        if (slot >= 0 && slot < 45) {
            // Get deduplicated alerts
            java.util.List<AlertEvent> recentAlerts = new java.util.ArrayList<>(alertHistory);
            recentAlerts.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));

            java.util.Map<String, AlertEvent> uniqueAlerts = new java.util.LinkedHashMap<>();
            for (AlertEvent alert : recentAlerts) {
                String chunkKey = alert.chunk.getWorld().getName() + ":" + alert.chunk.getX() + ":"
                        + alert.chunk.getZ();
                if (!uniqueAlerts.containsKey(chunkKey)) {
                    uniqueAlerts.put(chunkKey, alert);
                }
            }

            java.util.List<AlertEvent> alertList = new java.util.ArrayList<>(uniqueAlerts.values());

            if (slot < alertList.size()) {
                AlertEvent alert = alertList.get(slot);
                org.bukkit.Location teleportLoc = new org.bukkit.Location(
                        alert.chunk.getWorld(),
                        alert.chunk.getX() * 16 + 8,
                        alert.chunk.getWorld().getHighestBlockYAt(alert.chunk.getX() * 16 + 8,
                                alert.chunk.getZ() * 16 + 8) + 1,
                        alert.chunk.getZ() * 16 + 8);

                player.teleport(teleportLoc);
                // player.sendMessage(ChatColor.GREEN + "Teleported to alert location!");
                player.closeInventory();
            }
        }
    }

    /**
     * Remove player from GUI viewers when they close the inventory
     */
    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        String title = event.getView().getTitle();
        if (title.contains("ʀᴇᴅѕᴛᴏɴᴇ ᴍᴀɴᴀɢᴇʀ")) {
            guiViewers.remove(event.getPlayer().getUniqueId());
        }
    }

    // Helper to send messages to Ops
    private void broadcastAlert(String prefix, Chunk chunk, int count, int maxThreshold, int seconds) {
        int x = chunk.getX() * 16 + 8;
        int z = chunk.getZ() * 16 + 8;
        int y = chunk.getWorld().getHighestBlockYAt(x, z);

        // Construct the message:
        // &c[Prefix] &a[x y z] &4[count/max]. &cTemporary disabled for &a<SECONDS>

        TextComponent message = new TextComponent("");

        // Prefix
        TextComponent part1 = new TextComponent(ChatColor.RED + prefix + " ");
        message.addExtra(part1);

        // Coords
        TextComponent coords = new TextComponent(ChatColor.GREEN + "[" + x + " " + y + " " + z + "] ");
        coords.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tp " + x + " " + y + " " + z));
        coords.setHoverEvent(
                new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("Click to teleport").create()));
        message.addExtra(coords);

        // Threshold info
        TextComponent part2 = new TextComponent(ChatColor.DARK_RED + "[" + count + "/" + maxThreshold + "]. ");
        message.addExtra(part2);

        // Disabled info
        TextComponent part3 = new TextComponent(ChatColor.RED + "Temporary disabled for ");
        message.addExtra(part3);

        TextComponent secondsPart = new TextComponent(ChatColor.GREEN + String.valueOf(seconds) + "s");
        message.addExtra(secondsPart);

        broadcastAdmin(message);
    }

    // Helper to send messages to Ops
    private void broadcastAdmin(String message) {
        broadcastAdmin(new TextComponent(message));
    }

    private void broadcastAdmin(TextComponent message) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("emporium.admin.redstone")) {
                p.spigot().sendMessage(message);
            }
        }
    }
}