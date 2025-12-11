package com.emporium.survival.events;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.block.ShulkerBox;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import net.md_5.bungee.api.ChatColor;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class MineEvent implements Listener {

    private final EmporiumSurvival plugin;
    private final File configFile;
    private YamlConfiguration config;

    private BossBar bossBar;
    private BukkitRunnable countdownTask;
    private BukkitRunnable activeTask;
    private BukkitRunnable containerScanTask;
    private boolean active = false;
    private long countdownTicks;
    private long countdownTotalTicks;
    private long intervalTicks;
    private int requiredBlocks;
    private int baseRequiredBlocks;
    private final List<Integer> requiredBlockPool = new ArrayList<>();
    private int minedBlocks;
    private int flashLastSeconds;
    private NamespacedKey pickaxeKey;

    private File lootDbFile;
    private YamlConfiguration lootDb;
    private File pickaxeDbFile;
    private YamlConfiguration pickaxeDb;

    private final Set<String> ignoredWorlds = new HashSet<>();
    private final Set<Material> countedBlocks = new HashSet<>();
    private final Set<java.util.UUID> participants = new HashSet<>();
    private final Random random = new Random();
    private static final Pattern HEX_PATTERN = Pattern.compile("(?i)&#([0-9a-fA-F]{6})");
    private static final Pattern HEX_PATTERN_ALT = Pattern.compile("(?i)<#([0-9a-fA-F]{6})>");
    private static final long VISIBILITY_THRESHOLD_TICKS = 3 * 60 * 20; // 3 minutes

    public MineEvent(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "events" + File.separator + "mine_event.yml");
    }

    public void start() {
        loadConfig();
        if (!config.getBoolean("enabled", true)) return;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        double initialDelayMinutes = config.getDouble("initial-delay-minutes", 5.0);
        scheduleCountdownMinutes(initialDelayMinutes);
    }

    public void shutdown() {
        if (countdownTask != null) countdownTask.cancel();
        if (activeTask != null) activeTask.cancel();
        if (bossBar != null) {
            bossBar.removeAll();
            bossBar = null;
        }
        try { savePickaxeDb(); } catch (Throwable ignored) {}
    }

    private void loadConfig() {
        if (!configFile.exists()) {
            configFile.getParentFile().mkdirs();
            plugin.saveResource("events/mine_event.yml", false);
        }
        this.config = YamlConfiguration.loadConfiguration(configFile);
        lootDbFile = new File(plugin.getDataFolder(), "mine_event.db");
        lootDb = YamlConfiguration.loadConfiguration(lootDbFile);
        pickaxeDbFile = new File(plugin.getDataFolder(), "mine_event_pickaxe.yml");
        pickaxeDb = YamlConfiguration.loadConfiguration(pickaxeDbFile);
        pickaxeKey = new NamespacedKey(plugin, "mine_event_pickaxe");
        ignoredWorlds.clear();
        ignoredWorlds.addAll(config.getStringList("ignored-worlds"));
        countedBlocks.clear();
        for (String s : config.getStringList("count-blocks")) {
            Material m = Material.matchMaterial(s);
            if (m != null) countedBlocks.add(m);
        }
        if (countedBlocks.isEmpty()) {
            countedBlocks.add(Material.STONE);
            countedBlocks.add(Material.DEEPSLATE);
        }
        requiredBlockPool.clear();
        requiredBlockPool.addAll(config.getIntegerList("required-blocks-options"));
        baseRequiredBlocks = Math.max(1, config.getInt("required-blocks", 500));
        rollRequiredBlocks();
        flashLastSeconds = config.getInt("bossbar.flash-last-seconds", 5);
        resetPickaxeSession();
    }

    private void scheduleCountdownMinutes(double minutes) {
        long ticks = Math.max(1, (long) Math.round(minutes * 60 * 20));
        scheduleCountdownTicks(ticks);
    }

    private void scheduleCountdownTicks(long ticks) {
        if (bossBar == null) createBossBar();
        rollRequiredBlocks();
        minedBlocks = 0;
        participants.clear();
        countdownTicks = ticks;
        countdownTotalTicks = ticks;
        bossBar.setColor(BarColor.BLUE);
        bossBar.setStyle(parseStyle(config.getString("bossbar.style", "SEGMENTED_20")));
        bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&bMine Event starts in {time}"), ticks));
        bossBar.setProgress(0.0);
        updateBossBarPlayers();
        bossBar.setVisible(ticks <= VISIBILITY_THRESHOLD_TICKS);
        if (countdownTask != null) countdownTask.cancel();
        countdownTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (countdownTicks <= 0) {
                    beginEvent();
                    return;
                }
                if (countdownTicks <= flashLastSeconds * 20) {
                    bossBar.setColor(randomColor());
                    playSoundAll("minecraft:block.note_block.banjo");
                }
                bossBar.setVisible(countdownTicks <= VISIBILITY_THRESHOLD_TICKS);
                bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&bMine Event starts in {time}"), countdownTicks));
                bossBar.setProgress(Math.max(0.0, Math.min(1.0, 1.0 - (countdownTicks / (double) countdownTotalTicks))));
                countdownTicks -= 20;
            }
        };
        countdownTask.runTaskTimer(plugin, 0L, 20L);
    }

    private void beginEvent() {
        active = true;
        if (countdownTask != null) countdownTask.cancel();
        bossBar.setColor(BarColor.GREEN);
        long durationSeconds = Math.max(60, config.getLong("duration-minutes", 10) * 60L);
        bossBar.setTitle(format(config.getString("bossbar.title-active", "&aMine as much stone! {time}"), durationSeconds * 20));
        bossBar.setVisible(true);
        updateBossBarPlayers();
        sendConfiguredTitle("titles.start.title", "titles.start.subtitle");
        playConfiguredSound("sounds.start");
        giveEventPickaxe();
        pickaxeDb.set("event.expired", false);
        savePickaxeDb();
        // start periodic scan to remove pickaxes hidden inside container-like items
        if (containerScanTask != null) containerScanTask.cancel();
        containerScanTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    scanPlayerForHiddenPickaxes(p);
                }
            }
        };
        long scanIntervalTicks = 20L * Math.max(1, config.getInt("pickaxe.scan-interval-seconds", 5));
        containerScanTask.runTaskTimer(plugin, scanIntervalTicks, scanIntervalTicks);
        intervalTicks = Math.max(1, (long) Math.round(config.getDouble("interval-minutes", 60.0) * 60 * 20));
        if (activeTask != null) activeTask.cancel();
        activeTask = new BukkitRunnable() {
            long remaining = durationSeconds;
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                if (remaining <= 0) {
                    eventComplete(minedBlocks >= requiredBlocks);
                    cancel();
                    return;
                }
                bossBar.setTitle(format(config.getString("bossbar.title-active", "&aMine as much stone! {time}"), remaining * 20));
                bossBar.setProgress(Math.max(0.0, Math.min(1.0, minedBlocks / (double) requiredBlocks)));
                remaining--;
            }
        };
        activeTask.runTaskTimer(plugin, 0L, 20L);
    }

    private void eventComplete(boolean success) {
        active = false;
        if (activeTask != null) {
            activeTask.cancel();
            activeTask = null;
        }
        bossBar.setProgress(Math.max(0.0, Math.min(1.0, minedBlocks / (double) requiredBlocks)));
        String msg = success ? config.getString("messages.success", "&aMine Event success!") : config.getString("messages.fail", "&cMine Event failed!");
        Bukkit.broadcastMessage(format(msg, 0));
        if (success) {
            sendConfiguredTitle("titles.success.title", "titles.success.subtitle");
            playConfiguredSound("sounds.success");
        } else {
            sendConfiguredTitle("titles.fail.title", "titles.fail.subtitle");
            playConfiguredSound("sounds.fail");
        }
        giveRewards(success ? "success" : "fail");
        removePickaxesFromOnlinePlayers();
        if (containerScanTask != null) {
            containerScanTask.cancel();
            containerScanTask = null;
        }
        pickaxeDb.set("event.expired", true);
        savePickaxeDb();
        participants.clear();
        scheduleCountdownTicks(intervalTicks);
    }

    private void giveRewards(String tier) {
        List<ItemStack> items = getTierItemsFromDb(tier);
        if (items.isEmpty()) return;
        String fullMessage = org.bukkit.ChatColor.translateAlternateColorCodes('&',
                config.getString("messages.inventory-full", "&cInventory full! Dropped your Mine Event reward at your feet."));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!participants.contains(p.getUniqueId())) continue;
            ItemStack reward = items.get(random.nextInt(items.size())).clone();
            HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(reward);
            if (!overflow.isEmpty()) {
                for (ItemStack extra : overflow.values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), extra);
                }
                p.sendMessage(fullMessage);
            }
        }
    }

    private boolean purgePickaxeFromPlayer(Player player) {
        boolean removed = false;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (isEventPickaxe(stack)) {
                player.getInventory().remove(stack);
                removed = true;
            }
        }
        for (ItemStack stack : player.getEnderChest().getContents()) {
            if (isEventPickaxe(stack)) {
                player.getEnderChest().remove(stack);
                removed = true;
            }
        }
        return removed;
    }

    private void scanPlayerForHiddenPickaxes(Player player) {
        try {
            boolean changed = false;
            org.bukkit.inventory.PlayerInventory inv = player.getInventory();
            // scan main inventory and offhand
            ItemStack[] contents = inv.getContents();
            for (int idx = 0; idx < contents.length; idx++) {
                ItemStack it = contents[idx];
                if (it == null) continue;
                ItemMeta meta = it.getItemMeta();
                if (meta instanceof BlockStateMeta) {
                    BlockStateMeta bsm = (BlockStateMeta) meta;
                    org.bukkit.block.BlockState state = bsm.getBlockState();
                    if (state instanceof ShulkerBox) {
                        ShulkerBox box = (ShulkerBox) state;
                        org.bukkit.inventory.Inventory boxInv = box.getInventory();
                        boolean removed = false;
                        for (int si = 0; si < boxInv.getSize(); si++) {
                            ItemStack inner = boxInv.getItem(si);
                            if (isEventPickaxe(inner)) {
                                boxInv.setItem(si, null);
                                removed = true;
                            }
                        }
                        if (removed) {
                            bsm.setBlockState(box);
                            it.setItemMeta(bsm);
                            changed = true;
                            player.sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from a shulker box in your inventory.");
                        }
                    }
                } else if (meta instanceof BundleMeta) {
                    BundleMeta bm = (BundleMeta) meta;
                    java.util.List<ItemStack> items = new ArrayList<>(bm.getItems());
                    boolean removed = items.removeIf(inner -> isEventPickaxe(inner));
                    if (removed) {
                        bm.setItems(items);
                        it.setItemMeta(bm);
                        changed = true;
                        player.sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from a bundle in your inventory.");
                    }
                }
            }
            // check offhand
            ItemStack off = inv.getItemInOffHand();
            if (off != null) {
                ItemMeta om = off.getItemMeta();
                if (om instanceof BlockStateMeta) {
                    BlockStateMeta bsm = (BlockStateMeta) om;
                    org.bukkit.block.BlockState state = bsm.getBlockState();
                    if (state instanceof ShulkerBox) {
                        ShulkerBox box = (ShulkerBox) state;
                        org.bukkit.inventory.Inventory boxInv = box.getInventory();
                        boolean removed = false;
                        for (int si = 0; si < boxInv.getSize(); si++) {
                            ItemStack inner = boxInv.getItem(si);
                            if (isEventPickaxe(inner)) {
                                boxInv.setItem(si, null);
                                removed = true;
                            }
                        }
                        if (removed) {
                            bsm.setBlockState(box);
                            off.setItemMeta(bsm);
                            changed = true;
                            player.sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from a shulker box in your offhand.");
                        }
                    }
                } else if (om instanceof BundleMeta) {
                    BundleMeta bm = (BundleMeta) om;
                    java.util.List<ItemStack> items = new ArrayList<>(bm.getItems());
                    boolean removed = items.removeIf(inner -> isEventPickaxe(inner));
                    if (removed) {
                        bm.setItems(items);
                        off.setItemMeta(bm);
                        changed = true;
                        player.sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from a bundle in your offhand.");
                    }
                }
            }

            if (changed) {
                try { player.updateInventory(); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private boolean containsEventPickaxe(ItemStack it) {
        if (it == null) return false;
        ItemMeta meta = it.getItemMeta();
        if (meta instanceof BlockStateMeta) {
            try {
                BlockStateMeta bsm = (BlockStateMeta) meta;
                org.bukkit.block.BlockState state = bsm.getBlockState();
                if (state instanceof ShulkerBox) {
                    ShulkerBox box = (ShulkerBox) state;
                    for (ItemStack inner : box.getInventory().getContents()) {
                        if (isEventPickaxe(inner)) return true;
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (meta instanceof BundleMeta) {
            try {
                BundleMeta bm = (BundleMeta) meta;
                for (ItemStack inner : bm.getItems()) {
                    if (isEventPickaxe(inner)) return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private boolean removeContainedPickaxeFromItemStack(ItemStack it) {
        if (it == null) return false;
        ItemMeta meta = it.getItemMeta();
        boolean changed = false;
        if (meta instanceof BlockStateMeta) {
            try {
                BlockStateMeta bsm = (BlockStateMeta) meta;
                org.bukkit.block.BlockState state = bsm.getBlockState();
                if (state instanceof ShulkerBox) {
                    ShulkerBox box = (ShulkerBox) state;
                    org.bukkit.inventory.Inventory boxInv = box.getInventory();
                    for (int si = 0; si < boxInv.getSize(); si++) {
                        ItemStack inner = boxInv.getItem(si);
                        if (isEventPickaxe(inner)) {
                            boxInv.setItem(si, null);
                            changed = true;
                        }
                    }
                    if (changed) {
                        bsm.setBlockState(box);
                        it.setItemMeta(bsm);
                    }
                }
            } catch (Throwable ignored) {}
        } else if (meta instanceof BundleMeta) {
            try {
                BundleMeta bm = (BundleMeta) meta;
                java.util.List<ItemStack> items = new ArrayList<>(bm.getItems());
                boolean removed = items.removeIf(inner -> isEventPickaxe(inner));
                if (removed) {
                    bm.setItems(items);
                    it.setItemMeta(bm);
                    changed = true;
                }
            } catch (Throwable ignored) {}
        }
        return changed;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent ev) {
        if (ev.getPlayer() instanceof Player) {
            scanPlayerForHiddenPickaxes((Player) ev.getPlayer());
        }
    }

    @EventHandler
    public void onPlayerDropImmediate(PlayerDropItemEvent ev) {
        try {
            org.bukkit.entity.Item dropped = ev.getItemDrop();
            ItemStack stack = dropped.getItemStack();
            if (removeContainedPickaxeFromItemStack(stack)) {
                dropped.setItemStack(stack);
                if (ev.getPlayer() != null) ev.getPlayer().sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from dropped item.");
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onEntityPickupImmediate(EntityPickupItemEvent ev) {
        if (!(ev.getEntity() instanceof Player)) return;
        Player p = (Player) ev.getEntity();
        try {
            org.bukkit.entity.Item itEnt = ev.getItem();
            ItemStack stack = itEnt.getItemStack();
            if (removeContainedPickaxeFromItemStack(stack)) {
                itEnt.setItemStack(stack);
                p.sendMessage(org.bukkit.ChatColor.RED + "Event pickaxe removed from picked-up item.");
            }
        } catch (Throwable ignored) {}
    }

    private void removePickaxesFromOnlinePlayers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (purgePickaxeFromPlayer(p)) {
                markPickaxeCleared(p.getUniqueId());
            }
        }
        savePickaxeDb();
    }

    private void createBossBar() {
        bossBar = Bukkit.createBossBar("Mine Event", BarColor.BLUE, BarStyle.SEGMENTED_20);
        bossBar.setVisible(true);
        updateBossBarPlayers();
    }

    private void updateBossBarPlayers() {
        if (bossBar == null) return;
        bossBar.removeAll();
        for (Player p : Bukkit.getOnlinePlayers()) {
            bossBar.addPlayer(p);
        }
    }

    private boolean isIgnored(World world) {
        return world == null || ignoredWorlds.contains(world.getName());
    }

    private void sendConfiguredTitle(String titlePath, String subtitlePath) {
        String rawTitle = config.getString(titlePath, "");
        String rawSub = config.getString(subtitlePath, "");
        String title = colorize(rawTitle);
        String sub = colorize(rawSub);
        if (title.isEmpty() && sub.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                p.sendTitle(title, sub, 10, 60, 10);
            } catch (Throwable ignored) {}
        }
    }

    private String colorize(String raw) {
        if (raw == null) return "";
        String step = org.bukkit.ChatColor.translateAlternateColorCodes('&', raw);
        step = replaceHex(step, HEX_PATTERN);
        step = replaceHex(step, HEX_PATTERN_ALT);
        return step;
    }

    private String replaceHex(String input, Pattern pattern) {
        Matcher m = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String hex = m.group(1);
            try {
                m.appendReplacement(sb, ChatColor.of("#" + hex).toString());
            } catch (IllegalArgumentException ex) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private void playConfiguredSound(String path) {
        String soundName = config.getString(path, "");
        if (soundName == null || soundName.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            playSoundFlexible(p, soundName);
        }
    }

    private ItemStack buildEventPickaxe() {
        ItemStack pick = new ItemStack(Material.NETHERITE_PICKAXE, 1);
        ItemMeta meta = pick.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.EFFICIENCY, 255, true);
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);

            String displayName = config.getString("pickaxe.name", "&bMine Event Pickaxe");
            if (displayName != null && !displayName.isEmpty()) {
                meta.setDisplayName(org.bukkit.ChatColor.translateAlternateColorCodes('&', displayName));
            }

            List<String> loreRaw = config.getStringList("pickaxe.lore");
            List<String> lore = new ArrayList<>();
            if (loreRaw == null || loreRaw.isEmpty()) {
                lore.add(org.bukkit.ChatColor.translateAlternateColorCodes('&', "&7Special event tool"));
            } else {
                for (String line : loreRaw) {
                    lore.add(org.bukkit.ChatColor.translateAlternateColorCodes('&', line));
                }
            }
            meta.setLore(lore);

            meta.getPersistentDataContainer().set(pickaxeKey, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            pick.setItemMeta(meta);
        }
        return pick;
    }

    private boolean isEventPickaxe(ItemStack stack) {
        if (stack == null) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;
        Byte flag = meta.getPersistentDataContainer().get(pickaxeKey, org.bukkit.persistence.PersistentDataType.BYTE);
        return flag != null && flag == (byte) 1;
    }

    private boolean isContainerLikeItem(ItemStack item) {
        if (item == null) return false;
        if (item.getType() == Material.BUNDLE) return true;
        ItemMeta meta = item.getItemMeta();
        return meta instanceof BlockStateMeta;
    }

    private void resetPickaxeSession() {
        pickaxeDb.set("event.expired", true);
        pickaxeDb.set("event.recipients", null);
        savePickaxeDb();
    }

    private void recordPickaxeHolder(java.util.UUID uuid) {
        String path = "event.recipients." + uuid;
        pickaxeDb.set(path, false);
    }

    private void markPickaxeCleared(java.util.UUID uuid) {
        String path = "event.recipients." + uuid;
        if (pickaxeDb.get(path) != null) {
            pickaxeDb.set(path, true);
        }
    }

    private void savePickaxeDb() {
        try {
            pickaxeDb.save(pickaxeDbFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save mine_event_pickaxe.yml: " + e.getMessage());
        }
    }

    private void giveEventPickaxe() {
        ItemStack pick = buildEventPickaxe();
        for (Player p : Bukkit.getOnlinePlayers()) {
            HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(pick.clone());
            if (!overflow.isEmpty()) {
                for (ItemStack extra : overflow.values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), extra);
                }
                p.sendMessage(org.bukkit.ChatColor.RED + "Inventory full! Dropped your Mine Event pickaxe at your feet.");
            }
            recordPickaxeHolder(p.getUniqueId());
        }
        savePickaxeDb();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (bossBar != null) bossBar.addPlayer(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (purgePickaxeFromPlayer(event.getPlayer())) {
            markPickaxeCleared(event.getPlayer().getUniqueId());
            savePickaxeDb();
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!active) return;
        if (event.isCancelled()) return;
        if (isIgnored(event.getBlock().getWorld())) return;
        if (!countedBlocks.contains(event.getBlock().getType())) return;
        ItemStack tool = event.getPlayer().getInventory().getItemInMainHand();
        boolean isEventTool = isEventPickaxe(tool);
        minedBlocks++;
        participants.add(event.getPlayer().getUniqueId());
        if (isEventTool) {
            event.setDropItems(false);
        }
        bossBar.setProgress(Math.max(0.0, Math.min(1.0, minedBlocks / (double) requiredBlocks)));
        if (minedBlocks >= requiredBlocks) {
            eventComplete(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean isPick = isEventPickaxe(current) || isEventPickaxe(cursor);
        org.bukkit.inventory.Inventory top = event.getView().getTopInventory();
        org.bukkit.inventory.Inventory clicked = event.getClickedInventory();
        if (isPick) {
            // Disallow placing into non-player inventories or shift-moving into top inventory
            if ((clicked != null && clicked.getType() != org.bukkit.event.inventory.InventoryType.PLAYER) || (event.isShiftClick() && top != null && top.getType() != org.bukkit.event.inventory.InventoryType.PLAYER)) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in containers.");
                }
                return;
            }

            // Prevent placing pickaxe into bundle / shulker (container-like) by cursor/current interactions
            if ((isEventPickaxe(cursor) && isContainerLikeItem(current)) || (isEventPickaxe(current) && isContainerLikeItem(cursor))) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in bundles or shulker boxes.");
                }
                return;
            }

            // Prevent number-key hotbar swaps into container-like targets
            if (event.getClick() == ClickType.NUMBER_KEY) {
                int hotbarButton = event.getHotbarButton();
                ItemStack hotbarItem = event.getWhoClicked().getInventory().getItem(hotbarButton);
                if (isEventPickaxe(hotbarItem) && isContainerLikeItem(current)) {
                    event.setCancelled(true);
                    if (event.getWhoClicked() instanceof Player p) {
                        p.sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in bundles or shulker boxes.");
                    }
                    return;
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        ItemStack old = event.getOldCursor();
        if (!isEventPickaxe(old)) return;
        // Cancel if any dragged slot is outside player inventory or would place into a container-like item
        org.bukkit.inventory.Inventory top = event.getView().getTopInventory();
        int topSize = top == null ? 0 : top.getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in containers.");
                }
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        ItemStack stack = event.getItem();
        if (isEventPickaxe(stack) || containsEventPickaxe(stack)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!active) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        Player p = event.getPlayer();
        ItemStack main = p.getInventory().getItemInMainHand();
        ItemStack off = p.getInventory().getItemInOffHand();
        if ((isEventPickaxe(main) && isContainerLikeItem(off)) || (isEventPickaxe(off) && isContainerLikeItem(main))) {
            event.setCancelled(true);
            p.sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in bundles or shulker boxes.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (!active) return;
        ItemStack main = event.getMainHandItem();
        ItemStack off = event.getOffHandItem();
        if ((isEventPickaxe(main) && isContainerLikeItem(off)) || (isEventPickaxe(off) && isContainerLikeItem(main))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(org.bukkit.ChatColor.RED + "You cannot store the event pickaxe in bundles or shulker boxes.");
        }
    }

    private String format(String raw, long ticks) {
        if (raw == null) raw = "";
        long seconds = ticks / 20;
        long minutes = seconds / 60;
        long remSeconds = seconds % 60;
        String time = (minutes > 0 ? minutes + "m " : "") + remSeconds + "s";
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', raw.replace("{time}", time));
    }

    private BarStyle parseStyle(String style) {
        try {
            return BarStyle.valueOf(style.toUpperCase());
        } catch (Exception e) {
            return BarStyle.SEGMENTED_20;
        }
    }

    private BarColor randomColor() {
        BarColor[] colors = BarColor.values();
        return colors[random.nextInt(colors.length)];
    }

    private void playSoundAll(String soundName) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            playSoundFlexible(p, soundName);
        }
    }

    private void playSoundFlexible(Player player, String soundName) {
        if (soundName == null || soundName.isEmpty()) return;
        try {
            Sound s = Sound.valueOf(soundName.toUpperCase());
            player.playSound(player.getLocation(), s, 1.0f, 1.0f);
            return;
        } catch (IllegalArgumentException ignored) {
            // fallback to namespaced string
        }
        player.playSound(player.getLocation(), soundName, 1.0f, 1.0f);
    }

    private void rollRequiredBlocks() {
        if (!requiredBlockPool.isEmpty()) {
            requiredBlocks = Math.max(1, requiredBlockPool.get(random.nextInt(requiredBlockPool.size())));
        } else {
            requiredBlocks = baseRequiredBlocks;
        }
    }

    // GUI/db helpers
    public String getGuiString(String path, String def) {
        return config.getString(path, def);
    }

    public List<String> getGuiLore(String path, List<String> def) {
        List<String> list = config.getStringList(path);
        return list == null || list.isEmpty() ? def : list;
    }

    public List<ItemStack> getTierItemsFromDb(String tier) {
        List<ItemStack> list = (List<ItemStack>) lootDb.getList("tiers." + tier);
        if (list == null) return new ArrayList<>();
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack item : list) {
            if (item != null) copy.add(item.clone());
        }
        return copy;
    }

    public void saveTierItemsToDb(String tier, List<ItemStack> items) {
        lootDb.set("tiers." + tier, items);
        saveLootDb();
    }

    private void saveLootDb() {
        try {
            lootDb.save(lootDbFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save mine_event.db: " + e.getMessage());
        }
    }
}
