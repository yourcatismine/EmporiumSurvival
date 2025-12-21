package com.emporium.survival.events;

import com.lunarclient.apollo.Apollo;
import com.lunarclient.apollo.module.richpresence.RichPresenceModule;
import com.lunarclient.apollo.module.richpresence.ServerRichPresence;
import org.bukkit.entity.Player;
import java.util.Optional;

public class ClientStatusHandler {

    public void setStatus(Player player, String state, String details) {
        handleLunar(player, state, details);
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