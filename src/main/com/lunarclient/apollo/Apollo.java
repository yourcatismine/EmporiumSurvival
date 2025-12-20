package com.lunarclient.apollo;

import java.util.UUID;

public class Apollo {
    public static PlayerManager getPlayerManager() {
        return new PlayerManager();
    }

    public static ModuleManager getModuleManager() {
        return new ModuleManager();
    }

    // Minimal player manager stub
    public static class PlayerManager {
        public boolean hasSupport(UUID uuid) {
            return false;
        }
    }

    // Minimal module manager stub
    public static class ModuleManager {
        @SuppressWarnings("unchecked")
        public <T> java.util.Optional<T> getModule(Class<T> cls) {
            return java.util.Optional.empty();
        }
    }
}
