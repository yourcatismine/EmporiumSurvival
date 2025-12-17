package com.emporium.survival.manager;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class UserSettings {
    private static final Map<UUID, Boolean> hideChat = new ConcurrentHashMap<>();

    public static boolean isHideChat(UUID id) {
        return id != null && hideChat.containsKey(id);
    }

    public static void setHideChat(UUID id, boolean hide) {
        if (id == null) return;
        if (hide) hideChat.put(id, true);
        else hideChat.remove(id);
    }

    public static Map<UUID, Boolean> getHideMap() {
        return hideChat;
    }
}
