package com.emporium.survival;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.plugin.PluginManager;

import com.emporium.survival.listener.ReturnOnDeathListener;
import com.emporium.survival.listener.SeedAntiCracker;
import com.emporium.survival.manager.KitManager;
// gameplay difficulty manager removed

import java.util.List;
import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;
import java.util.Map;
import java.util.Queue;
import java.util.LinkedList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.ChatColor;

public class EmporiumSurvival extends JavaPlugin {

    private int mergeRadius;
    private int checkInterval;
    private boolean debugMode;
    
    private KitManager kitManager;
    // map of player UUID -> protection expiry epoch millis
    private final Map<UUID, Long> rtpProtected = new ConcurrentHashMap<>();
    // RTP queue (players waiting to be processed)
    private final Queue<UUID> rtpQueue = new LinkedList<>();
    private final Random rtpRandom = new Random();
    private boolean rtpBusy = false;
    private BukkitRunnable rtpQueueNotifier = null;

    @Override
    public void onEnable() {
        // Load configuration
        saveDefaultConfig();
        loadConfigValues();

        // Ensure kit file exists in plugin folder and load it
        saveResource("kit.yml", false);
        kitManager = new KitManager(this);

        // Gameplay difficulty system removed; rely on vanilla difficulty settings.

        // Seed anti-cracker (block /seed usage in configured worlds)
        if (getConfig().getBoolean("settings.seed-anti-cracker.enabled", false)) {
            new SeedAntiCracker(this);
        }

        // Register listener for returning players and giving kits
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new ReturnOnDeathListener(this, kitManager), this);
        pm.registerEvents(new com.emporium.survival.listener.RTPProtectionListener(this), this);

        // Register /rtp command (OP only)
        if (getCommand("rtp") != null) {
            getCommand("rtp").setExecutor(new com.emporium.survival.commands.RTPCommand(this));
        }

        getLogger().info("EmporiumSurvival has been enabled!");
        getLogger().info("Item Stacking Radius: " + mergeRadius);

