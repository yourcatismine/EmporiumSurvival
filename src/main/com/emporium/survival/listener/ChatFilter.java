package com.emporium.survival.listener;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.emporium.survival.manager.IgnoreManager;

public class ChatFilter implements Listener {

    // Settings
    private static final long COOLDOWN_TIME = 2000; // 2000ms = 2 Seconds

    // Data Storage
    private final Map<UUID, Long> chatCooldowns = new HashMap<>();
    private final Map<UUID, String> lastMessages = new HashMap<>();

    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOW)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();

        // Remove recipients who have ignored this sender so they don't see the message
        try {
            java.util.Iterator<org.bukkit.entity.Player> it = event.getRecipients().iterator();
            while (it.hasNext()) {
                org.bukkit.entity.Player rec = it.next();
                try {
                    if (IgnoreManager.isIgnored(rec.getUniqueId(), player.getUniqueId())) {
                        it.remove();
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        // 1. Bypass Check (OPs or Admins can spam)
        if (player.hasPermission("emporium.chat.bypass")) {
            return;
        }

        UUID uuid = player.getUniqueId();
        long currentTime = System.currentTimeMillis();
        String message = event.getMessage();

        // 2. Anti-Spam (Cooldown) Check
        if (chatCooldowns.containsKey(uuid)) {
            long lastChatTime = chatCooldowns.get(uuid);
            long timeDiff = currentTime - lastChatTime;

            if (timeDiff < COOLDOWN_TIME) {
                event.setCancelled(true);
                
                // Calculate remaining seconds (e.g., 1.5s rounds up to 2s, 0.5s rounds to 1s)
                long remainingMillis = COOLDOWN_TIME - timeDiff;
                long secondsLeft = (remainingMillis / 1000) + 1; 

                player.sendMessage(ChatColor.RED + "Please wait " + secondsLeft + " second" + (secondsLeft != 1 ? "s" : "") + " before your next message.");
                return;
            }
        }

        // 3. Anti-Repeat Check
        if (lastMessages.containsKey(uuid)) {
            String lastMessage = lastMessages.get(uuid);
            
            // Check if messages are identical (ignoring case)
            if (lastMessage.equalsIgnoreCase(message)) {
                event.setCancelled(true);
                player.sendMessage(ChatColor.RED + "Please do not repeat the same (or similar) message.");
                return;
            }
        }

        // 4. Update Data (If chat was successful)
        chatCooldowns.put(uuid, currentTime);
        lastMessages.put(uuid, message);
    }

    // Cleanup when player leaves to save memory
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        chatCooldowns.remove(uuid);
        lastMessages.remove(uuid);
    }
}