package com.lunarclient.apollo.module.richpresence;

public class RichPresence {
    public static Builder builder() { return new Builder(); }

    public static class Builder {
        public Builder gameName(String name) { return this; }
        public Builder gameState(String state) { return this; }
        public Builder details(String details) { return this; }
        public RichPresence build() { return new RichPresence(); }
    }
}
