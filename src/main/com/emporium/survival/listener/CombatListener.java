package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
// BukkitRunnable import removed
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class CombatListener implements Listener {

    private final EmporiumSurvival plugin;
    private final Set<UUID> inCombat = Collections.synchronizedSet(new HashSet<>());
    private final Map<UUID, Integer> remaining = Collections.synchronizedMap(new HashMap<>());
    private final Map<UUID, CombatTask> tasks = Collections.synchronizedMap(new HashMap<>());

    public CombatListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    public boolean isInCombat(UUID id) {
        try {
            return id != null && inCombat.contains(id);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private File killedFlagFolder() {
        File f = new File(plugin.getDataFolder(), "combat_killed");
        if (!f.exists())
            f.mkdirs();
        return f;
    }

    private void markKilled(UUID id) {
        try {
            File f = new File(killedFlagFolder(), id.toString() + ".flag");
            try {
                f.createNewFile();
            } catch (IOException ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean wasKilled(UUID id) {
        try {
            File f = new File(killedFlagFolder(), id.toString() + ".flag");
            return f.exists();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void clearKilled(UUID id) {
        try {
            File f = new File(killedFlagFolder(), id.toString() + ".flag");
            if (f.exists())
                f.delete();
        } catch (Throwable ignored) {
        }
    }

    private void startCombatFor(Player p, int seconds, String tickSound, String endSound) {
        try {
            UUID id = p.getUniqueId();
            // reset remaining timer (always update map)
            remaining.put(id, seconds);

            // Check if task exists and is alive
            CombatTask existing = (CombatTask) tasks.get(id);
            if (existing != null && !existing.isCancelled()) {
                existing.reset(seconds);
                inCombat.add(id); // Ensure set
                return;
            }

            // Start new task
            inCombat.add(id);
            disableFlight(p);

            CombatTask task = new CombatTask(p, seconds, tickSound, endSound);
            tasks.put(id, task);
            task.setTask(plugin.getSchedulerAdapter().runTaskTimer(task, 0L, 20L)); // Run every second
        } catch (Throwable ignored) {
        }
    }

    private void disableFlight(Player p) {
        try {
            if (p.getAllowFlight() && p.getGameMode() != GameMode.CREATIVE
                    && p.getGameMode() != GameMode.SPECTATOR) {
                p.setAllowFlight(false);
                p.setFlying(false);
                p.setFallDistance(0f);
                p.sendMessage(ChatColor.RED + "Fly disabled while in combat.");
            }
        } catch (Throwable ignored) {
        }
    }

    private class CombatTask implements Runnable {
        private final Player p;
        private int sec;
        private final String tickSound; // Unused in original logic but kept for params
        private final String endSound; // Unused in original logic but kept for params

        // Caching config strings to avoid lookup per tick
        private final String msgTemplate;
        private org.bukkit.scheduler.BukkitTask self;

        CombatTask(Player p, int seconds, String tickSound, String endSound) {
            this.p = p;
            this.sec = seconds;
            this.tickSound = tickSound;
            this.endSound = endSound;
            this.msgTemplate = plugin.getCombatConfig().getString("combat.actionbar", "&aCombat &7{TIME}s");
        }

        public void reset(int seconds) {
            this.sec = seconds;
        }

        public void setTask(org.bukkit.scheduler.BukkitTask task) {
            this.self = task;
        }

        public boolean isCancelled() {
            return self != null && self.isCancelled();
        }

        public void cancel() {
            if (self != null)
                self.cancel();
        }

        @Override
        public void run() {
            try {
                if (sec <= 0) {
                    // end
                    UUID id = p.getUniqueId();
                    inCombat.remove(id);
                    remaining.remove(id);
                    tasks.remove(id);
                    try {
                        p.playSound(p.getLocation(), endSound, 1.0f, 1.0f);
                    } catch (Throwable ex) {
                    }
                    this.cancel();
                    return;
                }

                String msg = org.bukkit.ChatColor.translateAlternateColorCodes('&', msgTemplate).replace("{TIME}",
                        String.valueOf(sec));
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
                } catch (Throwable ignored) {
                }

                // tick sound
                try {
                    p.playSound(p.getLocation(), tickSound, 0.8f, 1.0f);
                } catch (Throwable ex) {
                }

                sec--;
            } catch (Throwable ignored) {
                this.cancel();
            }
        }
    }

    private void startCombat(Player a, Player b) {
        try {
            FileConfiguration cfg = plugin.getCombatConfig();
            if (!cfg.getBoolean("combat.enabled", true))
                return;
            int seconds = Math.max(1, cfg.getInt("combat.durationSeconds", 10));
            String tickSound = cfg.getString("combat.tickSound", "minecraft:block.tripwire.click_on");
            String endSound = cfg.getString("combat.endSound", "minecraft:block.note_block_xylophone");
            startCombatFor(a, seconds, tickSound, endSound);
            startCombatFor(b, seconds, tickSound, endSound);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent e) {
        try {
            if (!(e.getEntity() instanceof Player))
                return;
            if (!(e.getDamager() instanceof Player))
                return;
            Player victim = (Player) e.getEntity();
            Player damager = (Player) e.getDamager();
            if (victim.getUniqueId().equals(damager.getUniqueId()))
                return;
            // If the attack did no damage (other plugin/region cancelled damage but didn't
            // cancel the event), don't start combat
            try {
                if (e.getDamage() <= 0.0 || e.getFinalDamage() <= 0.0)
                    return;
            } catch (Throwable ignored) {
            }
            // If PvP is disabled in this world, don't start combat
            try {
                if (!victim.getWorld().getPVP())
                    return;
            } catch (Throwable ignored) {
            }
            startCombat(damager, victim);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        try {
            Player p = e.getPlayer();
            if (!inCombat.contains(p.getUniqueId()))
                return;
            FileConfiguration cfg = plugin.getCombatConfig();
            List<String> blocked = cfg.getStringList("combat.blocked-commands");
            if (blocked == null || blocked.isEmpty())
                return;
            String msg = e.getMessage();
            String root = msg.split(" ")[0].toLowerCase();
            for (String b : blocked) {
                if (b == null)
                    continue;
                b = b.toLowerCase();
                if (root.equals(b) || root.startsWith(b)) {
                    e.setCancelled(true);
                    try {
                        p.sendMessage(org.bukkit.ChatColor.RED + "You cannot use that command while in combat.");
                    } catch (Throwable ignored) {
                    }
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        try {
            Player p = e.getPlayer();
            UUID id = p.getUniqueId();
            if (inCombat.contains(id)) {
                // kill and mark
                try {
                    p.setHealth(0.0);
                } catch (Throwable ignored) {
                }
                markKilled(id);
                // cleanup
                inCombat.remove(id);
                CombatTask t = tasks.remove(id);
                if (t != null)
                    t.cancel();
                remaining.remove(id);
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        try {
            Player p = e.getEntity();
            UUID id = p.getUniqueId();
            if (inCombat.contains(id)) {
                inCombat.remove(id);
                CombatTask t = tasks.remove(id);
                if (t != null)
                    t.cancel();
                remaining.remove(id);
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(""));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        try {
            Player p = e.getPlayer();
            UUID id = p.getUniqueId();
            if (inCombat.contains(id)) {
                inCombat.remove(id);
            }
            CombatTask t = tasks.remove(id);
            if (t != null)
                t.cancel();
            remaining.remove(id);
            try {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(""));
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        try {
            Player p = e.getPlayer();
            UUID id = p.getUniqueId();
            if (wasKilled(id)) {
                // show title + sound
                String title = org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        plugin.getCombatConfig().getString("combat.logged.title", "&fᴄᴏᴍʙᴀᴛ ʟᴏɢɢᴇᴅ"));
                String subtitle = org.bukkit.ChatColor.translateAlternateColorCodes('&', plugin.getCombatConfig()
                        .getString("combat.logged.subtitle", "&aYou were killed for combat logging."));
                String sound = plugin.getCombatConfig().getString("combat.logged.sound",
                        "minecraft:entity.elder_guardian.curse");
                try {
                    p.sendTitle(title, subtitle, 10, 70, 20);
                } catch (Throwable ignored) {
                }
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 1.0f, 1.0f);
                } catch (Throwable ex) {
                    /* ignore */ }
                clearKilled(id);
            }
        } catch (Throwable ignored) {
        }
    }
}
