package com.lunarclient.apollo.module.richpresence;

public class ServerRichPresence extends RichPresence {
    public static Builder builder() { return new Builder(); }

    public static class Builder extends RichPresence.Builder {
        @Override
        public ServerRichPresence build() { return new ServerRichPresence(); }

        @Override
        public Builder gameName(String name) { super.gameName(name); return this; }

        @Override
        public Builder gameState(String state) { super.gameState(state); return this; }

        @Override
        public Builder details(String details) { super.details(details); return this; }
    }
}
