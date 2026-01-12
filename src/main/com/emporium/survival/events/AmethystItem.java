package com.emporium.survival.events;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.Particle;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID; // Import UUID
import java.util.concurrent.ConcurrentHashMap;

public final class AmethystItem {

    private static NamespacedKey EXPIRY_KEY;
    private static NamespacedKey CUSTOM_EFFICIENCY_KEY;
    private static NamespacedKey UUID_KEY; // New Key for Unique ID
    private static NamespacedKey OWNER_KEY; // Owner UUID for online-time countdown
    private static NamespacedKey REMAINING_KEY; // Remaining milliseconds
    private static JavaPlugin plugin;

    private static Material material = Material.NETHERITE_PICKAXE;
    private static String displayName = ChatColor.LIGHT_PURPLE + "AMETHYST PICKAXE";
    private static int durationDays = 3;
    private static int customEfficiency = 26;
    private static int breaksBlocks = 9;

    // Per-item overrides
    private static Material axeMaterial = Material.NETHERITE_AXE;
    private static String axeDisplayName = ChatColor.LIGHT_PURPLE + "AMETHYST AXE";
    private static int axeDurationDays = 3;
    private static int axeCustomEfficiency = 26;
    private static int axeBreaksBlocks = 0;

    private static Material shovelMaterial = Material.NETHERITE_SHOVEL;
    private static String shovelDisplayName = ChatColor.LIGHT_PURPLE + "AMETHYST SHOVEL";
    private static int shovelDurationDays = 3;
    private static int shovelCustomEfficiency = 26;
    private static int shovelBreaksBlocks = 9;
    private static boolean hideEnchants = true;
    private static java.util.List<String> ignoredWorlds = java.util.Collections.emptyList();
    private static Set<Material> ignoredMaterials = new HashSet<>();
    private static Set<Material> axeAllowed = new HashSet<>();
    private static Set<Material> shovelAllowed = new HashSet<>();

    // Track when each online player's items were last updated
    private static final java.util.Map<UUID, Long> playerLastUpdate = new ConcurrentHashMap<>();

    private AmethystItem() {
    }

    public static void init(JavaPlugin pluginInstance) {
        plugin = pluginInstance;
        EXPIRY_KEY = new NamespacedKey(plugin, "amethyst_expiry_time");
        CUSTOM_EFFICIENCY_KEY = new NamespacedKey(plugin, "amethyst_custom_efficiency");
        UUID_KEY = new NamespacedKey(plugin, "amethyst_uuid"); // Initialize UUID Key
        OWNER_KEY = new NamespacedKey(plugin, "amethyst_owner"); // Initialize Owner Key
        REMAINING_KEY = new NamespacedKey(plugin, "amethyst_remaining"); // Initialize Remaining Time Key

        // Save default config files to data folder if they don't exist
        try {
            plugin.saveResource("amethyst/pickaxe.yml", false);
        } catch (Exception ignored) {
        }
        try {
            plugin.saveResource("amethyst/axe.yml", false);
        } catch (Exception ignored) {
        }
        try {
            plugin.saveResource("amethyst/shovel.yml", false);
        } catch (Exception ignored) {
        }

        reloadConfig();
        // start periodic lore updater
        startLoreUpdater();
    }

    // Call this in your Main class onDisable() to prevent ghost tasks
    public static void shutdown() {
        if (loreTask != null) {
            loreTask.cancel();
            loreTask = null;
        }
    }

