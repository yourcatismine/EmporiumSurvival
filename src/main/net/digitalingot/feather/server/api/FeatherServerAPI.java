package net.digitalingot.feather.server.api;

import org.bukkit.entity.Player;

public class FeatherServerAPI {
    public static boolean isFeather(Player player) { return false; }

    public static MetaService getMetaService() { return new MetaService(); }

    public static class MetaService {
        public void updateDiscordActivity(Player player, net.digitalingot.feather.server.api.models.DiscordActivity activity) {
            // stub
        }
    }
}
