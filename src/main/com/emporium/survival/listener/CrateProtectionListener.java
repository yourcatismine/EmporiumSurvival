package com.emporium.survival.listener;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.CrateManager;
import com.emporium.survival.manager.PlayerData;
import com.emporium.survival.manager.PlayerDataManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.BlockState;
import org.bukkit.event.block.Action;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;

public class CrateProtectionListener implements Listener {

    private final EmporiumSurvival plugin;
    private final CrateManager crateManager;
    private final PlayerDataManager pdm;
    private final NamespacedKey crateKey;
    private final NamespacedKey crateReqKey;
    // map of player -> location of opened GUI crate
    private final Map<UUID, Location> openGui = new ConcurrentHashMap<>();

    // cooldown map to prevent duplicate obtains (ms)
    private final Map<UUID, Long> lastObtain = new ConcurrentHashMap<>();
    // confirm map when player is confirming an obtain
    private final Map<UUID, ConfirmContext> confirmMap = new ConcurrentHashMap<>();
    // cooldown for confirm GUI actions
    private final Map<UUID, Long> lastConfirm = new ConcurrentHashMap<>();

    private static class ConfirmContext {
        public final Location loc;
        public final int chestSlot;
        public final String crateName;
        public final int cancelIndex;
        public final int displayIndex;
        public final int confirmIndex;

        public ConfirmContext(Location loc, int chestSlot, String crateName, int cancelIndex, int displayIndex,
                int confirmIndex) {
            this.loc = loc;
            this.chestSlot = chestSlot;
            this.crateName = crateName;
            this.cancelIndex = cancelIndex;
            this.displayIndex = displayIndex;
            this.confirmIndex = confirmIndex;
        }
    }

    public CrateProtectionListener(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.crateManager = plugin.getCrateManager();
        this.pdm = plugin.getPlayerDataManager();
        this.crateKey = new NamespacedKey(plugin, "emporium_crate");
        this.crateReqKey = new NamespacedKey(plugin, "emporium_crate_key");
    }

    private String getGuiTitle() {
        return plugin.getCrateConfig().getString("gui-title", "Crate");
    }

