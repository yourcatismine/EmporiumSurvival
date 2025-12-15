package com.emporium.survival.commands.premium.milk_plus_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HideNameCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    // Tracks who has the feature turned ON
    private final Map<UUID, Boolean> hiddenPlayers = new ConcurrentHashMap<>();
    
    private final File dataFile;
    private YamlConfiguration data;

    public HideNameCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "hidename.yml");
        loadData();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        if (data != null && data.isConfigurationSection("players")) {
            for (String key : data.getConfigurationSection("players").getKeys(false)) {
                if (data.getBoolean("players." + key + ".hidden", false)) {
                    try {
                        hiddenPlayers.put(UUID.fromString(key), true);
                    } catch (IllegalArgumentException ignored) {}
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.hidename.permission", "emporium.hidename");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.hidename.messages.no-permission", "&cNo permission.")));
            playVillagerNo(p);
            return true;
        }

        UUID id = p.getUniqueId();

        if (hiddenPlayers.containsKey(id)) {
            // --- DISABLE (RESTORE) ---
            hiddenPlayers.remove(id);
            saveEntry(id, false);
            
            // 1. Restore Tablist & Chat
            p.setDisplayName(p.getName());
            p.setPlayerListName(p.getName());
            
            // 2. Restore Overhead Name (Flash Refresh)
            refreshPlayer(p, p.getName());

            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.hidename.messages.disabled", "&aName restored.")));
            playSoundFromConfig(p, plugin.getConfig().getString("settings.hidename.sound-off", "minecraft:block.note_block.bass"));

        } else {
            // --- ENABLE (HIDE) ---
            hiddenPlayers.put(id, true);
            saveEntry(id, true);
            
            String obf = ChatColor.MAGIC + "xyza"; // Fully obfuscated name

            // 1. Set Tablist & Chat
            p.setDisplayName(obf);
            p.setPlayerListName(obf);

            // 2. Set Overhead Name (Flash Refresh)
            refreshPlayer(p, obf);

            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.hidename.messages.enabled", "&aName hidden.")));
            playSoundFromConfig(p, plugin.getConfig().getString("settings.hidename.sound-on", "minecraft:block.note_block.bell"));
        }
        return true;
    }

    // --- CHAT HANDLING ---
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent evt) {
        // Enforce the obfuscated name in chat format
        if (hiddenPlayers.containsKey(evt.getPlayer().getUniqueId())) {
            evt.getPlayer().setDisplayName(ChatColor.MAGIC + "xyza");
        }
    }

    // --- JOIN HANDLING (UPDATED) ---
    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent evt) {
        Player p = evt.getPlayer();

        // 1. IF THE JOINING PLAYER IS HIDDEN (Apply hide to self)
        if (hiddenPlayers.containsKey(p.getUniqueId())) {
            evt.setJoinMessage(null); // Hide join message to be safe
            
            // Wait 5 ticks for login to finish, then apply the visual hack
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                String obf = ChatColor.MAGIC + "xyza";
                p.setDisplayName(obf);
                p.setPlayerListName(obf);
                refreshPlayer(p, obf); // Refreshes for everyone online
            }, 5L);
        }

        // 2. IF OTHERS ARE HIDDEN (Apply existing hides to the new joiner)
        // We wait a bit longer (10 ticks) to ensure the client is ready for packet updates
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            String obf = ChatColor.MAGIC + "xyza";
            
            for (UUID hiddenId : hiddenPlayers.keySet()) {
                Player hiddenPlayer = Bukkit.getPlayer(hiddenId);
                
                // If the hidden player is online and is NOT the person who just joined
                if (hiddenPlayer != null && hiddenPlayer.isOnline() && !hiddenPlayer.getUniqueId().equals(p.getUniqueId())) {
                    // Send the fake name packet ONLY to the new joiner
                    refreshPlayerForObserver(hiddenPlayer, p, obf);
                }
            }
        }, 10L);
    }

    /**
     * THE "FLASH SWAP" METHOD (GLOBAL)
     * Changes name momentarily to send packet, then reverts instantly.
     * Updates ALL players.
     */
    private void refreshPlayer(Player target, String nameToSend) {
        String realName = target.getName();
        
        // 1. HACK: Set profile to FAKE name
        boolean success = setGameProfileName(target, nameToSend);
        
        if (success) {
            // 2. SEND PACKETS: Hide and Show player to update clients
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.equals(target)) continue;
                online.hidePlayer(plugin, target);
                online.showPlayer(plugin, target);
            }
            
            // 3. SAFETY: Revert profile to REAL name after a short delay
            // Give the server a tick or two to flush the packets so clients receive
            // the fake name before we restore the real profile.
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> setGameProfileName(target, realName), 2L);
        }
    }

    /**
     * THE "FLASH SWAP" METHOD (TARGETED)
     * Changes name momentarily to send packet, then reverts instantly.
     * Updates ONLY the observer.
     */
    private void refreshPlayerForObserver(Player target, Player observer, String nameToSend) {
        String realName = target.getName();

        // 1. HACK: Set profile to FAKE name
        boolean success = setGameProfileName(target, nameToSend);

        if (success) {
            // 2. SEND PACKETS: Hide and Show player only to the specific observer
            observer.hidePlayer(plugin, target);
            observer.showPlayer(plugin, target);

            // 3. SAFETY: Revert profile to REAL name after a short delay
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> setGameProfileName(target, realName), 2L);
        }
    }

    private boolean setGameProfileName(Player p, String newName) {
        try {
            Method getHandle = p.getClass().getMethod("getHandle");
            Object entityPlayer = getHandle.invoke(p);

            Object gameProfile = null;
            try {
                Method getGP = entityPlayer.getClass().getMethod("getGameProfile");
                gameProfile = getGP.invoke(entityPlayer);
            } catch (NoSuchMethodException e) {
                for (Method m : entityPlayer.getClass().getMethods()) {
                    if (m.getReturnType().getSimpleName().equals("GameProfile") && m.getParameterCount() == 0) {
                        gameProfile = m.invoke(entityPlayer);
                        break;
                    }
                }
            }

            if (gameProfile == null) return false;

            Field nameField = gameProfile.getClass().getDeclaredField("name");
            nameField.setAccessible(true);
            nameField.set(gameProfile, newName);
            
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private void saveEntry(UUID id, boolean hidden) {
        if (data == null) loadData();
        if (hidden) {
            data.set("players." + id.toString() + ".hidden", true);
        } else {
            data.set("players." + id.toString(), null);
        }
        saveFile();
    }

    private void loadData() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            if (!dataFile.exists()) dataFile.createNewFile();
            data = YamlConfiguration.loadConfiguration(dataFile);
        } catch (Throwable t) {
            data = new YamlConfiguration();
        }
    }

    private void saveFile() {
        try {
            if (data == null) data = new YamlConfiguration();
            data.save(dataFile);
        } catch (Throwable ignored) {}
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
        try { p.playSound(p.getLocation(), Sound.valueOf("ENTITY_VILLAGER_NO"), 1.0f, 1.0f); } catch (IllegalArgumentException e) { try { p.playSound(p.getLocation(), Sound.valueOf("VILLAGER_NO"), 1.0f, 1.0f); } catch (IllegalArgumentException ignored) {} }
    }
}