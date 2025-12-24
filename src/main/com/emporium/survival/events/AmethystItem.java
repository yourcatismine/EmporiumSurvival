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

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.Particle;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayList;
import java.util.List;

public final class AmethystItem {

    private static NamespacedKey EXPIRY_KEY;
    private static NamespacedKey CUSTOM_EFFICIENCY_KEY;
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

    private AmethystItem() { }

    public static void init(JavaPlugin pluginInstance) {
        plugin = pluginInstance;
        EXPIRY_KEY = new NamespacedKey(plugin, "amethyst_expiry_time");
        CUSTOM_EFFICIENCY_KEY = new NamespacedKey(plugin, "amethyst_custom_efficiency");
        reloadConfig();
        // start periodic lore updater
        startLoreUpdater();
    }

    public static void reloadConfig() {
        if (plugin == null) return;
        // Load bundled amethyst/pickaxe.yml from plugin JAR (built-in defaults).
        FileConfiguration cfg = null;
        try {
            InputStream is = plugin.getResource("amethyst/pickaxe.yml");
            if (is != null) {
                cfg = YamlConfiguration.loadConfiguration(new InputStreamReader(is, StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
        if (cfg == null) cfg = plugin.getConfig();
        material = Material.matchMaterial(cfg.getString("amethyst_pickaxe.material", "NETHERITE_PICKAXE"));
        if (material == null) material = Material.NETHERITE_PICKAXE;
        displayName = ChatColor.translateAlternateColorCodes('&', cfg.getString("amethyst_pickaxe.name", "&dAMETHYST PICKAXE"));
        durationDays = cfg.getInt("amethyst_pickaxe.duration_days", 3);
        customEfficiency = cfg.getInt("amethyst_pickaxe.custom_efficiency", 26);
        breaksBlocks = cfg.getInt("amethyst_pickaxe.breaks_blocks", 9);
        hideEnchants = cfg.getBoolean("amethyst_pickaxe.hide_enchants", true);
        ignoredWorlds = cfg.getStringList("amethyst_pickaxe.ignored_worlds");
        java.util.List<String> cfgIgnored = cfg.getStringList("amethyst_pickaxe.ignored_blocks");
        java.util.List<String> cfgUnbreakable = cfg.getStringList("amethyst_pickaxe.unbreakable_blocks");
        ignoredMaterials.clear();
        // add user configured ignored blocks
        if (cfgIgnored != null) {
            ignoredMaterials.addAll(cfgIgnored.stream()
                    .map(String::toUpperCase)
                    .map(Material::matchMaterial)
                    .filter(m -> m != null)
                    .collect(Collectors.toSet()));
        }
        // add built-in unbreakable list
        if (cfgUnbreakable != null) {
            ignoredMaterials.addAll(cfgUnbreakable.stream()
                    .map(String::toUpperCase)
                    .map(Material::matchMaterial)
                    .filter(m -> m != null)
                    .collect(Collectors.toSet()));
        }

        // load axe and shovel whitelists (blocks the effect should apply to)
        axeAllowed.clear();
        shovelAllowed.clear();
        // first, read generic lists from pickaxe config
        java.util.List<String> cfgAxe = cfg.getStringList("amethyst_pickaxe.axe_allowed_blocks");
        java.util.List<String> cfgShovel = cfg.getStringList("amethyst_pickaxe.shovel_allowed_blocks");

        // Try to load per-item bundled configs (axe.yml, shovel.yml) to override defaults
        try {
            InputStream ais = plugin.getResource("amethyst/axe.yml");
            if (ais != null) {
                FileConfiguration aCfg = YamlConfiguration.loadConfiguration(new InputStreamReader(ais, StandardCharsets.UTF_8));
                axeMaterial = Material.matchMaterial(aCfg.getString("amethyst_axe.material", axeMaterial.name()));
                if (axeMaterial == null) axeMaterial = Material.NETHERITE_AXE;
                axeDisplayName = ChatColor.translateAlternateColorCodes('&', aCfg.getString("amethyst_axe.name", axeDisplayName));
                axeDurationDays = aCfg.getInt("amethyst_axe.duration_days", axeDurationDays);
                axeCustomEfficiency = aCfg.getInt("amethyst_axe.custom_efficiency", axeCustomEfficiency);
                axeBreaksBlocks = aCfg.getInt("amethyst_axe.breaks_blocks", axeBreaksBlocks);
                java.util.List<String> aList = aCfg.getStringList("amethyst_axe.axe_allowed_blocks");
                if (aList != null && !aList.isEmpty()) cfgAxe = aList;
            }
        } catch (Throwable ignored) {}
        try {
            InputStream sis = plugin.getResource("amethyst/shovel.yml");
            if (sis != null) {
                FileConfiguration sCfg = YamlConfiguration.loadConfiguration(new InputStreamReader(sis, StandardCharsets.UTF_8));
                shovelMaterial = Material.matchMaterial(sCfg.getString("amethyst_shovel.material", shovelMaterial.name()));
                if (shovelMaterial == null) shovelMaterial = Material.NETHERITE_SHOVEL;
                shovelDisplayName = ChatColor.translateAlternateColorCodes('&', sCfg.getString("amethyst_shovel.name", shovelDisplayName));
                shovelDurationDays = sCfg.getInt("amethyst_shovel.duration_days", shovelDurationDays);
                shovelCustomEfficiency = sCfg.getInt("amethyst_shovel.custom_efficiency", shovelCustomEfficiency);
                shovelBreaksBlocks = sCfg.getInt("amethyst_shovel.breaks_blocks", shovelBreaksBlocks);
                java.util.List<String> sList = sCfg.getStringList("amethyst_shovel.shovel_allowed_blocks");
                if (sList != null && !sList.isEmpty()) cfgShovel = sList;
            }
        } catch (Throwable ignored) {}
        if (cfgAxe == null || cfgAxe.isEmpty()) {
            // sensible defaults for tree logs/stems
            cfgAxe = java.util.List.of(
                "OAK_LOG","BIRCH_LOG","SPRUCE_LOG","JUNGLE_LOG","ACACIA_LOG","DARK_OAK_LOG",
                "MANGROVE_LOG","CRIMSON_STEM","WARPED_STEM","STRIPPED_OAK_LOG","STRIPPED_BIRCH_LOG",
                "STRIPPED_SPRUCE_LOG","STRIPPED_JUNGLE_LOG","STRIPPED_ACACIA_LOG","STRIPPED_DARK_OAK_LOG","STRIPPED_MANGROVE_LOG"
            );
        }
        if (cfgShovel == null || cfgShovel.isEmpty()) {
            cfgShovel = java.util.List.of("DIRT","GRASS_BLOCK","COARSE_DIRT","PODZOL","SAND","GRAVEL","SOUL_SAND","MYCELIUM");
        }
        for (String s : cfgAxe) { try { Material m = Material.matchMaterial(s.toUpperCase()); if (m != null) axeAllowed.add(m); } catch (Throwable ignored) {} }
        for (String s : cfgShovel) { try { Material m = Material.matchMaterial(s.toUpperCase()); if (m != null) shovelAllowed.add(m); } catch (Throwable ignored) {} }
    }

    /**
     * Breaks a 3x3 area centered on the given block (horizontal plane), skipping configured ignored materials and worlds.
     * This method should be called from your BlockBreakEvent handler when detecting the Amethyst Pickaxe.
     */
    public static void break3x3(Block center, Player player) {
        if (plugin == null || center == null || player == null) return;
        String worldName = player.getWorld().getName();
        if (ignoredWorlds != null && ignoredWorlds.contains(worldName)) return;

        // Determine break plane based on player's look direction relative to the block
        org.bukkit.util.Vector eye = player.getEyeLocation().toVector();
        org.bukkit.util.Vector blk = center.getLocation().add(0.5, 0.5, 0.5).toVector();
        org.bukkit.util.Vector diff = blk.clone().subtract(eye);
        double ax = Math.abs(diff.getX());
        double ay = Math.abs(diff.getY());
        double az = Math.abs(diff.getZ());

        // axis: 0=X, 1=Y, 2=Z. We choose the largest component to determine which face the player targeted.
        int axis;
        if (ax >= ay && ax >= az) axis = 0;
        else if (ay >= ax && ay >= az) axis = 1;
        else axis = 2;

        boolean brokeAny = false;
        // Iterate offsets based on chosen axis. Break any non-air, non-ignored block in the 3x3 plane.
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                Block target;
                if (axis == 0) {
                    // plane perpendicular to X axis: vary Y and Z
                    target = center.getRelative(0, a, b);
                } else if (axis == 1) {
                    // horizontal plane (X,Z)
                    target = center.getRelative(a, 0, b);
                } else {
                    // plane perpendicular to Z axis: vary X and Y
                    target = center.getRelative(a, b, 0);
                }
                if (target == null) continue;
                Material tMat = target.getType();
                if (tMat == Material.AIR) continue;
                if (isIgnoredMaterial(tMat)) continue;
                // if shovel whitelist is configured, only break allowed shovel materials when using shovel
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held != null && held.getType().toString().endsWith("_SHOVEL") && !shovelAllowed.isEmpty()) {
                    if (!shovelAllowed.contains(tMat)) continue;
                }
                // Mark that we'll break at least one block
                brokeAny = true;
                try {
                    // capture center location for particle effect
                    org.bukkit.Location spawnLoc = target.getLocation().add(0.5, 0.5, 0.5);
                    target.breakNaturally(player.getInventory().getItemInMainHand());
                    // spawn dragon breath particle at broken block
                    try {
                        player.getWorld().spawnParticle(Particle.DRAGON_BREATH, spawnLoc, 8, 0.2, 0.2, 0.2, 0.02);
                    } catch (Throwable ignored) {}
                } catch (NoSuchMethodError e) {
                    target.breakNaturally();
                    try {
                        org.bukkit.Location spawnLoc = target.getLocation().add(0.5, 0.5, 0.5);
                        player.getWorld().spawnParticle(Particle.DRAGON_BREATH, spawnLoc, 8, 0.2, 0.2, 0.2, 0.02);
                    } catch (Throwable ignored) {}
                }

                // Damage the held tool for each broken block. Prefer ItemStack.damage (accounts for enchantments), fallback to Damageable meta.
                try {
                    ItemStack tool = player.getInventory().getItemInMainHand();
                    if (tool != null) {
                        try {
                            // Preferred Bukkit method: damage(amount, livingEntity)
                            tool.damage(1, player);
                        } catch (NoSuchMethodError | UnsupportedOperationException ex) {
                            // fallback: manually increment damage on Damageable meta
                            ItemMeta tmeta = tool.getItemMeta();
                            if (tmeta instanceof Damageable) {
                                Damageable d = (Damageable) tmeta;
                                d.setDamage(d.getDamage() + 1);
                                tool.setItemMeta((ItemMeta) d);
                                // if exceeded max durability, remove
                                try {
                                    short max = tool.getType().getMaxDurability();
                                    if (d.getDamage() >= max) {
                                        player.getInventory().setItemInMainHand(null);
                                        try { player.getWorld().playSound(player.getLocation(), "entity.item.break", 0.8f, 1.0f); } catch (Throwable ignored) {}
                                    }
                                } catch (Throwable ignored) {}
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }

        // Play the amethyst block break sound once for this action if any block was broken
        if (brokeAny) {
            try {
                player.getWorld().playSound(player.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f);
            } catch (Throwable ignored) {
                // ignore if sound name unsupported on this server version
            }
        }
    }

    // Break a connected group of blocks matching the axeAllowed whitelist (tree-felling)
    public static void breakTree(Block start, Player player) {
        if (start == null || player == null) return;
        Material startMat = start.getType();
        if (!axeAllowed.contains(startMat)) return;
        java.util.Deque<Block> dq = new java.util.ArrayDeque<>();
        java.util.Set<Block> toBreak = new java.util.HashSet<>();
        dq.add(start);
        while (!dq.isEmpty() && toBreak.size() < 2000) {
            Block b = dq.removeFirst();
            if (b == null) continue;
            if (toBreak.contains(b)) continue;
            Material m = b.getType();
            if (!axeAllowed.contains(m)) continue;
            toBreak.add(b);
            // add neighbors (3d) to collect whole tree
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        try { Block nb = b.getRelative(dx, dy, dz); if (nb != null && !toBreak.contains(nb)) dq.add(nb); } catch (Throwable ignored) {}
                    }
                }
            }
        }
        if (toBreak.isEmpty()) return;
        boolean brokeAny = false;
        for (Block b : toBreak) {
            try {
                org.bukkit.Location spawnLoc = b.getLocation().add(0.5, 0.5, 0.5);
                b.breakNaturally(player.getInventory().getItemInMainHand());
                try { player.getWorld().spawnParticle(Particle.DRAGON_BREATH, spawnLoc, 6, 0.2, 0.2, 0.2, 0.02); } catch (Throwable ignored) {}
                brokeAny = true;
            } catch (Throwable ignored) {}
        }
        // Damage tool per broken block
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
        } catch (Throwable ignored) {}

        if (brokeAny) {
            try { player.getWorld().playSound(player.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f); } catch (Throwable ignored) {}
        }
    }

    private static boolean isIgnoredMaterial(Material m) {
        if (m == null) return true;
        return ignoredMaterials.contains(m);
    }

    public static ItemStack createPickaxe() {
        ItemStack pick = new ItemStack(material);
        ItemMeta meta = pick.getItemMeta();
        if (meta == null) return pick;

        meta.setDisplayName(displayName);

        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (eff != null) meta.addEnchant(eff, 5, true);
        if (unb != null) meta.addEnchant(unb, 3, true);
        if (mend != null) meta.addEnchant(mend, 1, true);

        long durationMillis = durationDays * 24L * 60L * 60L * 1000L;
        long expiryTimestamp = System.currentTimeMillis() + durationMillis;
        // Store expiry as a string for robustness across inventory/container serialization.
        // Keep integer efficiency as before.
        writeExpiry(meta, expiryTimestamp);
        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, customEfficiency);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Breaks " + breaksBlocks + " Blocks at Once");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(expiryTimestamp - System.currentTimeMillis()));
        lore.add("");
        // Only show the custom mining efficiency line; vanilla attributes (attack damage/speed) are shown by Minecraft automatically.
        List<String> attr = List.of(
            ChatColor.BLUE + "+" + customEfficiency + " Mining Efficiency"
        );
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants) meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        pick.setItemMeta(meta);
        return pick;
    }

