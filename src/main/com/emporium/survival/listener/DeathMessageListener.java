package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.List;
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
        Player victim = event.getEntity();
        String killerName = null;
        String msgTemplate = plugin.getConfig().getString("death-messages.death-message-unknown", "#FF0000 ☠ " + victim.getName() + " died mysteriously");

        // 1. PVP / MOBS / PROJECTILES
        if (victim.getKiller() != null) {
            Player killer = victim.getKiller();
            killerName = killer.getName();
            msgTemplate = plugin.getConfig().getString("death-messages.death-message-killbyplayer", "#FF0000 ☠ {player} was slain by {killer}");
        } 
        else if (victim.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
            EntityDamageByEntityEvent ede = (EntityDamageByEntityEvent) victim.getLastDamageCause();
            Entity damager = ede.getDamager();

            if (damager instanceof Arrow) {
                Projectile proj = (Projectile) damager;
                if (proj.getShooter() instanceof Skeleton) {
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-skeleton", "#FF0000 ☠ {player} was shot by a Skeleton");
                } else if (proj.getShooter() instanceof Player) {
                    killerName = ((Player) proj.getShooter()).getName();
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-arrow-player", "#FF0000 ☠ {player} was shot by {killer}");
                } else {
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-projectile", "#FF0000 ☠ {player} was shot by a projectile");
                }
            } else if (damager instanceof Trident) {
                Projectile proj = (Projectile) damager;
                if (proj.getShooter() instanceof Player) {
                    killerName = ((Player) proj.getShooter()).getName();
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-trident-player", "#FF0000 ☠ {player} was impaled by {killer}");
                }
            } else if (damager instanceof Fireball) {
                if (((Projectile) damager).getShooter() instanceof Ghast) {
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-fireball-ghast", "#FF0000 ☠ {player} was fireballed by a Ghast");
                } else {
                    msgTemplate = plugin.getConfig().getString("death-messages.death-message-fireball", "#FF0000 ☠ {player} was fireballed");
                }
            } else if (damager instanceof LivingEntity) {
                LivingEntity le = (LivingEntity) damager;
                switch (le.getType()) {
                    case ZOMBIE: msgTemplate = plugin.getConfig().getString("death-messages.death-message-zombie"); break;
                    case SKELETON: msgTemplate = plugin.getConfig().getString("death-messages.death-message-skeleton"); break;
                    case CREEPER: msgTemplate = plugin.getConfig().getString("death-messages.death-message-creeper"); break;
                    case SPIDER: msgTemplate = plugin.getConfig().getString("death-messages.death-message-spider"); break;
                    case ENDERMAN: msgTemplate = plugin.getConfig().getString("death-messages.death-message-enderman"); break;
                    case WITHER: msgTemplate = plugin.getConfig().getString("death-messages.death-message-wither-boss"); break;
                    case ENDER_DRAGON: msgTemplate = plugin.getConfig().getString("death-messages.death-message-dragon"); break;
                    default:
                        msgTemplate = plugin.getConfig().getString("death-messages.death-message-killbymob");
                        if (msgTemplate != null) msgTemplate = msgTemplate.replace("{mob}", formatMobName(le.getType().name()));
                        break;
                }
            } else if (damager instanceof TNTPrimed) {
                msgTemplate = plugin.getConfig().getString("death-messages.death-message-tnt", "#FF0000 ☠ {player} was blown up by TNT");
            }
        } 
        
        // 2. ENVIRONMENTAL CAUSES (The "All of them" part)
        else if (victim.getLastDamageCause() != null) {
            EntityDamageEvent.DamageCause cause = victim.getLastDamageCause().getCause();
            switch (cause) {
                case FALL: msgTemplate = plugin.getConfig().getString("death-messages.death-message-fall"); break;
                case VOID: msgTemplate = plugin.getConfig().getString("death-messages.death-message-void"); break;
                case LAVA: msgTemplate = plugin.getConfig().getString("death-messages.death-message-lava"); break;
                case FIRE: msgTemplate = plugin.getConfig().getString("death-messages.death-message-fire"); break;
                case FIRE_TICK: msgTemplate = plugin.getConfig().getString("death-messages.death-message-fire-tick"); break;
                case SUFFOCATION: msgTemplate = plugin.getConfig().getString("death-messages.death-message-suffocation"); break;
                case DROWNING: msgTemplate = plugin.getConfig().getString("death-messages.death-message-drowning"); break;
                case STARVATION: msgTemplate = plugin.getConfig().getString("death-messages.death-message-starvation"); break;
                case POISON: msgTemplate = plugin.getConfig().getString("death-messages.death-message-poison"); break;
                case MAGIC: msgTemplate = plugin.getConfig().getString("death-messages.death-message-magic"); break;
                case WITHER: msgTemplate = plugin.getConfig().getString("death-messages.death-message-wither"); break;
                case FALLING_BLOCK: msgTemplate = plugin.getConfig().getString("death-messages.death-message-falling-block"); break;
                case THORNS: msgTemplate = plugin.getConfig().getString("death-messages.death-message-thorns"); break;
                case DRAGON_BREATH: msgTemplate = plugin.getConfig().getString("death-messages.death-message-dragon-breath"); break;
                case FLY_INTO_WALL: msgTemplate = plugin.getConfig().getString("death-messages.death-message-fly-into-wall"); break;
                case HOT_FLOOR: msgTemplate = plugin.getConfig().getString("death-messages.death-message-hot-floor"); break;
                case CRAMMING: msgTemplate = plugin.getConfig().getString("death-messages.death-message-cramming"); break;
                case FREEZE: msgTemplate = plugin.getConfig().getString("death-messages.death-message-freeze"); break;
                case SONIC_BOOM: msgTemplate = plugin.getConfig().getString("death-messages.death-message-sonic-boom"); break;
                case CONTACT: msgTemplate = plugin.getConfig().getString("death-messages.death-message-cactus"); break;
                case BLOCK_EXPLOSION: msgTemplate = plugin.getConfig().getString("death-messages.death-message-block-explosion"); break;
                case ENTITY_EXPLOSION: msgTemplate = plugin.getConfig().getString("death-messages.death-message-entity-explosion"); break;
                case LIGHTNING: msgTemplate = plugin.getConfig().getString("death-messages.death-message-lightning"); break;
                case SUICIDE: msgTemplate = plugin.getConfig().getString("death-messages.death-message-suicide"); break;
                default: msgTemplate = plugin.getConfig().getString("death-messages.death-message-other"); break;
            }
        }

        // Safety fallback
        if (msgTemplate == null) msgTemplate = "#FF0000 ☠ {player} died";

        // Placeholders & Color
        String formatted = msgTemplate.replace("{player}", victim.getName());
        if (killerName != null) formatted = formatted.replace("{killer}", killerName);
        formatted = colorize(formatted);

        // Broadcast Logic
        boolean near = plugin.getConfig().getBoolean("death-messages.broadcast-death-message-near", false);
        int range = plugin.getConfig().getInt("death-messages.near-range", 10);

        if (near) {
            event.setDeathMessage(null);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getWorld().equals(victim.getWorld()) && p.getLocation().distance(victim.getLocation()) <= range) {
                    p.sendMessage(formatted);
                }
            }
        } else {
            event.setDeathMessage(formatted);
        }

        executeDeathCommands(victim, killerName);
    }

    private String colorize(String message) {
        if (message == null) return "";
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

    private void executeDeathCommands(Player victim, String killerName) {
        List<String> deathCmds = plugin.getConfig().getStringList("death-messages.death-commands");
        for (String cmd : deathCmds) {
            Bukkit.getServer().dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", victim.getName()));
        }
        if (killerName != null) {
            List<String> killCmds = plugin.getConfig().getStringList("death-messages.kill-commands");
            for (String cmd : killCmds) {
                Bukkit.getServer().dispatchCommand(Bukkit.getConsoleSender(), 
                    cmd.replace("{killer}", killerName).replace("{victim}", victim.getName()));
            }
        }
    }

    private String formatMobName(String raw) {
        if (raw == null) return "mob";
        return raw.substring(0, 1).toUpperCase() + raw.substring(1).toLowerCase().replace('_', ' ');
    }
}