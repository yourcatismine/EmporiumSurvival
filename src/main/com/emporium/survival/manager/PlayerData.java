package com.emporium.survival.manager;

import java.util.UUID;

public class PlayerData {
    private final UUID uuid;
    private String name;
    private long countdownSeconds;
    private java.util.Map<String, Integer> keys;

    public PlayerData(UUID uuid, String name, long countdownSeconds, int keys) {
        this.uuid = uuid;
        this.name = (name == null) ? "" : name;
        this.countdownSeconds = Math.max(0, countdownSeconds);
        this.keys = new java.util.concurrent.ConcurrentHashMap<>();
        if (keys > 0)
            this.keys.put("Default", keys);
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getCountdownSeconds() {
        return countdownSeconds;
    }

    public void setCountdownSeconds(long s) {
        this.countdownSeconds = Math.max(0, s);
    }

    public int getKeys(String keyName) {
        return this.keys.getOrDefault(keyName, 0);
    }

    public java.util.Map<String, Integer> getAllKeys() {
        return this.keys;
    }

    public void setKeys(String keyName, int k) {
        this.keys.put(keyName, Math.max(0, k));
    }

    public void addKey(String keyName) {
        this.keys.put(keyName, Math.max(0, getKeys(keyName) + 1));
    }

    public void decrementCountdown() {
        if (this.countdownSeconds > 0)
            this.countdownSeconds--;
    }

    // Stats
    private double shopSpent = 0.0;

    public double getShopSpent() {
        return shopSpent;
    }

    public void setShopSpent(double v) {
        this.shopSpent = Math.max(0, v);
    }

    public void addShopSpent(double v) {
        this.shopSpent += Math.max(0, v);
    }

    // Shards
    private double shards = 0.0;

    public double getShards() {
        return shards;
    }

    public void setShards(double v) {
        this.shards = Math.max(0, v);
    }

    public void addShards(double v) {
        this.shards += Math.max(0, v);
    }
}
