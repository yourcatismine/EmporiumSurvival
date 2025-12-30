package com.emporium.survival.manager;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class UserSettings {
    private static final Map<UUID, Boolean> hideChat = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> hideTab = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> privateMessagesDisabled = new ConcurrentHashMap<>();

    public static boolean isHideChat(UUID id) {
        return id != null && hideChat.containsKey(id);
    }

    public static void setHideChat(UUID id, boolean hide) {
        if (id == null) return;
        if (hide) hideChat.put(id, true);
        else hideChat.remove(id);
    }

    public static boolean isHideTab(UUID id) {
        return id != null && hideTab.containsKey(id);
    }

    public static void setHideTab(UUID id, boolean hide) {
        if (id == null) return;
        if (hide) hideTab.put(id, true);
        else hideTab.remove(id);
    }

    public static Map<UUID, Boolean> getHideTabMap() {
        return hideTab;
    }

    public static Map<UUID, Boolean> getHideMap() {
        return hideChat;
    }

    public static boolean isPrivateMessagesDisabled(UUID id) {
        return id != null && privateMessagesDisabled.containsKey(id);
    }

    public static void setPrivateMessagesDisabled(UUID id, boolean disabled) {
        if (id == null) return;
        if (disabled) privateMessagesDisabled.put(id, true);
        else privateMessagesDisabled.remove(id);
    }

    public static Map<UUID, Boolean> getPrivateMessagesMap() {
        return privateMessagesDisabled;
    }
}
