package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class AdventClickListener implements Listener {

    private final EmporiumSurvival plugin;

    public AdventClickListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    private String configuredTitle() {
        File advFile = new File(plugin.getDataFolder(), "advent/config.yml");
        if (advFile.exists()) {
            FileConfiguration adv = YamlConfiguration.loadConfiguration(advFile);
            return ChatColor.translateAlternateColorCodes('&', adv.getString("title", "&fAdvent"));
        }
        return ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("advent.title", "&fAdvent"));
    }

    private String configuredAdminTitle() {
        File advFile = new File(plugin.getDataFolder(), "advent/config.yml");
        if (advFile.exists()) {
            FileConfiguration adv = YamlConfiguration.loadConfiguration(advFile);
            return ChatColor.translateAlternateColorCodes('&', adv.getString("admin-title", "&fAdvent - Admin"));
        }
        return ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("advent.admin-title", "&fAdvent - Admin"));
    }

    private boolean isEditableSlot(int slot) {
        int[][] ranges = {{10, 16}, {19, 25}, {28, 34}};
        for (int[] r : ranges) if (slot >= r[0] && slot <= r[1]) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (!(who instanceof Player)) return;
        Player player = (Player) who;
        String viewTitle = e.getView().getTitle();
        
        String adminTitle = configuredAdminTitle();
        String memberTitle = configuredTitle();

        // ---------------------------------------------------------
        // 1. ADMIN EDIT MODE
        // Strict Check: Title matches Admin AND player has Permission.
        // ---------------------------------------------------------
        if (viewTitle.equals(adminTitle) && player.hasPermission("emporium.advent.admin")) {
            Inventory top = e.getView().getTopInventory();
            int rawSlot = e.getRawSlot();

            // Allow clicking outside or in player inventory
            if (rawSlot < 0 || rawSlot >= top.getSize()) return;

            // Handle Save Button (Slot 53)
            if (rawSlot == 53) {
                e.setCancelled(true);
                saveAdminRewards(player, top);
                return;
            }

            // Only allow interaction in editable slots
            if (!isEditableSlot(rawSlot)) {
                e.setCancelled(true);
            }
            return;
        }

        // ---------------------------------------------------------
        // 2. MEMBER CLAIM MODE
        // Matches Member Title OR (Matches Admin Title but NO Permission)
        // ---------------------------------------------------------
        if (viewTitle.equals(memberTitle) || viewTitle.equals(adminTitle)) {
            // CRITICAL: Lock the inventory immediately so items cannot be taken
            e.setCancelled(true);
            
            int slot = e.getRawSlot();
            if (slot < 0 || slot >= e.getView().getTopInventory().getSize()) return;
            
            // Only process clicks on "Gift" slots
            if (!isEditableSlot(slot)) return;

            handlePlayerClaim(player, slot);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        String viewTitle = e.getView().getTitle();
        String adminTitle = configuredAdminTitle();
        String memberTitle = configuredTitle();

        // If it's the Admin GUI and they have permission, allow dragging only in editable slots
        if (viewTitle.equals(adminTitle) && e.getWhoClicked().hasPermission("emporium.advent.admin")) {
            for (int slot : e.getRawSlots()) {
                if (slot < 54 && !isEditableSlot(slot)) {
                    e.setCancelled(true);
                    return;
                }
            }
            return;
        }

        // Otherwise (Member View OR Admin View without perm), BLOCK ALL DRAGGING
        if (viewTitle.equals(memberTitle) || viewTitle.equals(adminTitle)) {
            e.setCancelled(true);
        }
    }

    // --- Helper Methods (Same as before) ---

    private void saveAdminRewards(Player player, Inventory top) {
        try {
            File folder = new File(plugin.getDataFolder(), "advent");
            if (!folder.exists()) folder.mkdirs();
            File f = new File(folder, "rewards.yml");
            FileConfiguration adv = YamlConfiguration.loadConfiguration(f);
            
            adv.set("items", null);
            for (int s = 0; s < top.getSize(); s++) {
                if (!isEditableSlot(s)) continue;
                ItemStack it = top.getItem(s);
                if (it == null || it.getType() == Material.AIR) continue;

                String base = "items." + s + ".";
                adv.set(base + "item", it);
            }
            adv.save(f);
            player.sendMessage(ChatColor.GREEN + "Advent rewards saved to advent/rewards.yml");
        } catch (Throwable ex) {
            player.sendMessage(ChatColor.RED + "Failed to save advent: " + ex.getMessage());
        }
    }

    private void handlePlayerClaim(Player player, int slot) {
        List<Integer> seqSlots = new ArrayList<>();
        for (int i = 10; i <= 16; i++) seqSlots.add(i);
        for (int i = 19; i <= 25; i++) seqSlots.add(i);
        for (int i = 28; i <= 34; i++) seqSlots.add(i);
        
        int seqIndex = seqSlots.indexOf(slot);
        if (seqIndex == -1) return;

        File advFolder = new File(plugin.getDataFolder(), "advent");
        if (!advFolder.exists()) advFolder.mkdirs();
        File advFile = new File(advFolder, "config.yml");
        if (!advFile.exists()) plugin.saveResource("advent/config.yml", false);
        FileConfiguration advCfg = YamlConfiguration.loadConfiguration(advFile);

        File playersFile = new File(advFolder, "players.yml");
        FileConfiguration pconf = YamlConfiguration.loadConfiguration(playersFile);
        String pbase = "players." + player.getUniqueId().toString() + ".";
        
        int lastClaimed = pconf.getInt(pbase + "lastClaimedIndex", -1);
        long lastClaimTime = pconf.getLong(pbase + "lastClaimTime", 0L);
        long cooldownMs = advCfg.getLong("cooldown-hours", 24L) * 3600L * 1000L;
        long now = System.currentTimeMillis();

        if (seqIndex <= lastClaimed) {
            playSound(player, advCfg.getString("messages.already-claimed.sound", "ENTITY_VILLAGER_NO"));
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', advCfg.getString("messages.already-claimed.chat", "&cYou already claimed this gift.")));
            return;
        }

        if (seqIndex == lastClaimed + 1) {
            boolean available = (lastClaimed == -1) || (now >= lastClaimTime + cooldownMs);
            if (!available) {
                long remaining = (lastClaimTime + cooldownMs) - now;
                long hours = remaining / (3600L * 1000L);
                long minutes = (remaining % (3600L * 1000L)) / (60L * 1000L);
                String chat = advCfg.getString("messages.countdown-next.chat-prefix", "&c{hours} hours {minutes} minutes left.");
                chat = chat.replace("{hours}", String.valueOf(hours)).replace("{minutes}", String.valueOf(minutes));
                playSound(player, advCfg.getString("messages.countdown-next.sound", "ENTITY_VILLAGER_NO"));
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', chat));
                return;
            }

            try {
                File rewardsFile = new File(plugin.getDataFolder(), "advent/rewards.yml");
                if (!rewardsFile.exists()) plugin.saveResource("advent/rewards.yml", false);
                FileConfiguration rewards = YamlConfiguration.loadConfiguration(rewardsFile);
                String base = "items." + slot + ".";

                ItemStack reward = rewards.getItemStack(base + "item");
                if (reward == null) {
                    String mat = rewards.getString(base + "material", "STONE");
                    Material material = Material.matchMaterial(mat);
                    if (material == null) material = Material.STONE;
                    reward = new ItemStack(material);
                    ItemMeta im = reward.getItemMeta();
                    if (im != null) {
                        String name = rewards.getString(base + "name", null);
                        if (name != null) im.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
                        List<String> lore = rewards.getStringList(base + "lore");
                        if (lore != null && !lore.isEmpty()) {
                            List<String> colored = new ArrayList<>();
                            for (String s : lore) colored.add(ChatColor.translateAlternateColorCodes('&', s));
                            im.setLore(colored);
                        }
                        reward.setItemMeta(im);
                    }
                }
                player.getInventory().addItem(reward);
                playSound(player, advCfg.getString("messages.to-claim.sound", "ENTITY_FIREWORK_ROCKET_TWINKLE"));
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', advCfg.getString("messages.to-claim.chat", "&aYou claimed your gift!")));

                pconf.set(pbase + "name", player.getName());
                pconf.set(pbase + "uuid", player.getUniqueId().toString());
                pconf.set(pbase + "lastClaimedIndex", seqIndex);
                pconf.set(pbase + "lastClaimTime", now);
                List<Integer> claimedList = pconf.getIntegerList(pbase + "claimed");
                if (!claimedList.contains(seqIndex)) claimedList.add(seqIndex);
                pconf.set(pbase + "claimed", claimedList);
                pconf.save(playersFile);

                plugin.getServer().getScheduler().runTask(plugin, () -> player.performCommand("advent"));
            } catch (Throwable ex) {
                player.sendMessage(ChatColor.RED + "Error: " + ex.getMessage());
            }
            return;
        }

        playSound(player, advCfg.getString("messages.not-available.sound", "ENTITY_VILLAGER_NO"));
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', advCfg.getString("messages.not-available.chat", "&cNot available.")));
    }

    private void playSound(Player p, String soundName) {
        try { p.playSound(p.getLocation(), org.bukkit.Sound.valueOf(soundName), 1.0f, 1.0f); } catch (Exception ignored) {}
    }
}