    private static Enchantment findEnchant(String... names) {
        if (names == null) return null;
        for (String n : names) {
            if (n == null) continue;
            Enchantment e = Enchantment.getByName(n);
            if (e != null) return e;
            try {
                NamespacedKey key = NamespacedKey.minecraft(n.toLowerCase());
                e = Enchantment.getByKey(key);
                if (e != null) return e;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static ItemStack createShovel() {
        ItemStack shovel = new ItemStack(shovelMaterial);
        ItemMeta meta = shovel.getItemMeta();
        if (meta == null) return shovel;
        meta.setDisplayName(shovelDisplayName);

        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (eff != null) meta.addEnchant(eff, 5, true);
        if (unb != null) meta.addEnchant(unb, 3, true);
        if (mend != null) meta.addEnchant(mend, 1, true);

        long durationMillis = shovelDurationDays * 24L * 60L * 60L * 1000L;
        long expiryTimestamp = System.currentTimeMillis() + durationMillis;
        writeExpiry(meta, expiryTimestamp);
        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, customEfficiency);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Breaks " + shovelBreaksBlocks + " Blocks Per Break");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(expiryTimestamp - System.currentTimeMillis()));
        lore.add("");
        List<String> attr = List.of(
            ChatColor.BLUE + "+" + shovelCustomEfficiency + " Mining Efficiency"
        );
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants) meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        shovel.setItemMeta(meta);
        return shovel;
    }

    public static ItemStack createAxe() {
        ItemStack axe = new ItemStack(axeMaterial);
        ItemMeta meta = axe.getItemMeta();
        if (meta == null) return axe;
        meta.setDisplayName(axeDisplayName);

        Enchantment silk = findEnchant("SILK_TOUCH");
        Enchantment eff = findEnchant("DIG_SPEED", "EFFICIENCY");
        Enchantment unb = findEnchant("DURABILITY", "UNBREAKING");
        Enchantment mend = findEnchant("MENDING");
        if (silk != null) meta.addEnchant(silk, 1, true);
        if (eff != null) meta.addEnchant(eff, 5, true);
        if (unb != null) meta.addEnchant(unb, 3, true);
        if (mend != null) meta.addEnchant(mend, 1, true);

        long durationMillis = axeDurationDays * 24L * 60L * 60L * 1000L;
        long expiryTimestamp = System.currentTimeMillis() + durationMillis;
        writeExpiry(meta, expiryTimestamp);
        meta.getPersistentDataContainer().set(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER, axeCustomEfficiency);

        List<String> lore = new ArrayList<>();
        if (axeBreaksBlocks > 0) lore.add(ChatColor.GRAY + "Breaks " + axeBreaksBlocks + " Blocks at Once");
        else lore.add(ChatColor.GRAY + "Breaks Trees Instantly");
        lore.add(ChatColor.GRAY + "Self Destruct:");
        lore.add(ChatColor.GRAY + formatTimeRemaining(expiryTimestamp - System.currentTimeMillis()));
        lore.add("");
        List<String> attr = List.of(
            ChatColor.BLUE + "+" + axeCustomEfficiency + " Mining Efficiency"
        );
        lore.addAll(attr);
        meta.setLore(lore);
        if (hideEnchants) meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        axe.setItemMeta(meta);
        return axe;
    }

    public static boolean hasExpired(ItemStack item) {
        if (item == null || item.getItemMeta() == null) return false;
        Long expiry = readExpiry(item.getItemMeta());
        if (expiry == null) return false;
        return System.currentTimeMillis() >= expiry;
    }

    public static boolean isAmethystItem(ItemStack item) {
        if (item == null || item.getItemMeta() == null) return false;
        Integer v = item.getItemMeta().getPersistentDataContainer().get(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER);
        return v != null;
    }

    public static boolean isAxeAllowed(Material m) { return m != null && axeAllowed.contains(m); }
    public static boolean isShovelAllowed(Material m) { return m != null && shovelAllowed.contains(m); }

    public static void updateItemLore(ItemStack item) {
        if (item == null || item.getItemMeta() == null) return;
        ItemMeta meta = item.getItemMeta();
        Long expiry = readExpiry(meta);
        Integer eff = meta.getPersistentDataContainer().get(CUSTOM_EFFICIENCY_KEY, PersistentDataType.INTEGER);
        if (expiry == null || eff == null) return;
        List<String> lore = new ArrayList<>();
        lore.add(org.bukkit.ChatColor.GRAY + "Breaks " + breaksBlocks + " Blocks at Once");
        lore.add(org.bukkit.ChatColor.GRAY + "Self Destruct:");
        lore.add(org.bukkit.ChatColor.GRAY + formatTimeRemaining(expiry - System.currentTimeMillis()));
        lore.add("");
        List<String> attr = List.of(
            org.bukkit.ChatColor.BLUE + "+" + eff + " Mining Efficiency"
        );
        lore.addAll(attr);
        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    private static int loreTaskId = -1;

    private static void startLoreUpdater() {
        if (plugin == null) return;
        if (loreTaskId != -1) return;
        BukkitScheduler sched = Bukkit.getScheduler();
        loreTaskId = sched.scheduleSyncRepeatingTask(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerInventory inv = p.getInventory();
                boolean changed = false;
                for (int i = 0; i < inv.getSize(); i++) {
                    ItemStack it = inv.getItem(i);
                    if (!isAmethystItem(it)) continue;
                    ItemMeta meta = it.getItemMeta();
                    Long expiry = meta == null ? null : readExpiry(meta);
                    if (expiry != null && now >= expiry) {
                        // Self-destruct: remove item and play sound
                        inv.setItem(i, null);
                        try { p.getWorld().playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f); } catch (Throwable ignored) {}
                        changed = true;
                        continue;
                    }
                    updateItemLore(it);
                    inv.setItem(i, it);
                    changed = true;
                }
                // offhand
                ItemStack off = inv.getItemInOffHand();
                if (isAmethystItem(off)) {
                    ItemMeta offMeta = off.getItemMeta();
                    Long expiryOff = offMeta == null ? null : readExpiry(offMeta);
                    if (expiryOff != null && now >= expiryOff) {
                        inv.setItemInOffHand(null);
                        try { p.getWorld().playSound(p.getLocation(), "minecraft:block.amethyst_block.break", 1.0f, 1.0f); } catch (Throwable ignored) {}
                        changed = true;
                    } else {
                        updateItemLore(off);
                        inv.setItemInOffHand(off);
                        changed = true;
                    }
                }
                if (changed) p.updateInventory();
            }
        }, 20L * 60L, 20L * 60L); // run every 60 seconds
    }

    public static long getExpiryTimestamp(ItemStack item) {
        if (item == null || item.getItemMeta() == null) return -1L;
        Long expiry = readExpiry(item.getItemMeta());
        return expiry == null ? -1L : expiry;
    }

    // Helper: read expiry from ItemMeta, supporting both LONG (legacy) and STRING (preferred).
    // Also tolerate values stored as seconds (legacy) by converting them to milliseconds.
    private static Long readExpiry(ItemMeta meta) {
        if (meta == null) return null;
        try {
            Long l = meta.getPersistentDataContainer().get(EXPIRY_KEY, PersistentDataType.LONG);
            if (l != null) {
                // If value looks like seconds (e.g. ~1e9) convert to millis
                if (l < 1_000_000_000_000L) return l * 1000L;
                return l;
            }
        } catch (Throwable ignored) {}
        try {
            String s = meta.getPersistentDataContainer().get(EXPIRY_KEY, PersistentDataType.STRING);
            if (s != null) {
                try {
                    long parsed = Long.parseLong(s);
                    if (parsed < 1_000_000_000_000L) return parsed * 1000L;
                    return parsed;
                } catch (NumberFormatException ignored) {}
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // Helper: write expiry into ItemMeta using both STRING and LONG forms to be robust across versions.
    private static void writeExpiry(ItemMeta meta, long expiry) {
        if (meta == null) return;
        try {
            meta.getPersistentDataContainer().set(EXPIRY_KEY, PersistentDataType.STRING, Long.toString(expiry));
        } catch (Throwable ignored) {}
        try {
            meta.getPersistentDataContainer().set(EXPIRY_KEY, PersistentDataType.LONG, expiry);
        } catch (Throwable ignored) {}
    }

    private static String formatTimeRemaining(long millis) {
        if (millis <= 0) return "0m";
        long minutes = millis / 60000;
        long days = minutes / (60 * 24);
        minutes -= days * 24 * 60;
        long hours = minutes / 60;
        minutes = minutes % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        sb.append(minutes).append("m");
        return sb.toString().trim();
    }

    private static List<String> removeRepeatedSection(List<String> source, List<String> section) {
        if (source == null || section == null || source.isEmpty() || section.isEmpty()) return source == null ? new ArrayList<>() : new ArrayList<>(source);
        List<String> out = new ArrayList<>(source);
        // Find repeated occurrences of the section and remove duplicates after the first
        int firstIndex = -1;
        for (int i = 0; i + section.size() <= out.size(); i++) {
            boolean match = true;
            for (int j = 0; j < section.size(); j++) {
                if (!out.get(i + j).equals(section.get(j))) { match = false; break; }
            }
            if (match) { firstIndex = i; break; }
        }
        if (firstIndex == -1) return out; // no section found
        // remove any other matching sections starting after firstIndex
        int i = firstIndex + section.size();
        while (i + section.size() <= out.size()) {
            boolean match = true;
            for (int j = 0; j < section.size(); j++) {
                if (!out.get(i + j).equals(section.get(j))) { match = false; break; }
            }
            if (match) {
                for (int j = 0; j < section.size(); j++) out.remove(i); // remove repeated block
            } else {
                i++;
            }
        }
        return out;
    }
}
