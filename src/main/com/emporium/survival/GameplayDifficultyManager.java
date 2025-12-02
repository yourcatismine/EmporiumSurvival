package com.emporium.survival;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Iterator;

/**
 * Registers listeners that apply gameplay difficulty modifiers based on the selected ServerDifficulty.
 */
public class GameplayDifficultyManager implements Listener {

    private final JavaPlugin plugin;
    private final ServerDifficulty difficulty;

    public GameplayDifficultyManager(JavaPlugin plugin, ServerDifficulty difficulty) {
        this.plugin = plugin;
        this.difficulty = difficulty;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("GameplayDifficultyManager enabled for " + difficulty);
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        Entity ent = event.getEntity();
        if (ent instanceof Player) {
            double mult = difficulty.getPlayerDamageMultiplier();
            double newDamage = event.getDamage() * mult;
            event.setDamage(newDamage);
        }
    }

    @EventHandler
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        Entity ent = event.getEntity();
        if (ent instanceof LivingEntity && !(ent instanceof Player)) {
            LivingEntity le = (LivingEntity) ent;
            AttributeInstance attr = le.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (attr != null) {
                double base = attr.getBaseValue();
                double mult = difficulty.getMobHealthMultiplier();
                double newMax = Math.max(1.0, base * mult);
                attr.setBaseValue(newMax);
                // Ensure current health is not above the new max
                if (le.getHealth() > newMax) le.setHealth(newMax);
            }
        }
    }

    @EventHandler
    public void onEntityRegain(EntityRegainHealthEvent event) {
        // Reduce natural regeneration amounts when appropriate
        if (event.getEntity() instanceof Player && event.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN) {
            double mult = difficulty.getNaturalRegenMultiplier();
            event.setAmount((float) Math.max(0.0, event.getAmount() * mult));
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        // Reduce mob drops according to drop multiplier
        double mult = difficulty.getDropRateMultiplier();
        if (mult <= 0.0) {
            event.getDrops().clear();
            return;
        }

        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack stack = it.next();
            int amount = Math.max(1, (int) Math.round(stack.getAmount() * mult));
            stack.setAmount(amount);
        }
    }
}
