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

import java.util.List;
import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;

public class EmporiumSurvival extends JavaPlugin {

    private int mergeRadius;
    private int checkInterval;
    private boolean debugMode;
    private ServerDifficulty difficulty;
    private KitManager kitManager;

    @Override
    public void onEnable() {
        // Load configuration
        saveDefaultConfig();
        loadConfigValues();

        // Ensure kit file exists in plugin folder and load it
        saveResource("kit.yml", false);
        kitManager = new KitManager(this);

        // Register gameplay difficulty manager to apply survival modifiers
        new GameplayDifficultyManager(this, difficulty);

        // If EXTREME_PLUS enable extra behavior manager
        if (difficulty == ServerDifficulty.EXTREME_PLUS) {
            new ExtremePlusManager(this);
        }

        // Seed anti-cracker (block /seed usage in configured worlds)
        if (getConfig().getBoolean("settings.seed-anti-cracker.enabled", false)) {
            new SeedAntiCracker(this);
        }

        // Register listener for returning players and giving kits
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new ReturnOnDeathListener(this, kitManager), this);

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
        // Read configured difficulty and apply modifiers
        difficulty = ServerDifficulty.fromString(config.getString("settings.difficulty", "NORMAL"));

        int baseMergeRadius = config.getInt("settings.merge-radius", 5);
        int baseCheckInterval = config.getInt("settings.check-interval-ticks", 20); // Default 1 second

        mergeRadius = Math.max(1, (int) Math.round(baseMergeRadius * difficulty.getMergeRadiusModifier()));
        checkInterval = Math.max(1, (int) Math.round(baseCheckInterval * difficulty.getCheckIntervalModifier()));
        debugMode = config.getBoolean("settings.debug", false);

        getLogger().info("Server difficulty: " + difficulty);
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
}