package com.emporium.survival.commands.premium.milk_plus_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.entity.HumanEntity;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import java.util.UUID;

public class EChestCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;

    public EChestCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // restore any saved base contents when a player joins (prevents loss if GUI closed while offline)
    @EventHandler
    public void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        Object lock = LOCKS.computeIfAbsent(id, k -> new Object());
        synchronized (lock) {
            try {
                ItemStack[] base = loadBase(id, p.getEnderChest().getSize());
                boolean any = false;
                for (ItemStack it : base) if (it != null) { any = true; break; }
                if (any) {
                    try { p.getEnderChest().setContents(base); } catch (Throwable ignored) {}
                    // clear saved base after restoring
                    try {
                        File f = new File(plugin.getDataFolder(), "ender_extended.db");
                        if (f.exists()) {
                            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                            cfg.set(id.toString() + ".base", null);
                            cfg.save(f);
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }
    }

    private static final Map<UUID, Object> LOCKS = new ConcurrentHashMap<>();
    private static final Map<UUID, EHolder> OPENED = new ConcurrentHashMap<>();

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.echest.permission", "");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        Inventory ender = p.getEnderChest();
        String title = ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.title", "&6Ender Chest"));
        boolean extended = p.hasPermission("emporium.enderchest.extend");
        int size = extended ? 54 : ender.getSize();
        EHolder eh = new EHolder(p.getUniqueId());
        Inventory copy = plugin.getServer().createInventory(eh, size, title);
        eh.setInventory(copy);
        OPENED.put(p.getUniqueId(), eh);
        // copy contents
        try {
            ItemStack[] src = ender.getContents();
            ItemStack[] dest = new ItemStack[copy.getSize()];
            System.arraycopy(src, 0, dest, 0, Math.min(src.length, dest.length));
            copy.setContents(dest);
        } catch (Throwable ignored) {}

        // load persisted extra items (if any)
        try {
            int extraCount = copy.getSize() - ender.getSize();
            if (extraCount > 0) {
                List<ItemStack> extras = loadExtended(p.getUniqueId(), extraCount);
                if (extras != null) {
                    int base = ender.getSize();
                    for (int i = 0; i < extras.size() && base + i < copy.getSize(); i++) {
                        copy.setItem(base + i, extras.get(i));
                    }
                }
            }
        } catch (Throwable ignored) {}

        p.openInventory(copy);

        String soundKey = plugin.getConfig().getString("settings.echest.sound-open", "minecraft:block.chest.open");
        playSoundFromConfig(p, soundKey);
        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        InventoryHolder holder = inv.getHolder();
        if (!(holder instanceof EHolder)) return;
        EHolder eh = (EHolder) holder;
        UUID targetId = eh.target;
        Player target = plugin.getServer().getPlayer(targetId);
        // don't return here; still want to persist extras even if player object is null/offline
        Object lock = LOCKS.computeIfAbsent(targetId, k -> new Object());
        synchronized (lock) {
            try {
                ItemStack[] src = inv.getContents();
                int targetSize = 27;
                if (target != null) {
                    try {
                        targetSize = target.getEnderChest().getSize();
                    } catch (Throwable ignored) {}
                }

                ItemStack[] dest = new ItemStack[targetSize];
                System.arraycopy(src, 0, dest, 0, Math.min(src.length, dest.length));
                // persist base contents to disk so we don't lose them if player offline
                saveBase(targetId, dest);
                if (target != null) {
                    try { target.getEnderChest().setContents(dest); } catch (Throwable ignored) {}
                }

                // save any extra items beyond the target real ender chest size
                int extraCount = src.length - targetSize;
                if (extraCount > 0) {
                    List<ItemStack> extras = new ArrayList<>(Collections.nCopies(extraCount, null));
                    for (int i = targetSize; i < src.length && i < inv.getSize(); i++) {
                        ItemStack it = src[i];
                        extras.set(i - targetSize, it);
                    }
                    boolean any = false;
                    for (ItemStack it : extras) if (it != null) { any = true; break; }
                    if (any) saveExtended(targetId, extras); else clearExtended(targetId);
                } else {
                    clearExtended(targetId);
                }
            } catch (Throwable ignored) {}
            finally {
                OPENED.remove(targetId);
            }
        }

        // Play ender chest close sound for the viewer (who closed the GUI)
        try {
            HumanEntity he = event.getPlayer();
            if (he instanceof Player) {
                Player viewer = (Player) he;
                try {
                    viewer.playSound(viewer.getLocation(), Sound.valueOf("BLOCK_ENDER_CHEST_CLOSE"), 1.0f, 1.0f);
                } catch (IllegalArgumentException ignored) {
                    try { viewer.playSound(viewer.getLocation(), Sound.valueOf("ENTITY_ENDER_CHEST_CLOSE"), 1.0f, 1.0f); } catch (IllegalArgumentException ignored2) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    // Persist items placed in extended slots (beyond the real ender chest size)
    private void saveExtended(UUID playerId, List<ItemStack> extras) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            cfg.set(playerId.toString() + ".extras", extras);
            cfg.save(f);
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to save extended enderchest for " + playerId + ": " + t.getMessage());
        }
    }

    private List<ItemStack> loadExtended(UUID playerId, int expectedSize) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            if (!f.exists()) return new ArrayList<>(Collections.nCopies(expectedSize, null));
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<ItemStack> list = (List<ItemStack>) cfg.getList(playerId.toString() + ".extras", null);
            if (list == null) return new ArrayList<>(Collections.nCopies(expectedSize, null));
            // ensure list has expected size, filling with nulls if necessary
            if (list.size() < expectedSize) {
                List<ItemStack> padded = new ArrayList<>(list);
                for (int i = list.size(); i < expectedSize; i++) padded.add(null);
                return padded;
            }
            if (list.size() > expectedSize) {
                return list.subList(0, expectedSize);
            }
            return list;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load extended enderchest for " + playerId + ": " + t.getMessage());
            return new ArrayList<>(Collections.nCopies(expectedSize, null));
        }
    }

    private void clearExtended(UUID playerId) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            if (!f.exists()) return;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            cfg.set(playerId.toString() + ".extras", null);
            cfg.save(f);
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to clear extended enderchest for " + playerId + ": " + t.getMessage());
        }
    }

    private void saveBase(UUID playerId, ItemStack[] base) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<ItemStack> list = new ArrayList<>();
            for (ItemStack it : base) list.add(it);
            cfg.set(playerId.toString() + ".base", list);
            cfg.save(f);
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to save base enderchest for " + playerId + ": " + t.getMessage());
        }
    }

    private ItemStack[] loadBase(UUID playerId, int expectedSize) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            if (!f.exists()) return new ItemStack[expectedSize];
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<ItemStack> list = (List<ItemStack>) cfg.getList(playerId.toString() + ".base", null);
            ItemStack[] arr = new ItemStack[expectedSize];
            if (list == null) return arr;
            for (int i = 0; i < Math.min(list.size(), expectedSize); i++) arr[i] = list.get(i);
            return arr;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load base enderchest for " + playerId + ": " + t.getMessage());
            return new ItemStack[expectedSize];
        }
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        // Do not intercept native ender chest opens — keep vanilla animation and sound.
        return;
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void playVillagerNo(Player p) {
        if (p == null) return;
        String[] candidates = new String[]{"ENTITY_VILLAGER_NO", "VILLAGER_NO"};
        for (String name : candidates) {
            try {
                Sound s = Sound.valueOf(name);
                p.playSound(p.getLocation(), s, 1.0f, 1.0f);
                return;
            } catch (IllegalArgumentException ignored) {
            }
        }
        try {
            String enumName = "entity.villager.no".replace('.', '_').toUpperCase();
            Sound s = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static class EHolder implements InventoryHolder {
        final UUID target;
        private Inventory inv;
        EHolder(UUID target) { this.target = target; }
        void setInventory(Inventory inv) { this.inv = inv; }
        @Override public Inventory getInventory() { return inv; }
    }
}
