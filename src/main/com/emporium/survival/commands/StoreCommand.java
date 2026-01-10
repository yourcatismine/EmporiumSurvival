package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class StoreCommand implements CommandExecutor {

    private final EmporiumSurvival plugin;

    public StoreCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        FileConfiguration cfg = plugin.getStoreConfig();
        String title = cfg.getString("store.title", "&fStore");
        int size = Math.max(9, Math.min(54, cfg.getInt("store.size", 27)));

        Inventory inv = Bukkit.createInventory(null, size, ChatColor.translateAlternateColorCodes('&', title));

        if (cfg.isConfigurationSection("store.items")) {
            for (String key : cfg.getConfigurationSection("store.items").getKeys(false)) {
                int slot;
                try {
                    slot = Integer.parseInt(key);
                } catch (NumberFormatException nfe) {
                    continue;
                }
                if (slot < 0 || slot >= size)
                    continue;

                String base = "store.items." + key + ".";
                String matName = cfg.getString(base + "material", "STONE");
                Material mat = Material.matchMaterial(matName);
                if (mat == null)
                    mat = Material.STONE;

                ItemStack item = new ItemStack(mat);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    String name = cfg.getString(base + "name", null);
                    if (name != null && !name.isEmpty())
                        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

                    List<String> rawLore = cfg.getStringList(base + "lore");
                    if (rawLore != null && !rawLore.isEmpty()) {
                        List<String> lore = new ArrayList<>();
                        for (String s : rawLore)
                            lore.add(ChatColor.translateAlternateColorCodes('&', s));
                        meta.setLore(lore);
                    }

                    boolean enchant = cfg.getBoolean(base + "enchant", false);
                    if (enchant) {
                        Enchantment ench = Enchantment.getByName("DURABILITY");
                        if (ench == null)
                            ench = Enchantment.getByName("ARROW_INFINITE");
                        if (ench != null)
                            meta.addEnchant(ench, 1, true);
                        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                    }

                    item.setItemMeta(meta);
                }

                inv.setItem(slot, item);
            }
        }

        player.openInventory(inv);
        return true;
    }
}