        // Start the stacking task
        startStackingTask();
    }

    @Override
    public void onDisable() {
        getLogger().info("EmporiumSurvival has been disabled.");
    }

    private void loadConfigValues() {
        FileConfiguration config = getConfig();
        int baseMergeRadius = config.getInt("settings.merge-radius", 5);
        int baseCheckInterval = config.getInt("settings.check-interval-ticks", 20); // Default 1 second

        // Difficulty system removed: use configured values directly
        mergeRadius = Math.max(1, baseMergeRadius);
        checkInterval = Math.max(1, baseCheckInterval);
        debugMode = config.getBoolean("settings.debug", false);

        getLogger().info("Config loaded. MergeRadius: " + mergeRadius + ", CheckInterval: " + checkInterval);
    }

    private void startStackingTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                stackItems();
            }
        }.runTaskTimer(this, checkInterval, checkInterval);
    }

    private void stackItems() {
        for (World world : Bukkit.getWorlds()) {
            // Get all item entities in the world
            List<Item> items = (List<Item>) world.getEntitiesByClass(Item.class);

            // Iterate through items to find merge candidates
            for (Item mainItem : items) {
                // Skip if item is already dead/picked up or invalid
                if (!mainItem.isValid() || mainItem.isDead()) continue;

                ItemStack mainStack = mainItem.getItemStack();
                int maxStackSize = mainStack.getMaxStackSize();

                // If stack is already full, we can't merge *into* it (but others might merge into it, handled in their loop)
                // However, for simplicity, we skip full sources to prevent logic loops
                if (mainStack.getAmount() >= maxStackSize) continue;

                // Scan for nearby entities within the config radius
                List<Entity> nearbyEntities = mainItem.getNearbyEntities(mergeRadius, mergeRadius, mergeRadius);

                for (Entity entity : nearbyEntities) {
                    // Check if the nearby entity is an Item
                    if (!(entity instanceof Item)) continue;
                    
                    Item otherItem = (Item) entity;

                    // Basic validity checks
                    if (otherItem.equals(mainItem)) continue; // Don't merge with self
                    if (!otherItem.isValid() || otherItem.isDead()) continue;

                    ItemStack otherStack = otherItem.getItemStack();

                    // Check if items are similar (Type, Meta, etc.)
                    if (mainStack.isSimilar(otherStack)) {
                        attemptMerge(mainItem, otherItem, maxStackSize);
                        
                        // If main item becomes full during this inner loop, break inner loop
                        if (mainItem.getItemStack().getAmount() >= maxStackSize) {
                            break;
                        }
                    }
                }
            }
        }
    }

    private void attemptMerge(Item target, Item source, int maxStackSize) {
        ItemStack targetStack = target.getItemStack();
        ItemStack sourceStack = source.getItemStack();

        int spaceAvailable = maxStackSize - targetStack.getAmount();
        
        if (spaceAvailable <= 0) return;

        int amountToMove = Math.min(spaceAvailable, sourceStack.getAmount());

        if (amountToMove > 0) {
            // Update target amount
            targetStack.setAmount(targetStack.getAmount() + amountToMove);
            target.setItemStack(targetStack);

            // Update source amount
            int remainingSourceAmount = sourceStack.getAmount() - amountToMove;
            
            if (remainingSourceAmount <= 0) {
                source.remove(); // Remove the source item entity if empty
                if (debugMode) {
                    getLogger().info("Merged " + amountToMove + " items. Source removed.");
                }
            } else {
                sourceStack.setAmount(remainingSourceAmount);
                source.setItemStack(sourceStack); // Update the source entity with remainder
                if (debugMode) {
                    getLogger().info("Merged " + amountToMove + " items. Source remains with " + remainingSourceAmount);
                }
            }
            
            // Visual feedback (optional, keeps items fresh)
            target.setPickupDelay(Math.min(target.getPickupDelay(), source.getPickupDelay()));
            target.setTicksLived(1); // Reset despawn timer for the combined stack
        }
    }

    // RTP protection API
    public void protectPlayerForRtp(UUID playerUuid, int seconds) {
        long expiry = System.currentTimeMillis() + Math.max(1, seconds) * 1000L;
        rtpProtected.put(playerUuid, expiry);
    }

    public void unprotectPlayerForRtp(UUID playerUuid) {
        rtpProtected.remove(playerUuid);
    }

    public boolean isPlayerProtectedForRtp(UUID playerUuid) {
        Long exp = rtpProtected.get(playerUuid);
        if (exp == null) return false;
        if (System.currentTimeMillis() > exp) {
            rtpProtected.remove(playerUuid);
            return false;
        }
        return true;
    }

    // RTP queue API
    public synchronized int enqueueRtp(Player player) {
        UUID id = player.getUniqueId();
        // avoid duplicates
        if (rtpQueue.contains(id)) {
            int pos = 1;
            for (UUID u : rtpQueue) {
                if (u.equals(id)) return pos;
                pos++;
            }
            return pos;
        }
        rtpQueue.add(id);
        int position = rtpQueue.size();
        // Start or ensure the notifier is running so queued players see updates
        if (rtpQueueNotifier == null) {
            rtpQueueNotifier = new BukkitRunnable() {
                @Override
                public void run() {
                    // Snapshot queue to avoid concurrent modification
                    List<UUID> snapshot = new ArrayList<>(rtpQueue);
                    int pos = 1;
                    for (UUID uid : snapshot) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p == null || !p.isOnline()) {
                            pos++;
                            continue;
                        }
                        String msg = "&7ꜰɪɴᴅɪɴɢ ѕᴀꜰᴇ ʟᴏᴄᴀᴛɪᴏɴѕ ǫᴜᴇᴜᴇ &b#" + pos;
                        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.translateAlternateColorCodes('&', msg)));
                        pos++;
                    }
                    // if queue becomes empty, cancel this notifier
                    if (rtpQueue.isEmpty()) {
                        this.cancel();
                        rtpQueueNotifier = null;
                    }
                }
            };
            rtpQueueNotifier.runTaskTimer(this, 0L, 20L); // update every 20 ticks (1s)
        }
        // If not busy, start processing immediately
        if (!rtpBusy) {
            processNextRtp();
        }
        return position;
    }

    // Start or continue processing the RTP queue. Must be called on main thread.
    public synchronized void processNextRtp() {
        UUID next = rtpQueue.poll();
        if (next == null) {
            rtpBusy = false;
            // cancel notifier if running
            if (rtpQueueNotifier != null) {
                rtpQueueNotifier.cancel();
                rtpQueueNotifier = null;
            }
            return;
        }
        rtpBusy = true;
        Player player = Bukkit.getPlayer(next);
        if (player == null || !player.isOnline()) {
            // Skip and continue
            // schedule next tick to avoid deep recursion
            new BukkitRunnable() {
                @Override
                public void run() {
                    processNextRtp();
                }
            }.runTask(this);
            return;
        }

        // Perform the RTP for this player
        performRtp(player);
    }

    // Performs the actual teleport and landing protection; will call processNextRtp()
    // when the player lands or is skipped.
    public void performRtp(Player player) {
        // Read min/max from config
        double minX = getConfig().getDouble("settings.rtp.min-x", -1000.0);
        double minY = getConfig().getDouble("settings.rtp.min-y", 64.0);
        double minZ = getConfig().getDouble("settings.rtp.min-z", -1000.0);
        double maxX = getConfig().getDouble("settings.rtp.max-x", 1000.0);
        double maxY = getConfig().getDouble("settings.rtp.max-y", getServer().getWorlds().get(0).getMaxHeight() - 10);
        double maxZ = getConfig().getDouble("settings.rtp.max-z", 1000.0);

        String worldName = getConfig().getString("settings.rtp.world", player.getWorld().getName());
        World targetWorld = Bukkit.getWorld(worldName);
        if (targetWorld == null) targetWorld = player.getWorld();

        // Prepare ignore-materials from config
        List<String> ignoreNames = getConfig().getStringList("settings.rtp.ignore-blocks");
        java.util.Set<Material> ignoreMaterials = new java.util.HashSet<>();
        for (String name : ignoreNames) {
            Material m = Material.matchMaterial(name);
            if (m != null) ignoreMaterials.add(m);
        }

        // How many attempts to try finding a safe spot
        int attempts = getConfig().getInt("settings.rtp.search-attempts", 20);

        Location teleportLoc = null;
        double chosenX = 0, chosenZ = 0;
        for (int i = 0; i < attempts; i++) {
            double tx = minX + rtpRandom.nextDouble() * (maxX - minX);
            double tz = minZ + rtpRandom.nextDouble() * (maxZ - minZ);
            int xi = (int) Math.floor(tx);
            int zi = (int) Math.floor(tz);

            org.bukkit.block.Block top = targetWorld.getHighestBlockAt(xi, zi);
            if (top == null) continue;
            Material topMat = top.getType();
            if (ignoreMaterials.contains(topMat)) continue;

            chosenX = tx;
            chosenZ = tz;
            teleportLoc = new Location(targetWorld, chosenX, maxY, chosenZ);
            break;
        }

        if (teleportLoc == null) {
            player.sendMessage("Could not find a safe random location. Try again later.");
            // done with this player; move to next
            new BukkitRunnable() {
                @Override
                public void run() {
                    processNextRtp();
                }
            }.runTask(this);
            return;
        }

        // Teleport and protect
        player.teleport(teleportLoc);
        player.setFallDistance(0.0f);
        player.setNoDamageTicks(20 * 4);

        int protectionSeconds = getConfig().getInt("settings.rtp.protection-seconds", 10);
        protectPlayerForRtp(player.getUniqueId(), protectionSeconds);

        // Schedule effect application one tick later and a landing monitor
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    // continue with next queued player
                    processNextRtp();
                    return;
                }
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * Math.max(5, protectionSeconds), 0, false, false));

                // Show configured title/subtitle and play sound if configured
                try {
                    String titleCfg = getConfig().getString("settings.rtp.title.title", "&cɢᴏᴏᴅʟᴜᴄᴋ");
                    String subtitleCfg = getConfig().getString("settings.rtp.title.subtitle", "{biome} | &aᴏᴠᴇʀᴡᴏʀʟᴅ");
                    String soundCfg = getConfig().getString("settings.rtp.title.sound", "minecraft:entity.zombified_piglin.death");

                    // Resolve biome placeholder
                    String biomeName = "unknown";
                    try {
                        org.bukkit.block.Biome b = player.getLocation().getBlock().getBiome();
                        biomeName = b.name().replace('_', ' ').toLowerCase();
                        biomeName = Character.toUpperCase(biomeName.charAt(0)) + biomeName.substring(1);
                    } catch (Throwable ignored) {}

                    String titleText = net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', titleCfg.replace("{biome}", biomeName));
                    String subtitleText = net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', subtitleCfg.replace("{biome}", biomeName));

                    // Send title (fadeIn=10, stay=60, fadeOut=10)
                    player.sendTitle(titleText, subtitleText, 10, 60, 10);

                    // Play sound if valid
                    if (soundCfg != null && !soundCfg.isEmpty()) {
                        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
                        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                        try {
                            org.bukkit.Sound sound = org.bukkit.Sound.valueOf(enumName);
                            player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
                        } catch (IllegalArgumentException ignored) {
                            // invalid sound name; ignore
                        }
                    }
                } catch (Throwable ignored) {}

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (!player.isOnline()) {
                            cancel();
                            processNextRtp();
                            return;
                        }
                        if (player.isOnGround()) {
                            player.removePotionEffect(PotionEffectType.SLOW_FALLING);
                            unprotectPlayerForRtp(player.getUniqueId());
                            cancel();
                            // process next player in queue
                            processNextRtp();
                        }
                    }
                }.runTaskTimer(EmporiumSurvival.this, 2L, 2L);
            }
        }.runTaskLater(this, 1L);
    }
}