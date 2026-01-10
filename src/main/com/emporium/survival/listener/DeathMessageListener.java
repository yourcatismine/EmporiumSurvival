package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeathMessageListener implements Listener {

    private final EmporiumSurvival plugin;
    private final Pattern hexPattern = Pattern.compile("#[a-fA-F0-9]{6}");

    public DeathMessageListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        FileConfiguration config = plugin.getDeathMessagesConfig();
        if (!config.getBoolean("MESSAGES.ENABLED", true))
            return;

        Player victim = event.getEntity();
        String killerName = null;
        String msgTemplate = null;

        EntityDamageEvent ldc = victim.getLastDamageCause();
        EntityDamageEvent.DamageCause cause = ldc != null ? ldc.getCause() : EntityDamageEvent.DamageCause.CUSTOM;

        // Check for PVP/Entity Attack first
        if (victim.getKiller() != null) {
            killerName = victim.getKiller().getName();
            msgTemplate = config.getString("MESSAGES.ENTITY-ATTACK", "{player} was slain by {killer}");
        } else if (ldc instanceof EntityDamageByEntityEvent) {
            EntityDamageByEntityEvent ede = (EntityDamageByEntityEvent) ldc;
            Entity damager = ede.getDamager();

            // Resolve direct killer name if possible
            if (damager instanceof Player) {
                killerName = damager.getName();
                msgTemplate = config.getString("MESSAGES.ENTITY-ATTACK", "{player} was slain by {killer}");
            } else if (damager instanceof LivingEntity) {
                // For mobs, we might not have a specific killer name variable replacement in
                // the new config logic
                // typically, but the new config uses {killer} for everything.
                // We will use the formatted mob name as {killer}.
                killerName = formatMobName(damager.getType().name());
                msgTemplate = config.getString("MESSAGES.ENTITY-ATTACK", "{player} was slain by {killer}");
            } else if (damager instanceof Projectile) {
                Projectile proj = (Projectile) damager;
                if (proj.getShooter() instanceof Entity) {
                    Entity shooter = (Entity) proj.getShooter();
                    if (shooter instanceof Player) {
                        killerName = shooter.getName();
                        msgTemplate = config.getString("MESSAGES.PROJECTILE.PVP");
                    } else {
                        if (shooter != null)
                            killerName = formatMobName(shooter.getType().name());
                        msgTemplate = config.getString("MESSAGES.PROJECTILE.PVP");
                    }
                }
                if (msgTemplate == null)
                    msgTemplate = config.getString("MESSAGES.PROJECTILE.NORMAL");
            } else if (damager instanceof TNTPrimed || damager instanceof Explosive) {
                msgTemplate = config.getString("MESSAGES.ENTITY-EXPLOSION.NORMAL"); // Fallback
                if (damager instanceof TNTPrimed) {
                    if (((TNTPrimed) damager).getSource() instanceof Player) {
                        killerName = ((TNTPrimed) damager).getSource().getName();
                        msgTemplate = config.getString("MESSAGES.ENTITY-EXPLOSION.PVP");
                    }
                }
            }
        }

        // If no template selected yet, check specific causes
        if (msgTemplate == null) {
            switch (cause) {
                case BLOCK_EXPLOSION:
                    msgTemplate = config.getString("MESSAGES.BLOCK-EXPLOSION");
                    break;
                case CONTACT:
                    msgTemplate = config.getString("MESSAGES.CONTACT");
                    break;
                case DROWNING:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.DROWNING.PVP")
                            : config.getString("MESSAGES.DROWNING.NORMAL");
                    break;
                case FALL:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.FALL.PVP")
                            : config.getString("MESSAGES.FALL.NORMAL");
                    break;
                case FALLING_BLOCK:
                    msgTemplate = config.getString("MESSAGES.FALLING-BLOCK");
                    break;
                case FIRE:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.FIRE.PVP")
                            : config.getString("MESSAGES.FIRE.NORMAL");
                    break;
                case FIRE_TICK:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.FIRE-TICK.PVP")
                            : config.getString("MESSAGES.FIRE-TICK.NORMAL");
                    break;
                case LAVA:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.LAVA.PVP")
                            : config.getString("MESSAGES.LAVA.NORMAL");
                    break;
                case LIGHTNING:
                    msgTemplate = config.getString("MESSAGES.LIGHTNING");
                    break;
                case POISON:
                    msgTemplate = config.getString("MESSAGES.POISON");
                    break;
                case PROJECTILE:
                    // Fallback if not caught by EntityDamageByEntityEvent check above (e.g.
                    // dispenser?)
                    msgTemplate = config.getString("MESSAGES.PROJECTILE.NORMAL");
                    break;
                case STARVATION:
                    msgTemplate = config.getString("MESSAGES.STARVATION");
                    break;
                case SUFFOCATION:
                    msgTemplate = config.getString("MESSAGES.SUFFOCATION");
                    break;
                case SUICIDE:
                    msgTemplate = config.getString("MESSAGES.SUICIDE");
                    break;
                case THORNS:
                    msgTemplate = config.getString("MESSAGES.THORNS");
                    break;
                case VOID:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.VOID.PVP")
                            : config.getString("MESSAGES.VOID.NORMAL");
                    break;
                case WITHER:
                    msgTemplate = config.getString("MESSAGES.WITHER");
                    break;
                case ENTITY_EXPLOSION:
                    msgTemplate = killerName != null ? config.getString("MESSAGES.ENTITY-EXPLOSION.PVP")
                            : config.getString("MESSAGES.ENTITY-EXPLOSION.NORMAL");
                    break;
                default:
                    // ENTITY_ATTACK fallback
                    if (ldc instanceof EntityDamageByEntityEvent) {
                        msgTemplate = config.getString("MESSAGES.ENTITY-ATTACK");
                    }
                    break;
            }
        }

        if (msgTemplate == null)
            msgTemplate = config.getString("MESSAGES.DEFAULT", "{player} died");

        String prefix = config.getString("MESSAGES.PREFIX", "");
        String formatted = prefix + msgTemplate.replace("{player}", victim.getName());
        if (killerName != null) {
            formatted = formatted.replace("{killer}", killerName);
        } else {
            // Clean up unused {killer} placeholder if any
            formatted = formatted.replace("{killer}", "Unknown");
        }

        formatted = colorize(formatted);

        // Broadcast Logic
        boolean radiusEnabled = config.getBoolean("SETTINGS.RADIUS", false);

        event.setDeathMessage(null); // Always hide default

        if (radiusEnabled) {
            int chunks = config.getInt("SETTINGS.CHUNKS", 5);
            int blockRadius = chunks * 16;

            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getWorld().equals(victim.getWorld())
                        && p.getLocation().distance(victim.getLocation()) <= blockRadius) {
                    p.sendMessage(formatted);
                }
            }
            // Also send to victim if they are not included in the loop for some reason?
            // Logic above includes victim as they are online and distance is 0.
        } else {
            // Broadcast to server if radius disabled
            Bukkit.broadcastMessage(formatted);
        }
    }

    private String colorize(String message) {
        if (message == null)
            return "";
        Matcher matcher = hexPattern.matcher(message);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String hexCode = matcher.group();
            StringBuilder builder = new StringBuilder("§x");
            for (char c : hexCode.substring(1).toCharArray()) {
                builder.append("§").append(c);
            }
            matcher.appendReplacement(buffer, builder.toString());
        }
        return ChatColor.translateAlternateColorCodes('&', matcher.appendTail(buffer).toString());
    }

    private String formatMobName(String raw) {
        if (raw == null)
            return "mob";
        return raw.substring(0, 1).toUpperCase() + raw.substring(1).toLowerCase().replace('_', ' ');
    }
}