    public static void reloadConfig() {
        if (plugin == null)
            return;
        FileConfiguration cfg = null;

        // Try to load from data folder first
        File pickaxeFile = new File(plugin.getDataFolder(), "amethyst/pickaxe.yml");
        if (pickaxeFile.exists()) {
            cfg = YamlConfiguration.loadConfiguration(pickaxeFile);
        } else {
            // Fall back to JAR resource
            try {
                InputStream is = plugin.getResource("amethyst/pickaxe.yml");
                if (is != null) {
                    cfg = YamlConfiguration.loadConfiguration(new InputStreamReader(is, StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
        }

        if (cfg == null)
            cfg = plugin.getConfig();
        material = Material.matchMaterial(cfg.getString("amethyst_pickaxe.material", "NETHERITE_PICKAXE"));
        if (material == null)
            material = Material.NETHERITE_PICKAXE;
        displayName = ChatColor.translateAlternateColorCodes('&',
                cfg.getString("amethyst_pickaxe.name", "&dAMETHYST PICKAXE"));
        durationDays = cfg.getInt("amethyst_pickaxe.duration_days", 3);
        customEfficiency = cfg.getInt("amethyst_pickaxe.custom_efficiency", 26);
        breaksBlocks = cfg.getInt("amethyst_pickaxe.breaks_blocks", 9);
        hideEnchants = cfg.getBoolean("amethyst_pickaxe.hide_enchants", true);
        ignoredWorlds = cfg.getStringList("amethyst_pickaxe.ignored_worlds");
        java.util.List<String> cfgIgnored = cfg.getStringList("amethyst_pickaxe.ignored_blocks");
        java.util.List<String> cfgUnbreakable = cfg.getStringList("amethyst_pickaxe.unbreakable_blocks");
        ignoredMaterials.clear();

        if (cfgIgnored != null) {
            ignoredMaterials.addAll(cfgIgnored.stream().map(String::toUpperCase).map(Material::matchMaterial)
                    .filter(m -> m != null).collect(Collectors.toSet()));
        }
        if (cfgUnbreakable != null) {
            ignoredMaterials.addAll(cfgUnbreakable.stream().map(String::toUpperCase).map(Material::matchMaterial)
                    .filter(m -> m != null).collect(Collectors.toSet()));
        }

        axeAllowed.clear();
        shovelAllowed.clear();
        java.util.List<String> cfgAxe = cfg.getStringList("amethyst_pickaxe.axe_allowed_blocks");
        java.util.List<String> cfgShovel = cfg.getStringList("amethyst_pickaxe.shovel_allowed_blocks");

        try {
            InputStream ais = plugin.getResource("amethyst/axe.yml");
            if (ais != null) {
                FileConfiguration aCfg = YamlConfiguration
                        .loadConfiguration(new InputStreamReader(ais, StandardCharsets.UTF_8));
                axeMaterial = Material.matchMaterial(aCfg.getString("amethyst_axe.material", axeMaterial.name()));
                if (axeMaterial == null)
                    axeMaterial = Material.NETHERITE_AXE;
                axeDisplayName = ChatColor.translateAlternateColorCodes('&',
                        aCfg.getString("amethyst_axe.name", axeDisplayName));
                axeDurationDays = aCfg.getInt("amethyst_axe.duration_days", axeDurationDays);
                axeCustomEfficiency = aCfg.getInt("amethyst_axe.custom_efficiency", axeCustomEfficiency);
                axeBreaksBlocks = aCfg.getInt("amethyst_axe.breaks_blocks", axeBreaksBlocks);
                java.util.List<String> aList = aCfg.getStringList("amethyst_axe.axe_allowed_blocks");
                if (aList != null && !aList.isEmpty())
                    cfgAxe = aList;
            }
        } catch (Throwable ignored) {
        }
        try {
            InputStream sis = plugin.getResource("amethyst/shovel.yml");
            if (sis != null) {
                FileConfiguration sCfg = YamlConfiguration
                        .loadConfiguration(new InputStreamReader(sis, StandardCharsets.UTF_8));
                shovelMaterial = Material
                        .matchMaterial(sCfg.getString("amethyst_shovel.material", shovelMaterial.name()));
                if (shovelMaterial == null)
                    shovelMaterial = Material.NETHERITE_SHOVEL;
                shovelDisplayName = ChatColor.translateAlternateColorCodes('&',
                        sCfg.getString("amethyst_shovel.name", shovelDisplayName));
                shovelDurationDays = sCfg.getInt("amethyst_shovel.duration_days", shovelDurationDays);
                shovelCustomEfficiency = sCfg.getInt("amethyst_shovel.custom_efficiency", shovelCustomEfficiency);
                shovelBreaksBlocks = sCfg.getInt("amethyst_shovel.breaks_blocks", shovelBreaksBlocks);
                java.util.List<String> sList = sCfg.getStringList("amethyst_shovel.shovel_allowed_blocks");
                if (sList != null && !sList.isEmpty())
                    cfgShovel = sList;
            }
        } catch (Throwable ignored) {
        }
        if (cfgAxe == null || cfgAxe.isEmpty()) {
            cfgAxe = java.util.List.of("OAK_LOG", "BIRCH_LOG", "SPRUCE_LOG", "JUNGLE_LOG", "ACACIA_LOG", "DARK_OAK_LOG",
                    "MANGROVE_LOG", "CRIMSON_STEM", "WARPED_STEM", "STRIPPED_OAK_LOG", "STRIPPED_BIRCH_LOG",
                    "STRIPPED_SPRUCE_LOG", "STRIPPED_JUNGLE_LOG", "STRIPPED_ACACIA_LOG", "STRIPPED_DARK_OAK_LOG",
                    "STRIPPED_MANGROVE_LOG");
        }
        if (cfgShovel == null || cfgShovel.isEmpty()) {
            cfgShovel = java.util.List.of("DIRT", "GRASS_BLOCK", "COARSE_DIRT", "PODZOL", "SAND", "GRAVEL", "SOUL_SAND",
                    "MYCELIUM");
        }
        for (String s : cfgAxe) {
            try {
                Material m = Material.matchMaterial(s.toUpperCase());
                if (m != null)
                    axeAllowed.add(m);
            } catch (Throwable ignored) {
            }
        }
        for (String s : cfgShovel) {
            try {
                Material m = Material.matchMaterial(s.toUpperCase());
                if (m != null)
                    shovelAllowed.add(m);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void break3x3(Block center, Player player) {
        if (plugin == null || center == null || player == null)
            return;
        String worldName = player.getWorld().getName();
        if (ignoredWorlds != null && ignoredWorlds.contains(worldName))
            return;

        org.bukkit.util.Vector eye = player.getEyeLocation().toVector();
        org.bukkit.util.Vector blk = center.getLocation().add(0.5, 0.5, 0.5).toVector();
        org.bukkit.util.Vector diff = blk.clone().subtract(eye);
        double ax = Math.abs(diff.getX());
        double ay = Math.abs(diff.getY());
        double az = Math.abs(diff.getZ());

        int axis;
        if (ax >= ay && ax >= az)
            axis = 0;
        else if (ay >= ax && ay >= az)
            axis = 1;
        else
            axis = 2;

        boolean brokeAny = false;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                Block target;
                if (axis == 0)
                    target = center.getRelative(0, a, b);
                else if (axis == 1)
                    target = center.getRelative(a, 0, b);
                else
                    target = center.getRelative(a, b, 0);

                if (target == null)
                    continue;
                Material tMat = target.getType();
                if (tMat == Material.AIR)
                    continue;
                if (isIgnoredMaterial(tMat))
                    continue;

                ItemStack held = player.getInventory().getItemInMainHand();
                if (held != null && held.getType().toString().endsWith("_SHOVEL") && !shovelAllowed.isEmpty()) {
                    if (!shovelAllowed.contains(tMat))
                        continue;
                }
                brokeAny = true;
                try {
                    org.bukkit.Location spawnLoc = target.getLocation().add(0.5, 0.5, 0.5);
                    safeBreak(target, player);
                    try {
                        player.getWorld().spawnParticle(Particle.DRAGON_BREATH, spawnLoc, 8, 0.2, 0.2, 0.2, 0.02);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }

                try {
                    ItemStack tool = player.getInventory().getItemInMainHand();
                    if (tool != null) {
                        try {
                            tool.damage(1, player);
                        } catch (NoSuchMethodError | UnsupportedOperationException ex) {
                            ItemMeta tmeta = tool.getItemMeta();
                            if (tmeta instanceof Damageable) {
                                Damageable d = (Damageable) tmeta;
                                d.setDamage(d.getDamage() + 1);
                                tool.setItemMeta((ItemMeta) d);
                                try {
                                    short max = tool.getType().getMaxDurability();
                                    if (d.getDamage() >= max) {
                                        player.getInventory().setItemInMainHand(null);
                                        try {
                                            player.getWorld().playSound(player.getLocation(), "entity.item.break", 0.8f,
                                                    1.0f);
                                        } catch (Throwable ignored) {
                                        }
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (brokeAny) {
            try {
                player.getWorld().playSound(player.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void breakTree(Block start, Player player) {
        if (start == null || player == null)
            return;
        Material startMat = start.getType();
        if (!axeAllowed.contains(startMat))
            return;
        java.util.Deque<Block> dq = new java.util.ArrayDeque<>();
        java.util.Set<Block> toBreak = new java.util.HashSet<>();
        dq.add(start);
        while (!dq.isEmpty() && toBreak.size() < 2000) {
            Block b = dq.removeFirst();
            if (b == null)
                continue;
            if (toBreak.contains(b))
                continue;
            Material m = b.getType();
            if (!axeAllowed.contains(m))
                continue;
            toBreak.add(b);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0)
                            continue;
                        try {
                            Block nb = b.getRelative(dx, dy, dz);
                            if (nb != null && !toBreak.contains(nb))
                                dq.add(nb);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
        if (toBreak.isEmpty())
            return;
        boolean brokeAny = false;
        for (Block b : toBreak) {
            try {
                org.bukkit.Location spawnLoc = b.getLocation().add(0.5, 0.5, 0.5);
                safeBreak(b, player);
                try {
                    player.getWorld().spawnParticle(Particle.DRAGON_BREATH, spawnLoc, 6, 0.2, 0.2, 0.2, 0.02);
                } catch (Throwable ignored) {
                }
                brokeAny = true;
            } catch (Throwable ignored) {
            }
        }
        try {
            ItemStack tool = player.getInventory().getItemInMainHand();
            if (tool != null) {
                try {
                    tool.damage(toBreak.size(), player);
                } catch (Throwable ex) {
                    ItemMeta tmeta = tool.getItemMeta();
                    if (tmeta instanceof Damageable) {
                        Damageable d = (Damageable) tmeta;
                        d.setDamage(d.getDamage() + toBreak.size());
                        tool.setItemMeta((ItemMeta) d);
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        if (brokeAny) {
            try {
                player.getWorld().playSound(player.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isIgnoredMaterial(Material m) {
        if (m == null)
            return true;
        return ignoredMaterials.contains(m);
    }

    // Safely break a block while firing a BlockBreakEvent so other plugins (eg.
    // SmartSpawner)
    // can intercept and manage drops/stacks. Respects cancellation and dropItems
    // flag.
    private static void safeBreak(Block target, Player player) {
        if (target == null || player == null)
            return;
        String key = locationKey(target);
        processingBlocks.add(key);
        org.bukkit.event.block.BlockBreakEvent ev = new org.bukkit.event.block.BlockBreakEvent(target, player);
        try {
            org.bukkit.Bukkit.getPluginManager().callEvent(ev);
        } catch (Throwable ignored) {
        } finally {
            // ensure we always remove the processing marker after event dispatch
            processingBlocks.remove(key);
        }
        if (ev.isCancelled())
            return;
        try {
            if (!ev.isDropItems()) {
                // Other plugin already handled drops; just remove the block
                target.setType(org.bukkit.Material.AIR);
            } else {
                try {
                    target.breakNaturally(player.getInventory().getItemInMainHand());
                } catch (NoSuchMethodError e) {
                    target.breakNaturally();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final java.util.Set<String> processingBlocks = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static String locationKey(Block b) {
        if (b == null)
            return "";
        org.bukkit.Location l = b.getLocation();
        return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }

    public static boolean isProcessing(Block b) {
        if (b == null)
            return false;
        return processingBlocks.contains(locationKey(b));
    }

    // Track player logout times so we can "pause" item timers while player is
    // offline
    private static final java.util.Map<UUID, Long> lastLogout = new ConcurrentHashMap<>();

    public static void recordLogout(UUID player, long timestamp) {
        if (player == null)
            return;
        lastLogout.put(player, timestamp);
    }

    public static Long popLogout(UUID player) {
        if (player == null)
            return null;
        return lastLogout.remove(player);
    }

    public static void applyOfflinePause(org.bukkit.entity.Player player, long offlineMillis) {
        if (player == null || offlineMillis <= 0)
            return;
        try {
            // iterate main inventory
            org.bukkit.inventory.PlayerInventory inv = player.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (!isAmethystItem(it))
                    continue;
                ItemMeta meta = it.getItemMeta();
                Long expiry = readExpiry(meta);
                if (expiry == null)
                    continue;
                writeExpiry(meta, expiry + offlineMillis);
                it.setItemMeta(meta);
                inv.setItem(i, it);
            }
            // offhand
            ItemStack off = inv.getItemInOffHand();
            if (isAmethystItem(off)) {
                ItemMeta offMeta = off.getItemMeta();
                Long expiryOff = readExpiry(offMeta);
                if (expiryOff != null) {
                    writeExpiry(offMeta, expiryOff + offlineMillis);
                    off.setItemMeta(offMeta);
                    inv.setItemInOffHand(off);
                }
            }
            // ender chest
            org.bukkit.inventory.Inventory ender = player.getEnderChest();
            if (ender != null) {
                boolean changed = false;
                for (int i = 0; i < ender.getSize(); i++) {
                    ItemStack it = ender.getItem(i);
                    if (!isAmethystItem(it))
                        continue;
                    ItemMeta meta = it.getItemMeta();
                    Long expiry = readExpiry(meta);
                    if (expiry == null)
                        continue;
                    writeExpiry(meta, expiry + offlineMillis);
                    it.setItemMeta(meta);
                    ender.setItem(i, it);
                    changed = true;
                }
                if (changed) {
                    try {
                        player.updateInventory();
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isAxeAllowed(Material m) {
        if (m == null)
            return false;
        if (isIgnoredMaterial(m))
            return false;
        if (axeAllowed.isEmpty())
            return true;
        return axeAllowed.contains(m);
    }

    public static boolean isShovelAllowed(Material m) {
        if (m == null)
            return false;
        if (isIgnoredMaterial(m))
            return false;
        if (shovelAllowed.isEmpty())
            return true;
        return shovelAllowed.contains(m);
    }

    // --- helper to add unique ID ---
    private static void applyUniqueId(ItemMeta meta) {
        if (meta == null)
            return;
        // Assign a random UUID to ensure this item never stacks with another
        meta.getPersistentDataContainer().set(UUID_KEY, PersistentDataType.STRING, UUID.randomUUID().toString());
    }

    public static ItemStack createPickaxe() {
        ItemStack pick = new ItemStack(material);
        ItemMeta meta = pick.getItemMeta();
        if (meta == null)
            return pick;

        meta.setDisplayName(displayName);

        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (eff != null)
            meta.addEnchant(eff, 5, true);
        if (unb != null)
            meta.addEnchant(unb, 3, true);
        if (mend != null)
            meta.addEnchant(mend, 1, true);

        long durationMillis = durationDays * 24L * 60L * 60L * 1000L;

        writeRemaining(meta, durationMillis); // Store remaining time
        applyUniqueId(meta); // Applying UUID
        // Note: owner is set when item is given to player

        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, customEfficiency);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Breaks " + breaksBlocks + " Blocks at Once");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(durationMillis));
        lore.add("");
        List<String> attr = List.of(ChatColor.BLUE + "+" + customEfficiency + " Mining Efficiency");
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants)
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        pick.setItemMeta(meta);
        return pick;
    }

    public static ItemStack createShovel() {
        ItemStack shovel = new ItemStack(shovelMaterial);
        ItemMeta meta = shovel.getItemMeta();
        if (meta == null)
            return shovel;
        meta.setDisplayName(shovelDisplayName);

        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (eff != null)
            meta.addEnchant(eff, 5, true);
        if (unb != null)
            meta.addEnchant(unb, 3, true);
        if (mend != null)
            meta.addEnchant(mend, 1, true);

        long durationMillis = shovelDurationDays * 24L * 60L * 60L * 1000L;

        writeRemaining(meta, durationMillis);
        applyUniqueId(meta);

        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, customEfficiency);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Breaks " + shovelBreaksBlocks + " Blocks Per Break");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(durationMillis));
        lore.add("");
        List<String> attr = List.of(ChatColor.BLUE + "+" + shovelCustomEfficiency + " Mining Efficiency");
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants)
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        shovel.setItemMeta(meta);
        return shovel;
    }

    public static ItemStack createAxe() {
        ItemStack axe = new ItemStack(axeMaterial);
        ItemMeta meta = axe.getItemMeta();
        if (meta == null)
            return axe;
        meta.setDisplayName(axeDisplayName);

        Enchantment silk = findEnchant("SILK_TOUCH");
        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (silk != null)
            meta.addEnchant(silk, 1, true);
        if (eff != null)
            meta.addEnchant(eff, 5, true);
        if (unb != null)
            meta.addEnchant(unb, 3, true);
        if (mend != null)
            meta.addEnchant(mend, 1, true);

        long durationMillis = axeDurationDays * 24L * 60L * 60L * 1000L;

        writeRemaining(meta, durationMillis);
        applyUniqueId(meta);

        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, axeCustomEfficiency);

        List<String> lore = new ArrayList<>();
        if (axeBreaksBlocks > 0)
            lore.add(ChatColor.GRAY + "Breaks " + axeBreaksBlocks + " Blocks at Once");
        else
            lore.add(ChatColor.GRAY + "Breaks Trees Instantly");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(durationMillis));
        lore.add("");
        List<String> attr = List.of(ChatColor.BLUE + "+" + axeCustomEfficiency + " Mining Efficiency");
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants)
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        axe.setItemMeta(meta);
        return axe;
    }

    private static Enchantment findEnchant(String... names) {
        if (names == null)
            return null;
        for (String n : names) {
            if (n == null)
                continue;
            Enchantment e = Enchantment.getByName(n);
            if (e != null)
                return e;
            try {
                NamespacedKey key = NamespacedKey.minecraft(n.toLowerCase());
                e = Enchantment.getByKey(key);
                if (e != null)
                    return e;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static boolean hasExpired(ItemStack item) {
        if (item == null || item.getItemMeta() == null)
            return false;
        Long expiry = readExpiry(item.getItemMeta());
        if (expiry == null)
            return false;
        return System.currentTimeMillis() >= expiry;
    }

    public static boolean isAmethystItem(ItemStack item) {
        if (item == null || item.getItemMeta() == null)
            return false;
        Integer v = item.getItemMeta().getPersistentDataContainer().get(CUSTOM_EFFICIENCY_KEY,
                PersistentDataType.INTEGER);
        return v != null;
    }

    public static void updateItemLore(ItemStack item) {
        if (item == null || item.getItemMeta() == null)
            return;
        ItemMeta meta = item.getItemMeta();
        Long remaining = readRemaining(meta);
        Integer eff = meta.getPersistentDataContainer().get(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER);
        if (remaining == null || eff == null)
            return;

        List<String> lore = new ArrayList<>();
        // Reconstruct lore based on type (simple heuristic or store type in NBT)
        // Since we are inside generic update, assume breaksBlocks global unless we
        // store specific block count in NBT
        // For simplicity, we just use the global variables. For perfect accuracy, you
        // might want to store "max_breaks" in NBT too.

        String matName = item.getType().name();
        if (matName.contains("AXE") && !matName.contains("PICKAXE")) {
            if (axeBreaksBlocks > 0)
                lore.add(ChatColor.GRAY + "Breaks " + axeBreaksBlocks + " Blocks at Once");
            else
                lore.add(ChatColor.GRAY + "Breaks Trees Instantly");
        } else if (matName.contains("SHOVEL")) {
            lore.add(ChatColor.GRAY + "Breaks " + shovelBreaksBlocks + " Blocks Per Break");
        } else {
            lore.add(ChatColor.GRAY + "Breaks " + breaksBlocks + " Blocks at Once");
        }

        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(remaining));
        lore.add("");
        List<String> attr = List.of(ChatColor.BLUE + "+" + eff + " Mining Efficiency");
        lore.addAll(attr);
        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    private static BukkitTask loreTask = null;

    private static void startLoreUpdater() {
        if (plugin == null)
            return;
        if (loreTask != null) {
            loreTask.cancel(); // Cancel old task if exists
        }
        if (plugin instanceof com.emporium.survival.EmporiumSurvival) {
            loreTask = ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter().runTaskTimer(() -> {
                long now = System.currentTimeMillis();

                // Process each online player's items
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID owner = p.getUniqueId();

                    // Calculate elapsed time since last update for this player
                    long lastUpdate = playerLastUpdate.getOrDefault(owner, now);
                    long elapsed = now - lastUpdate;
                    playerLastUpdate.put(owner, now);

                    // Update items in player's inventory
                    updatePlayerItems(p, p.getInventory(), elapsed);

                    // Update items in player's ender chest
                    org.bukkit.inventory.Inventory ender = p.getEnderChest();
                    if (ender != null) {
                        updateContainerItems(ender, owner, elapsed, p);
                    }
                }
            }, 20L * 60L, 20L * 60L); // Run every minute
        } else {
            // Fallback
            loreTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                long now = System.currentTimeMillis();
                // ... same logic ...
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID owner = p.getUniqueId();
                    long lastUpdate = playerLastUpdate.getOrDefault(owner, now);
                    long elapsed = now - lastUpdate;
                    playerLastUpdate.put(owner, now);
                    updatePlayerItems(p, p.getInventory(), elapsed);
                    org.bukkit.inventory.Inventory ender = p.getEnderChest();
                    if (ender != null) {
                        updateContainerItems(ender, owner, elapsed, p);
                    }
                }
            }, 20L * 60L, 20L * 60L);
        }
    }

    // Helper method to update items in player inventory
    private static void updatePlayerItems(Player p, PlayerInventory inv, long elapsed) {
        if (inv == null)
            return;
        boolean changed = false;

        // Update main inventory
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (!isAmethystItem(it))
                continue;

            if (decreaseRemainingTime(it, elapsed, p.getUniqueId())) {
                // Item expired
                inv.setItem(i, null);
                try {
                    p.getWorld().playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            } else {
                // Update lore
                updateItemLore(it);
                inv.setItem(i, it);
            }
            changed = true;
        }

        // Update offhand
        ItemStack off = inv.getItemInOffHand();
        if (isAmethystItem(off)) {
            if (decreaseRemainingTime(off, elapsed, p.getUniqueId())) {
                inv.setItemInOffHand(null);
                try {
                    p.getWorld().playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            } else {
                updateItemLore(off);
                inv.setItemInOffHand(off);
            }
            changed = true;
        }

        if (changed) {
            try {
                p.updateInventory();
            } catch (Throwable ignored) {
            }
        }
    }

    // Helper method to update items in containers (ender chest)
    private static void updateContainerItems(org.bukkit.inventory.Inventory container, UUID owner, long elapsed,
            Player p) {
        if (container == null)
            return;
        boolean changed = false;

        for (int i = 0; i < container.getSize(); i++) {
            ItemStack it = container.getItem(i);
            if (!isAmethystItem(it))
                continue;

            if (decreaseRemainingTime(it, elapsed, owner)) {
                // Item expired
                container.setItem(i, null);
                if (p != null) {
                    try {
                        p.getWorld().playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                // Update lore
                updateItemLore(it);
                container.setItem(i, it);
            }
            changed = true;
        }

        if (changed && p != null) {
            try {
                p.updateInventory();
            } catch (Throwable ignored) {
            }
        }
    }

    // Decrease remaining time and return true if item expired
    private static boolean decreaseRemainingTime(ItemStack item, long elapsed, UUID expectedOwner) {
        if (item == null)
            return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return false;

        UUID owner = readOwner(meta);
        Long remaining = readRemaining(meta);

        // If no owner set, set it now (for old items or items created before owner
        // tracking)
        if (owner == null && expectedOwner != null) {
            writeOwner(meta, expectedOwner);
            owner = expectedOwner;
            item.setItemMeta(meta);
        }

        // Only decrease if owner matches
        if (owner != null && !owner.equals(expectedOwner)) {
            return false; // Different owner, don't update
        }

        if (remaining == null)
            return false;

        long newRemaining = remaining - elapsed;
        if (newRemaining <= 0) {
            return true; // Item expired
        }

        writeRemaining(meta, newRemaining);
        item.setItemMeta(meta);
        return false;
    }

    // FIXED: Only read safe values. If corrupted (0 or negative), return null to
    // avoid instant delete.
    private static Long readExpiry(ItemMeta meta) {
        if (meta == null)
            return null;
        try {
            Long l = meta.getPersistentDataContainer().get(EXPIRY_KEY, PersistentDataType.LONG);
            if (l != null) {
                if (l <= 0)
                    return null; // safety check
                if (l < 1_000_000_000_000L)
                    return l * 1000L;
                return l;
            }
        } catch (Throwable ignored) {
        }

        // Fallback for old items only
        try {
            String s = meta.getPersistentDataContainer().get(EXPIRY_KEY, PersistentDataType.STRING);
            if (s != null) {
                try {
                    long parsed = Long.parseLong(s);
                    if (parsed <= 0)
                        return null;
                    if (parsed < 1_000_000_000_000L)
                        return parsed * 1000L;
                    return parsed;
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // FIXED: Only write LONG. Do not double-write String.
    private static void writeExpiry(ItemMeta meta, long expiry) {
        if (meta == null)
            return;
        meta.getPersistentDataContainer().set(EXPIRY_KEY, PersistentDataType.LONG, expiry);
    }

    private static String formatTimeRemaining(long millis) {
        if (millis <= 0)
            return "0m";
        long minutes = millis / 60000;
        long days = minutes / (60 * 24);
        minutes -= days * 24 * 60;
        long hours = minutes / 60;
        minutes = minutes % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0)
            sb.append(days).append("d ");
        if (hours > 0)
            sb.append(hours).append("h ");
        sb.append(minutes).append("m");
        return sb.toString().trim();
    }

    // --- New Methods for Online-Time Countdown ---

    // Write owner UUID to item
    public static void writeOwner(ItemMeta meta, UUID owner) {
        if (meta == null || owner == null)
            return;
        meta.getPersistentDataContainer().set(OWNER_KEY, PersistentDataType.STRING, owner.toString());
    }

    // Read owner UUID from item
    public static UUID readOwner(ItemMeta meta) {
        if (meta == null)
            return null;
        try {
            String s = meta.getPersistentDataContainer().get(OWNER_KEY, PersistentDataType.STRING);
            if (s != null)
                return UUID.fromString(s);
        } catch (Throwable ignored) {
        }
        return null;
    }

    // Write remaining milliseconds to item
    public static void writeRemaining(ItemMeta meta, long remaining) {
        if (meta == null)
            return;
        meta.getPersistentDataContainer().set(REMAINING_KEY, PersistentDataType.LONG, remaining);
    }

    // Read remaining milliseconds from item (with fallback to old expiry system)
    public static Long readRemaining(ItemMeta meta) {
        if (meta == null)
            return null;

        // Try new system first
        try {
            Long remaining = meta.getPersistentDataContainer().get(REMAINING_KEY, PersistentDataType.LONG);
            if (remaining != null) {
                if (remaining <= 0)
                    return 0L;
                return remaining;
            }
        } catch (Throwable ignored) {
        }

        // Fallback: convert old expiry timestamp to remaining time
        Long expiry = readExpiry(meta);
        if (expiry != null) {
            long remaining = expiry - System.currentTimeMillis();
            if (remaining < 0)
                return 0L;
            return remaining;
        }

        return null;
    }

    // Player join handler
    public static void onPlayerJoin(Player player) {
        if (player == null)
            return;
        playerLastUpdate.put(player.getUniqueId(), System.currentTimeMillis());
    }

    // Player quit handler
    public static void onPlayerQuit(Player player) {
        if (player == null)
            return;
        playerLastUpdate.remove(player.getUniqueId());
    }
}