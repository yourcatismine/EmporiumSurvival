package com.emporium.survival.commands.premium.milk_plus_rank;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class flyCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    // Physics tracking maps
    private final Map<UUID, Double> lastY = new HashMap<>();
    private final Map<UUID, Double> fallPeakY = new HashMap<>();
    // Temporary immunity map: until this timestamp (ms) the player won't take fall damage
    private final Map<UUID, Long> damageImmunityUntil = new HashMap<>();
    // Default immunity duration (ms) after toggling fly
    private final long defaultImmunityMillis;
    // Only track players who have flight enabled to avoid iterating all online players
    private final Set<UUID> trackedPlayers = new HashSet<>();

    public flyCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.defaultImmunityMillis = plugin.getConfig().getInt("settings.fly.immunity-seconds", 3) * 1000L;
        // Pre-populate tracked players for any already-online players with flight allowed
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR && p.getAllowFlight()) {
                trackedPlayers.add(p.getUniqueId());
            }
        }
        startPhysicsTask();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.fly.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;

        // 1. Check Permissions
        String perm = plugin.getConfig().getString("settings.fly.permission", "emporium.fly");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.fly.messages.no-permission", "&fBuy <#FF4200>ᴍɪʟᴋ+&f in /store for fly access")));
            playVillagerNo(p);
            return true;
        }

        // 2. Check Ignored Worlds
        List<String> ignoredWorlds = plugin.getConfig().getStringList("settings.fly.ignored-worlds");
        if (ignoredWorlds.contains(p.getWorld().getName())) {
            // You can customize this message or add it to config if you want
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cYou cannot use /fly in this world."));
            playVillagerNo(p);
            return true;
        }

        // 3. Toggle Flight
        boolean newState = !p.getAllowFlight();
        p.setAllowFlight(newState);

        // Zero Bukkit fall distance immediately and reset physics state
        p.setFallDistance(0f);
        resetPlayerState(p);

        // Grant a short immunity window after toggling fly to avoid instant death
        long until = System.currentTimeMillis() + defaultImmunityMillis;
        damageImmunityUntil.put(p.getUniqueId(), until);

        // Track/untrack this player for physics updates
        if (newState) trackedPlayers.add(p.getUniqueId()); else trackedPlayers.remove(p.getUniqueId());

        if (!newState) {
            p.setFlying(false);
        }

        // 4. Send Chat Messages
        String onMsg = plugin.getConfig().getString("settings.fly.message-on", "&aFly enabled.");
        String offMsg = plugin.getConfig().getString("settings.fly.message-off", "&cFly disabled.");
        String msg = newState ? onMsg : offMsg;
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));

        // 5. Send Actionbar (Only when enabling fly)
        if (newState) {
            String actionBarMsg = plugin.getConfig().getString("settings.fly.actionbar", "&c&lWARNING: &fYou will take fall damage if you land!");
            if (!actionBarMsg.isEmpty()) {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.translateAlternateColorCodes('&', actionBarMsg)));
            }
        }

        // 6. Play Sound
        String soundKey = plugin.getConfig().getString(newState ? "settings.fly.sound-on" : "settings.fly.sound-off", "minecraft:block.note_block.bell");
        playSoundFromConfig(p, soundKey);

        return true;
    }

    private void resetPlayerState(Player p) {
        if (p == null) return;
        resetPlayerState(p.getUniqueId());
    }

    private void resetPlayerState(UUID id) {
        if (id == null) return;
        lastY.remove(id);
        fallPeakY.remove(id);
        damageImmunityUntil.remove(id);
    }

    private void startPhysicsTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                // Iterate only tracked players (those with flight enabled) and run every 2 ticks
                if (trackedPlayers.isEmpty()) return;
                // Use iterator to allow safe removals
                for (UUID id : trackedPlayers.toArray(new UUID[0])) {
                    Player p = plugin.getServer().getPlayer(id);
                    if (p == null || !p.isOnline() || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || !p.getAllowFlight()) {
                        // No longer relevant: remove tracking and clear any stored state for this UUID
                        trackedPlayers.remove(id);
                        resetPlayerState(id);
                        continue;
                    }

                    Location loc = p.getLocation();
                    double currentY = loc.getY();

                    // If player has a temporary immunity window, skip damage calculations
                    long now = System.currentTimeMillis();
                    Long until = damageImmunityUntil.get(id);
                    if (until != null && now < until) {
                        fallPeakY.put(id, currentY);
                        lastY.put(id, currentY);
                        continue;
                    }

                    // If flying -> Safe, keep updating peak to current
                    if (p.isFlying()) {
                        fallPeakY.put(id, currentY);
                        lastY.put(id, currentY);
                        continue;
                    }

                    // Physics Calc
                    double previousY = lastY.getOrDefault(id, currentY);
                    // Rely on isOnGround() primarily to avoid expensive block lookups
                    boolean isGrounded = p.isOnGround();

                    if (isGrounded) {
                        // Landing logic
                        if (previousY > currentY) {
                            double peak = fallPeakY.getOrDefault(id, previousY);
                            double fallDistance = peak - currentY;

                            if (fallDistance > 3.0) {
                                p.damage(fallDistance - 3.0);
                            }
                        }
                        fallPeakY.put(id, currentY);
                    } else {
                        // Air logic
                        double currentPeak = fallPeakY.getOrDefault(id, currentY);
                        if (currentY > currentPeak) {
                            fallPeakY.put(id, currentY);
                        }
                    }
                    lastY.put(id, currentY);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

    private void playVillagerNo(Player p) {
        if (p == null) return;
        try {
            p.playSound(p.getLocation(), Sound.valueOf("ENTITY_VILLAGER_NO"), 1.0f, 1.0f);
        } catch (IllegalArgumentException e) {
            try {
                p.playSound(p.getLocation(), Sound.valueOf("VILLAGER_NO"), 1.0f, 1.0f);
            } catch (IllegalArgumentException ignored) {}
        }
    }
}