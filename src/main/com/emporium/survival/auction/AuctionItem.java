package com.emporium.survival.auction;

import org.bukkit.inventory.ItemStack;
import java.util.UUID;

public class AuctionItem {
    private final int id; // Unique ID from Database
    private final UUID ownerUUID;
    private final String ownerName;
    private final ItemStack item;
    private final double price;
    private final long postedAt;

    public AuctionItem(int id, UUID ownerUUID, String ownerName, ItemStack item, double price, long postedAt) {
        this.id = id;
        this.ownerUUID = ownerUUID;
        this.ownerName = ownerName;
        this.item = item;
        this.price = price;
        this.postedAt = postedAt;
    }

    public int getId() { return id; }
    public UUID getOwnerUUID() { return ownerUUID; }
    public String getOwnerName() { return ownerName; }
    public ItemStack getItem() { return item; }
    public double getPrice() { return price; }
    public long getPostedAt() { return postedAt; }
}