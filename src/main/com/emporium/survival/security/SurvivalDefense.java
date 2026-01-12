package com.emporium.survival.security;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.emporium.survival.commands.admin.player.OffendPlugin;
import org.bukkit.Bukkit;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Container;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class SurvivalDefense implements Listener {

    private final JavaPlugin plugin;
    private FileConfiguration securityConfig;
    private OffendPlugin offendPlugin;

    // SETTINGS
    private Set<String> operatorWhitelist = new HashSet<>();
    private Set<String> creativeWhitelist = new HashSet<>();
    private String bypassPermission;
    private int maxTextLength;
    private int maxPotionAmplifier;
    private int maxPotionDuration;

    private static final Set<Material> ILLEGAL_BLOCKS = Set.of(
            Material.BEDROCK, Material.BARRIER, Material.JIGSAW, Material.STRUCTURE_BLOCK,
            Material.STRUCTURE_VOID, Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK,
            Material.REPEATING_COMMAND_BLOCK, Material.COMMAND_BLOCK_MINECART,
            Material.SPAWNER, Material.LIGHT, Material.DEBUG_STICK, Material.END_PORTAL_FRAME);

    public SurvivalDefense(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void setOffendPlugin(OffendPlugin offendPlugin) {
        this.offendPlugin = offendPlugin;
    }

    public void onEnable() {
        loadSecurityConfig();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        registerProtocolLib();
        startSecurityScanner();
        // plugin.getLogger().info("SurvivalDefense Loaded. Container Purge Mode
        // Active.");
    }

    // =========================================================================
    // CONFIGURATION
    // =========================================================================
    private void loadSecurityConfig() {
        File configFile = new File(plugin.getDataFolder(), "security/config.yml");
        if (!configFile.exists()) {
            plugin.saveResource("security/config.yml", false);
        }
        securityConfig = YamlConfiguration.loadConfiguration(configFile);

        operatorWhitelist = new HashSet<>(securityConfig.getStringList("security.operator-whitelist"));
        creativeWhitelist = new HashSet<>(securityConfig.getStringList("security.creative-whitelist"));
        bypassPermission = securityConfig.getString("security.bypass-permission", "emporium.bypass.exploits");

        maxTextLength = securityConfig.getInt("security.limits.max-text-length", 100);
        maxPotionAmplifier = securityConfig.getInt("security.limits.max-potion-amplifier", 3);
        maxPotionDuration = securityConfig.getInt("security.limits.max-potion-duration", 12000);
    }

    public void reloadConfig() {
        loadSecurityConfig();
    }

    // =========================================================================
    // SECURITY SCANNER (OP/CREATIVE)
    // =========================================================================
    private void startSecurityScanner() {
        new BukkitRunnable() {
            @Override
            public void run() {
                // Use a copy to avoid concurrent modification issues when kicking
                for (Player player : new java.util.ArrayList<>(Bukkit.getOnlinePlayers())) {
                    // Check OP
                    if (player.isOp() && !operatorWhitelist.contains(player.getName())) {
                        player.setOp(false);
                        if (offendPlugin != null) {
                            offendPlugin.systemBan(player, "Illegal Operator Status", "SYSTEM");
                        }
                    }
                    // Check Creative
                    if ((player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR)
                            && !creativeWhitelist.contains(player.getName())) {
                        player.setGameMode(GameMode.SURVIVAL);
                        String kickMsg = org.bukkit.ChatColor.translateAlternateColorCodes('&',
                                "&cYou have been kicked.\n&fReason: Illegal Creative Mode");
                        player.kickPlayer(kickMsg);
                    }
                }
            }
        }.runTaskTimer(plugin, 60L, 20L);
    }

    // =========================================================================
    // EVENT HANDLERS
    // =========================================================================

    // 1. SCAN CONTAINER ON OPEN
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player))
            return;
        Player player = (Player) event.getPlayer();

        // Allow Bypass for Admins
        if (player.hasPermission(bypassPermission))
            return;

        // Check the opened container (Chest, Shulker, Barrel, Hopper)
        Inventory openedInv = event.getInventory();
        if (openedInv.getType() != InventoryType.PLAYER) {
            if (containsIllegalItems(openedInv)) {
                // PURGE CONTAINER
                openedInv.clear();

                wipePlayerInventory(player, "Illegal Container Interaction");

                player.playSound(player.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 1f, 1f);
                event.setCancelled(true); // Close it immediately
            }
        }

        // Also check player's own inventory
        checkAndPunishPlayer(player);
    }

    // 2. SCAN ON INTERACTION (TRY TO OBTAIN)
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player))
            return;
        Player player = (Player) event.getWhoClicked();

        if (player.hasPermission(bypassPermission))
            return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        // Check if item is illegal
        if (isIllegal(current) || isIllegal(cursor)) {
            event.setCancelled(true);

            // LOGIC: Did they click a container or their own inventory?
            Inventory clickedInv = event.getClickedInventory();

            if (clickedInv != null && clickedInv.getType() != InventoryType.PLAYER) {
                // THEY CLICKED A CHEST/CONTAINER -> WIPE THE CONTAINER
                clickedInv.clear();

                player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1f);
                player.closeInventory();
            } else {
                // THEY CLICKED THEIR OWN INVENTORY -> WIPE THE PLAYER
                wipePlayerInventory(player, "Illegal Item Manipulation Detected");
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        checkAndPunishPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        if ((event.getNewGameMode() == GameMode.CREATIVE || event.getNewGameMode() == GameMode.SPECTATOR)
                && !creativeWhitelist.contains(event.getPlayer().getName())) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private boolean containsIllegalItems(Inventory inv) {
        for (ItemStack item : inv.getContents()) {
            if (isIllegal(item))
                return true;
        }
        return false;
    }

    private void checkAndPunishPlayer(Player player) {
        if (player.hasPermission(bypassPermission))
            return;
        if (containsIllegalItems(player.getInventory())) {
            wipePlayerInventory(player, "Possession of Illegal Items");
        }
    }

    private void wipePlayerInventory(Player player, String reason) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.getInventory().setItemInOffHand(null);

        // Ban player permanently via OffendPlugin
        if (offendPlugin != null) {
            offendPlugin.systemBan(player, reason, "SYSTEM");
        }

    }

    // =========================================================================
    // DETECTION LOGIC
    // =========================================================================

    private boolean isIllegal(ItemStack item) {
        if (item == null || item.getType() == Material.AIR)
            return false;

        // Blacklist & Stack Size
        if (ILLEGAL_BLOCKS.contains(item.getType()))
            return true;
        if (item.getAmount() > item.getMaxStackSize())
            return true;

        if (!item.hasItemMeta())
            return false;
        ItemMeta meta = item.getItemMeta();

        // Attributes / Unbreakable / Text Crash
        if (meta.isUnbreakable())
            return true;
        if (meta.hasAttributeModifiers())
            return true;
        if (meta.hasDisplayName() && meta.getDisplayName().length() > maxTextLength)
            return true;
        if (meta.hasLore()) {
            for (String line : meta.getLore()) {
                if (line.length() > maxTextLength)
                    return true;
            }
        }

        // Enchants
        if (meta instanceof EnchantmentStorageMeta) {
            Map<Enchantment, Integer> stored = ((EnchantmentStorageMeta) meta).getStoredEnchants();
            for (Map.Entry<Enchantment, Integer> entry : stored.entrySet()) {
                if (entry.getValue() > entry.getKey().getMaxLevel())
                    return true;
                if (entry.getValue() < 0)
                    return true;
            }
        }
        for (Map.Entry<Enchantment, Integer> entry : item.getEnchantments().entrySet()) {
            Enchantment ench = entry.getKey();
            int level = entry.getValue();
            if (level > ench.getMaxLevel())
                return true;
            if (!ench.canEnchantItem(item) && item.getType() != Material.ENCHANTED_BOOK)
                return true;
        }

        // Potions
        if (meta instanceof PotionMeta) {
            PotionMeta potMeta = (PotionMeta) meta;
            if (potMeta.hasCustomEffects()) {
                for (PotionEffect effect : potMeta.getCustomEffects()) {
                    if (effect.getAmplifier() > maxPotionAmplifier)
                        return true;
                    if (effect.getDuration() > maxPotionDuration)
                        return true;
                }
            }
        }

        // Recursive Container Scan (Shulkers inside Chests)
        if (meta instanceof BlockStateMeta) {
            BlockStateMeta bsm = (BlockStateMeta) meta;
            if (bsm.getBlockState() instanceof Container) {
                Container container = (Container) bsm.getBlockState();
                for (ItemStack subItem : container.getInventory().getContents()) {
                    if (isIllegal(subItem))
                        return true;
                }
            }
        }

        // Spawn Egg NBT
        if (item.getType().toString().contains("SPAWN_EGG")) {
            if (meta.hasLore() || meta.hasDisplayName() || meta.hasAttributeModifiers())
                return true;
        }

        return false;
    }

    // =========================================================================
    // PROTOCOLLIB
    // =========================================================================
    private void registerProtocolLib() {
        ProtocolLibrary.getProtocolManager().addPacketListener(new PacketAdapter(
                plugin, ListenerPriority.HIGHEST, PacketType.Play.Client.SET_CREATIVE_SLOT) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player player = event.getPlayer();
                if (!creativeWhitelist.contains(player.getName())) {
                    event.setCancelled(true);
                    return;
                }
                if (player.hasPermission(bypassPermission))
                    return;

                ItemStack item = event.getPacket().getItemModifier().readSafely(0);
                if (isIllegal(item)) {
                    event.getPacket().getItemModifier().write(0, new ItemStack(Material.AIR));
                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            wipePlayerInventory(player, "Creative Mode Packet Exploit");
                        }
                    }.runTask(plugin);
                }
            }
        });
    }
}