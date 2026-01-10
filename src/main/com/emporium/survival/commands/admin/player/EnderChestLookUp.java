package com.emporium.survival.commands.admin.player;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.configuration.file.YamlConfiguration;

public class EnderChestLookUp implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;

    public EnderChestLookUp(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player p = (Player) sender;
        if (!p.hasPermission("emporium.admin.enderchestlookup")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage(ChatColor.GOLD + "Usage: /enderlookup <player>");
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            p.sendMessage(ChatColor.RED + "Player not online: " + args[0]);
            return true;
        }

        String cfgTitle = "&fᴇɴᴅᴇʀᴄʜᴇѕᴛ - {player}";
        String title = ChatColor.translateAlternateColorCodes('&', cfgTitle.replace("{player}", target.getName()));
        boolean extended = target.hasPermission("emporium.enderchest.extend");
        int size = extended ? 54 : target.getEnderChest().getSize();
        LookupHolder lh = new LookupHolder(target.getUniqueId(), LookupType.ENDER);
        Inventory ender = Bukkit.createInventory(lh, size, title);
        lh.setInventory(ender);
        // copy base contents
        try {
            ItemStack[] contents = target.getEnderChest().getContents();
            for (int i = 0; i < contents.length && i < ender.getSize(); i++)
                ender.setItem(i, contents[i]);
        } catch (Throwable ignored) {
        }
        // load persisted extras if extended
        try {
            int extraCount = ender.getSize() - target.getEnderChest().getSize();
            if (extraCount > 0) {
                List<ItemStack> extras = loadExtended(target.getUniqueId(), extraCount);
                if (extras != null) {
                    int base = target.getEnderChest().getSize();
                    for (int i = 0; i < extras.size() && base + i < ender.getSize(); i++) {
                        ender.setItem(base + i, extras.get(i));
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        p.openInventory(ender);
        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        InventoryHolder holder = inv.getHolder();
        if (!(holder instanceof LookupHolder lh))
            return;
        if (lh.type != LookupType.ENDER)
            return;

        UUID targetId = lh.target;
        Player target = Bukkit.getPlayer(targetId);
        Object lock = LOCKS.computeIfAbsent(targetId, k -> new Object());
        synchronized (lock) {
            try {
                ItemStack[] src = inv.getContents();
                int targetSize = 27;
                if (target != null) {
                    try {
                        targetSize = target.getEnderChest().getSize();
                    } catch (Throwable ignored) {
                    }
                }

                ItemStack[] dest = new ItemStack[targetSize];
                System.arraycopy(src, 0, dest, 0, Math.min(src.length, dest.length));
                // persist base contents
                saveBase(targetId, dest);
                if (target != null) {
                    try {
                        target.getEnderChest().setContents(dest);
                    } catch (Throwable ignored) {
                    }
                }

                // handle extras beyond real ender size
                int extraCount = src.length - targetSize;
                if (extraCount > 0) {
                    List<ItemStack> extras = new ArrayList<>(Collections.nCopies(extraCount, null));
                    for (int i = targetSize; i < src.length && i < inv.getSize(); i++) {
                        ItemStack it = src[i];
                        extras.set(i - targetSize, it);
                    }
                    boolean any = false;
                    for (ItemStack it : extras)
                        if (it != null) {
                            any = true;
                            break;
                        }
                    if (any)
                        saveExtended(targetId, extras);
                    else
                        clearExtended(targetId);
                } else {
                    clearExtended(targetId);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private enum LookupType {
        INVENTORY, ENDER
    }

    private static class LookupHolder implements InventoryHolder {
        final UUID target;
        final LookupType type;
        private Inventory inv;

        LookupHolder(UUID target, LookupType type) {
            this.target = target;
            this.type = type;
        }

        void setInventory(Inventory inv) {
            this.inv = inv;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    // persistence helpers (mirror EChestCommand behaviour)
    private static final Map<UUID, Object> LOCKS = new ConcurrentHashMap<>();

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

    @SuppressWarnings("unchecked")
    private List<ItemStack> loadExtended(UUID playerId, int expectedSize) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            if (!f.exists())
                return new ArrayList<>(Collections.nCopies(expectedSize, null));
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<ItemStack> list = (List<ItemStack>) cfg.getList(playerId.toString() + ".extras", null);
            if (list == null)
                return new ArrayList<>(Collections.nCopies(expectedSize, null));
            if (list.size() < expectedSize) {
                List<ItemStack> padded = new ArrayList<>(list);
                for (int i = list.size(); i < expectedSize; i++)
                    padded.add(null);
                return padded;
            }
            if (list.size() > expectedSize)
                return list.subList(0, expectedSize);
            return list;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load extended enderchest for " + playerId + ": " + t.getMessage());
            return new ArrayList<>(Collections.nCopies(expectedSize, null));
        }
    }

    private void clearExtended(UUID playerId) {
        try {
            File f = new File(plugin.getDataFolder(), "ender_extended.db");
            if (!f.exists())
                return;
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
            for (ItemStack it : base)
                list.add(it);
            cfg.set(playerId.toString() + ".base", list);
            cfg.save(f);
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to save base enderchest for " + playerId + ": " + t.getMessage());
        }
    }
}
