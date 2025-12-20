package net.digitalingot.feather.server.api.models;

public class DiscordActivity {
    public static Builder builder() { return new Builder(); }

    public static class Builder {
        public Builder withState(String state) { return this; }
        public Builder withDetails(String details) { return this; }
        public Builder withImage(String image) { return this; }
        public Builder withImageText(String text) { return this; }
        public Builder withStartTimestamp(long ts) { return this; }
        public DiscordActivity build() { return new DiscordActivity(); }
    }
}
