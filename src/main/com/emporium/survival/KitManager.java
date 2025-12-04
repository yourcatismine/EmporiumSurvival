package com.emporium.survival;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class KitManager {
    private final EmporiumSurvival plugin;
    private FileConfiguration kitCfg;
    private final List<ItemStack> returnKit = new ArrayList<>();

    public KitManager(EmporiumSurvival plugin) {
        this.plugin = plugin;
        File f = new File(plugin.getDataFolder(), "kit.yml");
        if (!f.exists()) {
            plugin.saveResource("kit.yml", false);
        }
        kitCfg = YamlConfiguration.loadConfiguration(f);
        loadKit();
    }

    private void loadKit() {
        returnKit.clear();

        if (kitCfg.isConfigurationSection("chainmails")) {
            String helm = kitCfg.getString("chainmails.helmet", "CHAINMAIL_HELMET");
            String chest = kitCfg.getString("chainmails.chestplate", "CHAINMAIL_CHESTPLATE");
            String legs = kitCfg.getString("chainmails.leggings", "CHAINMAIL_LEGGINGS");
            String boots = kitCfg.getString("chainmails.boots", "CHAINMAIL_BOOTS");
            addIfValid(helm, 1);
            addIfValid(chest, 1);
            addIfValid(legs, 1);
            addIfValid(boots, 1);
        }

        if (kitCfg.isConfigurationSection("stone")) {
            String sword = kitCfg.getString("stone.sword", "STONE_SWORD");
            String axe = kitCfg.getString("stone.axe", "STONE_AXE");
            String pick = kitCfg.getString("stone.pickaxe", "STONE_PICKAXE");
            addIfValid(sword, 1);
            addIfValid(axe, 1);
            addIfValid(pick, 1);
        }

        if (kitCfg.isConfigurationSection("others")) {
            for (String key : kitCfg.getConfigurationSection("others").getKeys(false)) {
                int amount = kitCfg.getInt("others." + key, 1);
                String matName = kitCfg.getString("others." + key + "-material", key.toUpperCase());
                // Backwards-compatible: if value is a number, try to map key name
                Material m = Material.matchMaterial(matName);
                if (m == null) m = Material.matchMaterial(key.toUpperCase());
                if (m != null) returnKit.add(new ItemStack(m, Math.max(1, amount)));
            }
        }
    }

    private void addIfValid(String matName, int amount) {
        if (matName == null) return;
        Material m = Material.matchMaterial(matName);
        if (m != null) {
            returnKit.add(new ItemStack(m, Math.max(1, amount)));
        }
    }

    public List<ItemStack> getReturnKit() {
        return new ArrayList<>(returnKit);
    }

    public void giveReturnKit(Player player) {
        PlayerInventory inv = player.getInventory();

        for (ItemStack is : returnKit) {
            if (is == null) continue;
            ItemStack clone = is.clone();
            Material type = clone.getType();

            // Equip armor into proper slots if possible
            if (type.name().endsWith("_HELMET")) {
                if (inv.getHelmet() == null || inv.getHelmet().getType().isAir()) {
                    inv.setHelmet(clone);
                    continue;
                }
            } else if (type.name().endsWith("_CHESTPLATE")) {
                if (inv.getChestplate() == null || inv.getChestplate().getType().isAir()) {
                    inv.setChestplate(clone);
                    continue;
                }
            } else if (type.name().endsWith("_LEGGINGS")) {
                if (inv.getLeggings() == null || inv.getLeggings().getType().isAir()) {
                    inv.setLeggings(clone);
                    continue;
                }
            } else if (type.name().endsWith("_BOOTS")) {
                if (inv.getBoots() == null || inv.getBoots().getType().isAir()) {
                    inv.setBoots(clone);
                    continue;
                }
            }

            // Default: add to inventory (if armor slot was occupied or not armor)
            inv.addItem(clone);
        }

        player.updateInventory();
    }
}
