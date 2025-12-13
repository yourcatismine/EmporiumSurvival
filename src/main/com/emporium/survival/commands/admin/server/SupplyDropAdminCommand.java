package com.emporium.survival.commands.admin.server;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.events.SupplyDrops;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Admin GUI for configuring supply drop loot tiers and saving to supply_drops.db
 */
public class SupplyDropAdminCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private final SupplyDrops supplyDrops;
    private final Map<UUID, String> editingTier = new HashMap<>();

    private static final int MENU_SIZE = 27; // 26 slots requested + 1 for save
    private static final int SAVE_SLOT = 26;
    private static final int BACK_SLOT = 18; // bottom-left
    private static final int[] TIER_SLOTS = {11, 13, 15};
    private static final String[] TIER_KEYS = {"basic", "rare", "pvp"};

    public SupplyDropAdminCommand(EmporiumSurvival plugin, SupplyDrops supplyDrops) {
        this.plugin = plugin;
        this.supplyDrops = supplyDrops;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("emporium.supplydrop.admin")) {
            player.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("admin")) {
            player.sendMessage(color(supplyDrops.getGuiString("admin-gui.usage-message", "&cUsage: /supplydrop admin")));
            return true;
        }
        openMainMenu(player);
        return true;
    }

    private void openMainMenu(Player player) {
        String title = supplyDrops.getGuiString("admin-gui.main-title", "&6Supply Drops Admin");
        Inventory inv = Bukkit.createInventory(new SupplyHolder(MenuType.MAIN, null), MENU_SIZE, color(title));
        ItemStack filler = glass(Material.GRAY_STAINED_GLASS_PANE, "");
        for (int i = 0; i < MENU_SIZE; i++) inv.setItem(i, filler);

        for (int i = 0; i < TIER_SLOTS.length; i++) {
            String tier = TIER_KEYS[i];
            String name = supplyDrops.getGuiString("admin-gui.tiers." + tier + ".name", "&e" + tier.toUpperCase());
            List<String> lore = supplyDrops.getGuiLore("admin-gui.tiers." + tier + ".lore", Arrays.asList("&7Click to edit"));
            ItemStack chest = new ItemStack(Material.CHEST);
            ItemMeta meta = chest.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color(name));
                meta.setLore(color(lore));
                chest.setItemMeta(meta);
            }
            inv.setItem(TIER_SLOTS[i], chest);
        }

        ItemStack save = saveButton();
        inv.setItem(SAVE_SLOT, save);
        player.openInventory(inv);
    }

    private void openTierEditor(Player player, String tierKey) {
        String title = supplyDrops.getGuiString("admin-gui.tier-title", "&eEdit tier: {tier}").replace("{tier}", tierKey);
        Inventory inv = Bukkit.createInventory(new SupplyHolder(MenuType.TIER, tierKey), MENU_SIZE, color(title));

        List<ItemStack> saved = supplyDrops.getTierItemsFromDb(tierKey);
        int idx = 0;
        for (ItemStack item : saved) {
            while (idx == SAVE_SLOT) idx++; // skip save slot
            if (idx >= MENU_SIZE) break;
            inv.setItem(idx++, item);
        }
        inv.setItem(BACK_SLOT, backButton());
        inv.setItem(SAVE_SLOT, saveButton());
        editingTier.put(player.getUniqueId(), tierKey);
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory inv = event.getInventory();
        if (!(inv.getHolder() instanceof SupplyHolder holder)) return;

        if (holder.type == MenuType.MAIN) {
            event.setCancelled(true);
            int slot = event.getRawSlot();
            for (int i = 0; i < TIER_SLOTS.length; i++) {
                if (slot == TIER_SLOTS[i]) {
                    openTierEditor((Player) event.getWhoClicked(), TIER_KEYS[i]);
                    return;
                }
            }
            if (slot == SAVE_SLOT) {
                ((Player) event.getWhoClicked()).sendMessage(color("&aNo changes to save here."));
            }
            return;
        }

        if (holder.type == MenuType.TIER) {
            int slot = event.getRawSlot();
            if (slot == BACK_SLOT) {
                event.setCancelled(true);
                openMainMenu((Player) event.getWhoClicked());
                return;
            }
            if (slot == SAVE_SLOT) {
                event.setCancelled(true);
                String tier = holder.tier;
                if (tier == null) return;
                List<ItemStack> items = new ArrayList<>();
                for (int i = 0; i < MENU_SIZE; i++) {
                    if (i == SAVE_SLOT) continue;
                    if (i == BACK_SLOT) continue;
                    ItemStack stack = inv.getItem(i);
                    if (stack == null || stack.getType() == Material.AIR) continue;
                    items.add(stack);
                }
                supplyDrops.saveTierItemsToDb(tier, items);
                String msg = supplyDrops.getGuiString("admin-gui.save-message", "&aSaved loot for tier: {tier}").replace("{tier}", tier);
                ((Player) event.getWhoClicked()).sendMessage(color(msg));
                return;
            }
            // allow normal editing
        }
    }

    private ItemStack saveButton() {
        ItemStack btn = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        ItemMeta meta = btn.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(supplyDrops.getGuiString("admin-gui.save.name", "&aSave")));
            meta.setLore(color(supplyDrops.getGuiLore("admin-gui.save.lore", Arrays.asList("&7Click to save"))));
            btn.setItemMeta(meta);
        }
        return btn;
    }

    private ItemStack glass(Material mat, String name) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack backButton() {
        ItemStack btn = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta meta = btn.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(supplyDrops.getGuiString("admin-gui.back.name", "&cBack")));
            meta.setLore(color(supplyDrops.getGuiLore("admin-gui.back.lore", Arrays.asList("&7Return"))));
            btn.setItemMeta(meta);
        }
        return btn;
    }

    private String color(String input) {
        if (input == null) return "";
        return ChatColor.translateAlternateColorCodes('&', input);
    }

    private List<String> color(List<String> lines) {
        List<String> out = new ArrayList<>();
        for (String s : lines) out.add(color(s));
        return out;
    }

    private enum MenuType { MAIN, TIER }

    private static class SupplyHolder implements InventoryHolder {
        final MenuType type;
        final String tier;
        SupplyHolder(MenuType type, String tier) {
            this.type = type;
            this.tier = tier;
        }
        @Override
        public Inventory getInventory() { return null; }
    }
}
