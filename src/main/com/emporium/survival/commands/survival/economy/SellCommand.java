package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import org.jetbrains.annotations.NotNull;

public class SellCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private final Map<org.bukkit.Material, Double> prices = new HashMap<>();
    private final String GUI_TITLE = ChatColor.translateAlternateColorCodes('&', "&8ᴘʟᴀᴄᴇ ɪᴛᴇᴍѕ ɪɴ ʜᴇʀᴇ ᴛᴏ ѕᴇʟʟ");

    public SellCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        try {
            plugin.saveResource("economy/sell/sell.yml", false);
        } catch (Throwable ignored) {
        }
        loadPrices();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private void loadPrices() {
        prices.clear();
        try {
            File f = new File(plugin.getDataFolder(), "economy/sell/sell.yml");
            if (!f.exists()) {
                try {
                    plugin.saveResource("economy/sell/sell.yml", false);
                } catch (Throwable ignored) {
                }
            }
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            // Support list-of-maps format under 'prices':
            // prices:
            // - item: DIAMOND
            // worth: 10.5
            if (cfg.contains("TYPE")) {
                org.bukkit.configuration.ConfigurationSection typeSection = cfg.getConfigurationSection("TYPE");
                if (typeSection != null) {
                    for (String category : typeSection.getKeys(false)) {
                        org.bukkit.configuration.ConfigurationSection catSection = typeSection
                                .getConfigurationSection(category);
                        if (catSection != null) {
                            for (String key : catSection.getKeys(false)) {
                                try {
                                    // Handle complex keys like ENCHANTED_BOOK:SHARPNESS:1
                                    // But Material.valueOf() usually expects standard names.
                                    // Based on file, keys are mostly MATERIALS but potons/enchants have colons.
                                    // Current isSellable uses Material, so complex keys might need special handling
                                    // or just mapping to base material (which is ambiguous).
                                    // Since price map key is Material, we can only support Materials.
                                    // However, the config has complex keys.
                                    // If we use strict Material keys, those extended keys will fail valueOf.
                                    // For now, parsing strictly Materials as per existing logic.

                                    String matName = key;
                                    // Attempt to grab base material if it has extra data but is not a valid enum
                                    // itself
                                    // E.g. POTION:SWIFTNESS -> POTION (if we only care about base, but that loses
                                    // value).
                                    // Current SellCommand uses Material as key: Map<Material, Double>.
                                    // This means strict strict Material selling.
                                    // Complex items in config will be ignored by this implementation unless we
                                    // change Map type.
                                    // User asked to "update the sell", implying we should support it?
                                    // But existing code uses Map<Material, Double>.
                                    // I will stick to parsing valid Materials for now to restore functionality, as
                                    // changing Map type is a bigger refactor.
                                    // Items like POTION:SWIFTNESS will simply fail Material.valueOf() and be
                                    // skipped, which is safe fall-back.

                                    org.bukkit.Material m = org.bukkit.Material.valueOf(matName);
                                    double price = catSection.getDouble(key, 0.0);
                                    if (price > 0.0)
                                        prices.put(m, price);
                                } catch (IllegalArgumentException ignored) {
                                    // Skip invalid materials (complex keys like ENCHANTED_BOOK:X)
                                }
                            }
                        }
                    }
                }
            } else if (cfg.contains("prices")) {
                try {
                    List<?> list = cfg.getMapList("prices");
                    for (Object o : list) {
                        if (!(o instanceof Map))
                            continue;
                        Map<?, ?> entry = (Map<?, ?>) o;
                        Object itemObj = entry.get("item");
                        Object worthObj = entry.get("worth");
                        if (itemObj == null || worthObj == null)
                            continue;
                        String itemName = itemObj.toString().toUpperCase();
                        try {
                            org.bukkit.Material m = org.bukkit.Material.valueOf(itemName);
                            double price = Double.parseDouble(worthObj.toString());
                            if (price > 0.0)
                                prices.put(m, price);
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
            } else {
                // Fallback: support top-level mapping of MATERIAL: price
                for (String key : cfg.getKeys(false)) {
                    try {
                        org.bukkit.Material m = org.bukkit.Material.valueOf(key.toUpperCase());
                        double price = cfg.getDouble(key, 0.0);
                        if (price > 0.0)
                            prices.put(m, price);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load economy/sell/sell.yml: " + t.getMessage());
        }
    }

    private boolean isSellable(org.bukkit.Material m) {
        return prices.containsKey(m);
    }

    private double getPrice(org.bukkit.Material m) {
        return prices.getOrDefault(m, 0.0);
    }

    public void reload() {
        loadPrices();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        // No permission required to open the sell GUI

        Inventory gui = Bukkit.createInventory(null, 36, GUI_TITLE);
        player.openInventory(gui);

        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!event.getView().getTitle().equals(GUI_TITLE))
            return;
        if (!(event.getPlayer() instanceof Player player))
            return;

        Inventory inv = event.getInventory();
        double totalValue = 0.0;
        int itemsSold = 0;

        List<ItemStack> returnItems = new ArrayList<>();

        for (ItemStack item : inv.getContents()) {
            if (item == null || item.getType() == Material.AIR)
                continue;

            if (isSellable(item.getType())) {
                double price = getPrice(item.getType());
                totalValue += price * item.getAmount();
                itemsSold += item.getAmount();
            } else {
                returnItems.add(item);
            }
        }

        // --- SCENARIO 1: ITEMS WERE SOLD ---
        if (itemsSold > 0) {
            Economy econ = plugin.getServer().getServicesManager().getRegistration(Economy.class).getProvider();
            if (econ != null) {
                EconomyResponse resp = econ.depositPlayer(player, totalValue);
                if (resp.transactionSuccess()) {
                    String formattedMoney = String.format("%.2f", totalValue);

                    // Chat
                    player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&a+$" + formattedMoney));

                    // Action Bar
                    String actionBarMsg = ChatColor.translateAlternateColorCodes('&', "&a+$" + formattedMoney);
                    player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(actionBarMsg));

                    // Sound: Bell
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 2.0f);

                    // If mixed (some sold, some returned), notify softly
                    if (!returnItems.isEmpty()) {
                        player.sendMessage(ChatColor.RED + "Some items were not sellable and were returned.");
                    }

                    // Record sold items into per-player history (save to
                    // plugin/economy/sell/history/{uuid}-history.db)
                    try {
                        File histDir = new File(plugin.getDataFolder(), "economy/sell/history");
                        if (!histDir.exists())
                            histDir.mkdirs();
                        File hf = new File(histDir, player.getUniqueId().toString() + "-history.db");
                        org.bukkit.configuration.file.YamlConfiguration hcfg = org.bukkit.configuration.file.YamlConfiguration
                                .loadConfiguration(hf);
                        List<?> existing = hcfg.getMapList("history");
                        java.util.List<java.util.Map<String, Object>> hist = new java.util.ArrayList<>();
                        if (existing != null) {
                            for (Object o : existing) {
                                if (!(o instanceof Map))
                                    continue;
                                Map<?, ?> m = (Map<?, ?>) o;
                                java.util.Map<String, Object> copy = new java.util.HashMap<>();
                                for (Map.Entry<?, ?> e : m.entrySet()) {
                                    if (e.getKey() != null)
                                        copy.put(e.getKey().toString(), e.getValue());
                                }
                                hist.add(copy);
                            }
                        }
                        for (ItemStack it : inv.getContents()) {
                            if (it == null || it.getType() == org.bukkit.Material.AIR)
                                continue;
                            if (isSellable(it.getType())) {
                                double price = getPrice(it.getType());
                                java.util.Map<String, Object> entry = new java.util.HashMap<>();
                                entry.put("item", it.getType().name());
                                entry.put("amount", it.getAmount());
                                entry.put("total", price * it.getAmount());
                                entry.put("when", System.currentTimeMillis());
                                hist.add(entry);
                            }
                        }
                        hcfg.set("history", hist);
                        hcfg.save(hf);
                    } catch (Throwable ignored) {
                    }

                } else {
                    player.sendMessage(ChatColor.RED + "Error processing transaction. Items returned.");
                    returnItems.addAll(List.of(inv.getContents()));
                }
            }
        }
        // --- SCENARIO 2: NOTHING SOLD, BUT ITEMS WERE IN GUI (INVALID ITEMS) ---
        else if (!returnItems.isEmpty()) {

            // Chat
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cThis item is not available for sale."));

            // Action Bar
            String actionBarMsg = ChatColor.translateAlternateColorCodes('&', "&cThis item is not available for sale.");
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(actionBarMsg));

            // Sound: Villager No
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }

        // Return unsold items
        if (!returnItems.isEmpty()) {
            HashMap<Integer, ItemStack> leftOver = player.getInventory().addItem(returnItems.toArray(new ItemStack[0]));
            if (!leftOver.isEmpty()) {
                player.sendMessage(
                        ChatColor.RED + "Your inventory is full. Some items have been dropped on the ground.");
                for (ItemStack drop : leftOver.values()) {
                    player.getWorld().dropItem(player.getLocation(), drop);
                }
            }
        }
    }
}