    private String getConfirmTitle() {
        return plugin.getCrateConfig().getString("confirm-title", "Crate Confirm");
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (e.isCancelled())
            return;
        ItemStack is = e.getItemInHand();
        if (is == null)
            return;
        ItemMeta im = is.getItemMeta();
        if (im == null)
            return;
        if (!im.getPersistentDataContainer().has(crateKey, PersistentDataType.STRING))
            return;
        String crateName = im.getPersistentDataContainer().get(crateKey, PersistentDataType.STRING);
        String requiredKey = null;
        if (im.getPersistentDataContainer().has(crateReqKey, PersistentDataType.STRING))
            requiredKey = im.getPersistentDataContainer().get(crateReqKey, PersistentDataType.STRING);
        Location loc = e.getBlockPlaced().getLocation();
        UUID owner = null;
        if (e.getPlayer() != null)
            owner = e.getPlayer().getUniqueId();
        crateManager.registerPlacedCrate(loc, crateName, owner, requiredKey);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        Location loc = b.getLocation();
        if (!crateManager.isPlacedCrate(loc))
            return;
        Player p = e.getPlayer();
        if (!p.hasPermission("emporium.admin.crate")) {
            e.setCancelled(true);
            p.sendMessage("\u00A7cYou cannot break this crate.");
            return;
        }
        // allow break and remove record
        crateManager.removePlacedCrate(loc);
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK)
            return;
        if (e.isCancelled())
            return;
        Block b = e.getClickedBlock();
        if (b == null)
            return;
        Location loc = b.getLocation();
        if (!crateManager.isPlacedCrate(loc))
            return;
        // prevent block damage when clicking a crate
        e.setCancelled(true);
        Player p = e.getPlayer();
        CrateManager.PlacedCrate pc = crateManager.getPlacedCrate(loc);
        String crateName = pc == null ? null : pc.crateName;
        if (p.hasPermission("emporium.admin.crate.edit")) {
            // Admin: open actual container for editing
            try {
                if (b.getState() instanceof InventoryHolder) {
                    InventoryHolder ih = (InventoryHolder) b.getState();
                    p.openInventory(ih.getInventory());
                    return;
                }
            } catch (Throwable ignored) {
            }
            p.sendMessage("\u00A7cUnable to open crate inventory.");
            return;
        }
        // Non-admin: show full chest (27 slots) but only slots 10-16 (indices 10..16)
        // are obtainable
        e.setCancelled(true);
        Inventory chestInv = null;
        try {
            if (b.getState() instanceof InventoryHolder) {
                InventoryHolder ih = (InventoryHolder) b.getState();
                chestInv = ih.getInventory();
            }
        } catch (Throwable ignored) {
        }
        Inventory gui = Bukkit.createInventory(null, 27, getGuiTitle());
        if (chestInv != null) {
            for (int i = 0; i < 27; i++) {
                ItemStack it = chestInv.getItem(i);
                if (it != null)
                    gui.setItem(i, it.clone());
            }
        }
        openGui.put(p.getUniqueId(), loc);
        p.openInventory(gui);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null)
            return;
        String title = e.getView().getTitle();
        if (!title.equals(getGuiTitle()))
            return;
        e.setCancelled(true);
        // Determine whether the action is originating from the top (crate) inventory.
        Inventory top = e.getView().getTopInventory();
        if (top == null)
            return;
        int rawSlot = e.getRawSlot();
        // rawSlot < top.size => action concerns top inventory (chest). Ignore clicks
        // not from top.
        boolean fromTop = rawSlot >= 0 && rawSlot < top.getSize();
        if (!fromTop)
            return;

        // Allow pickup actions and shift-click (MOVE_TO_OTHER_INVENTORY) — we'll open
        // confirmation on any obtain attempt
        InventoryAction act = e.getAction();
        if (!(act == InventoryAction.PICKUP_ONE || act == InventoryAction.PICKUP_HALF
                || act == InventoryAction.PICKUP_ALL || act == InventoryAction.PICKUP_SOME
                || act == InventoryAction.MOVE_TO_OTHER_INVENTORY)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        Location loc = openGui.get(p.getUniqueId());
        if (loc == null)
            return;
        CrateManager.PlacedCrate pc = crateManager.getPlacedCrate(loc);
        if (pc == null)
            return;
        String crateName = pc == null ? null : pc.crateName;
        int slot = rawSlot;
        if (slot < 0 || slot >= 27)
            return;
        // obtainable chest slots are 10..16 (10th to 16th slot, 0-based)
        int chestSlot = slot;
        boolean obtainable = (chestSlot >= 10 && chestSlot <= 16);
        if (!obtainable) {
            return;
        }
        // simple per-player cooldown to avoid duplicate processing on spam clicks
        UUID pu = p.getUniqueId();
        long now = System.currentTimeMillis();
        long last = lastObtain.getOrDefault(pu, 0L);
        if (now - last < 500L)
            return;
        lastObtain.put(pu, now);

        // Instead of giving immediately, open a confirmation GUI
        try {
            Block b = loc.getBlock();
            if (!(b.getState() instanceof InventoryHolder)) {
                return;
            }
            Inventory chestInv = ((InventoryHolder) b.getState()).getInventory();
            ItemStack inSlot = chestInv.getItem(chestSlot);
            if (inSlot == null)
                return;
            // If this crate requires a key, ensure the player has at least one before
            // opening confirm GUI
            String requiredKey = pc == null ? null : pc.requiredKey;
            if (requiredKey != null && requiredKey.length() > 0) {
                PlayerData pd = pdm.getOrCreate(p.getUniqueId(), p.getName(), 0);
                int have = pd.getKeys(requiredKey);
                if (have <= 0) {
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                    p.sendMessage(org.bukkit.ChatColor.RED + "You need a " + requiredKey + " key to obtain this item.");
                    reopenMainGui(p, loc);
                    return;
                }
            }
            openConfirmGui(p, loc, chestSlot, inSlot, crateName);
        } catch (Throwable t) {
            try {
                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
            return;
        }
    }

    private void openConfirmGui(Player p, Location loc, int chestSlot, ItemStack inSlot, String crateName) {
        Inventory confirm = Bukkit.createInventory(null, 27, getConfirmTitle());
        // read config for materials and names
        String cancelMat = plugin.getCrateConfig().getString("confirm.cancel-material", "RED_STAINED_GLASS_PANE");
        String confirmMat = plugin.getCrateConfig().getString("confirm.confirm-material", "GREEN_STAINED_GLASS_PANE");
        String cancelName = plugin.getCrateConfig().getString("confirm.cancel-name", "Cancel");
        List<String> cancelLore = plugin.getCrateConfig().getStringList("confirm.cancel-lore");
        String confirmName = plugin.getCrateConfig().getString("confirm.confirm-name", "Confirm");
        List<String> confirmLore = plugin.getCrateConfig().getStringList("confirm.confirm-lore");

        org.bukkit.Material mCancel = org.bukkit.Material.matchMaterial(cancelMat);
        org.bukkit.Material mConfirm = org.bukkit.Material.matchMaterial(confirmMat);
        if (mCancel == null)
            mCancel = org.bukkit.Material.RED_STAINED_GLASS_PANE;
        if (mConfirm == null)
            mConfirm = org.bukkit.Material.GREEN_STAINED_GLASS_PANE;

        ItemStack isCancel = new ItemStack(mCancel);
        ItemMeta imc = isCancel.getItemMeta();
        if (imc != null) {
            imc.setDisplayName(org.bukkit.ChatColor.RED + cancelName);
            imc.setLore(cancelLore);
            isCancel.setItemMeta(imc);
        }
        ItemStack isConfirm = new ItemStack(mConfirm);
        ItemMeta img = isConfirm.getItemMeta();
        if (img != null) {
            img.setDisplayName(org.bukkit.ChatColor.GREEN + confirmName);
            img.setLore(confirmLore);
            isConfirm.setItemMeta(img);
        }

        // configured slots are 0-based in config (0..26). clamp values to valid indices
        int cancelSlotCfg = plugin.getCrateConfig().getInt("confirm.cancel-slot", 10);
        int displaySlotCfg = plugin.getCrateConfig().getInt("confirm.display-slot", 12);
        int confirmSlotCfg = plugin.getCrateConfig().getInt("confirm.confirm-slot", 14);
        int cancelIdx = Math.max(0, Math.min(26, cancelSlotCfg));
        int displayIdx = Math.max(0, Math.min(26, displaySlotCfg));
        int confirmIdx = Math.max(0, Math.min(26, confirmSlotCfg));
        confirm.setItem(cancelIdx, isCancel);
        confirm.setItem(displayIdx, inSlot.clone());
        confirm.setItem(confirmIdx, isConfirm);

        confirmMap.put(p.getUniqueId(),
                new ConfirmContext(loc, chestSlot, crateName, cancelIdx, displayIdx, confirmIdx));
        p.openInventory(confirm);
    }

    @EventHandler
    public void onConfirmClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null)
            return;
        if (!e.getView().getTitle().equals(getConfirmTitle()))
            return;
        e.setCancelled(true);
        // accept direct pickup clicks and shift-click (MOVE_TO_OTHER_INVENTORY) in
        // confirm GUI
        InventoryAction act = e.getAction();
        if (act != InventoryAction.PICKUP_ONE && act != InventoryAction.PICKUP_HALF && act != InventoryAction.PICKUP_ALL
                && act != InventoryAction.PICKUP_SOME && act != InventoryAction.MOVE_TO_OTHER_INVENTORY)
            return;
        Player p = (Player) e.getWhoClicked();
        // throttle confirm clicks
        UUID pu = p.getUniqueId();
        long now = System.currentTimeMillis();
        long last = lastConfirm.getOrDefault(pu, 0L);
        if (now - last < 500L)
            return;
        lastConfirm.put(pu, now);
        int slot = e.getRawSlot();
        ConfirmContext ctx = confirmMap.get(p.getUniqueId());
        if (ctx == null) {
            p.closeInventory();
            return;
        }
        // cancel clicked (index 10)
        if (slot == ctx.cancelIndex) {
            confirmMap.remove(p.getUniqueId());
            try {
                p.closeInventory();
            } catch (Throwable ignored) {
                reopenMainGui(p, ctx.loc);
            }
            return;
        }
        // confirm clicked (index 14)
        if (slot == ctx.confirmIndex) {
            confirmMap.remove(p.getUniqueId());
            synchronized (plugin) {
                try {
                    Block b = ctx.loc.getBlock();
                    if (!(b.getState() instanceof InventoryHolder)) {
                        reopenMainGui(p, ctx.loc);
                        return;
                    }
                    Inventory chestInv = ((InventoryHolder) b.getState()).getInventory();
                    ItemStack inSlot = chestInv.getItem(ctx.chestSlot);
                    if (inSlot == null) {
                        reopenMainGui(p, ctx.loc);
                        return;
                    }
                    CrateManager.PlacedCrate pc = crateManager.getPlacedCrate(ctx.loc);
                    String requiredKey = pc == null ? null : pc.requiredKey;
                    PlayerData pd = pdm.getOrCreate(p.getUniqueId(), p.getName(), 0);
                    if (requiredKey != null && requiredKey.length() > 0) {
                        int have = pd.getKeys(requiredKey);
                        if (have <= 0) {
                            try {
                                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                            reopenMainGui(p, ctx.loc);
                            return;
                        }
                        pd.setKeys(requiredKey, Math.max(0, have - 1));
                    }
                    ItemStack give = inSlot.clone();
                    int giveAmt = Math.max(1, inSlot.getAmount());
                    give.setAmount(giveAmt);
                    p.getInventory().addItem(give);
                    p.updateInventory();
                    pdm.savePlayer(p.getUniqueId());
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable t) {
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                }
            }
            reopenMainGui(p, ctx.loc);
            return;
        }
    }

    private void reopenMainGui(Player p, Location loc) {
        try {
            if (loc == null) {
                p.closeInventory();
                return;
            }
            Block b = loc.getBlock();
            if (!(b.getState() instanceof InventoryHolder)) {
                p.closeInventory();
                return;
            }
            Inventory chestInv = ((InventoryHolder) b.getState()).getInventory();
            // build main GUI (27 slots)
            Inventory gui = Bukkit.createInventory(null, 27, getGuiTitle());
            for (int i = 0; i < 27; i++) {
                ItemStack it = chestInv.getItem(i);
                if (it != null)
                    gui.setItem(i, it.clone());
            }
            openGui.put(p.getUniqueId(), loc);
            p.openInventory(gui);
        } catch (Throwable ignored) {
            p.closeInventory();
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        if (e.getView() == null)
            return;
        Player p = (Player) e.getPlayer();
        // If an admin edited the real container, save its contents
        try {
            Inventory top = e.getView().getTopInventory();
            if (top != null) {
                InventoryHolder ih = top.getHolder();
                if (ih instanceof BlockState) {
                    BlockState bs = (BlockState) ih;
                    Location loc = bs.getLocation();
                    if (loc != null && crateManager.isPlacedCrate(loc)
                            && p.hasPermission("emporium.admin.crate.edit")) {
                        CrateManager.PlacedCrate pc = crateManager.getPlacedCrate(loc);
                        if (pc != null) {
                            crateManager.saveCrateContents(pc.crateName, top);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // Also remove any open GUI tracking for players who viewed crate
        if (e.getView().getTitle() != null && e.getView().getTitle().equals(getGuiTitle())) {
            openGui.remove(p.getUniqueId());
        }
        // If player closed the confirm GUI, clear confirm context
        if (e.getView().getTitle() != null && e.getView().getTitle().equals(getConfirmTitle())) {
            confirmMap.remove(p.getUniqueId());
            lastConfirm.remove(p.getUniqueId());
        }
    }
}
