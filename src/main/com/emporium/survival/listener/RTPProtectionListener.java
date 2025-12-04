package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.UUID;

public class RTPProtectionListener implements Listener {
    private final EmporiumSurvival plugin;

    public RTPProtectionListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;

        Player player = (Player) event.getEntity();
        UUID id = player.getUniqueId();
        if (plugin.isPlayerProtectedForRtp(id)) {
            // Cancel fall damage; do NOT immediately remove protection here
            // (we let the command's landing task clear protection so we can
            // also remove slow-falling there). But to be safe, remove the
            // potion effect now and cancel damage.
            event.setCancelled(true);
            player.removePotionEffect(PotionEffectType.SLOW_FALLING);
        }
    }
}
