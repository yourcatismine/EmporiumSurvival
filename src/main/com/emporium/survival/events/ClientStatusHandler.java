package com.emporium.survival.events;

import com.lunarclient.apollo.Apollo;
import com.lunarclient.apollo.module.richpresence.RichPresenceModule;
import com.lunarclient.apollo.module.richpresence.ServerRichPresence;
// The correct class for version 0.0.5 is FeatherServerAPI
import net.digitalingot.feather.server.api.FeatherServerAPI;
import net.digitalingot.feather.server.api.models.DiscordActivity;
import org.bukkit.entity.Player;
import java.util.Optional;

public class ClientStatusHandler {

    public void setStatus(Player player, String state, String details) {
        handleFeather(player, state, details);
        handleLunar(player, state, details);
    }

    private void handleFeather(Player player, String state, String details) {
        // Direct check without reflection
        // If this line is red, make sure you imported 'FeatherServerAPI' correctly
        if (FeatherServerAPI.isFeather(player)) {
            DiscordActivity activity = DiscordActivity.builder()
                .withState(state)
                .withDetails(details)
                .withImage("https://i.imgur.com/Oii3HAK.png")
                .withImageText("The MilkSMP")
                .withStartTimestamp(System.currentTimeMillis())
                .build();

            FeatherServerAPI.getMetaService().updateDiscordActivity(player, activity);
        }
    }

    private void handleLunar(Player player, String state, String details) {
        if (Apollo.getPlayerManager().hasSupport(player.getUniqueId())) {
            Optional<RichPresenceModule> moduleOpt = Apollo.getModuleManager().getModule(RichPresenceModule.class);

            if (moduleOpt.isPresent()) {
                RichPresenceModule module = moduleOpt.get();
                ServerRichPresence presence = ServerRichPresence.builder()
                    .gameName("milksmp") // Must match your GitHub folder name EXACTLY
                    .gameState(state)
                    .details(details)
                    .build();

                module.overrideServerRichPresence(player.getUniqueId(), presence);
            }
        }
    }
}