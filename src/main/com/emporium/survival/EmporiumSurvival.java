package com.emporium.survival;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.plugin.PluginManager;

import com.emporium.survival.commands.admin.ReloadCommand;
import com.emporium.survival.scheduler.SchedulerAdapter;
import com.emporium.survival.scheduler.BukkitSchedulerAdapter;
import com.emporium.survival.scheduler.FoliaSchedulerAdapter;

import com.emporium.survival.listener.SeedAntiCracker;
import com.emporium.survival.manager.KitManager;
import com.emporium.survival.placeholder.PAPIHook;
import com.emporium.survival.security.SurvivalDefense;
import com.emporium.survival.manager.PlayerDataManager;
import com.emporium.survival.manager.PlayerData;
import com.emporium.survival.listener.KeyCountdownListener;
import com.emporium.survival.link.LinkService;
import com.emporium.survival.commands.survival.SpawnCommand;
import com.emporium.survival.listener.SpawnClickListener;
// gameplay difficulty manager removed

import java.util.List;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.YamlConfiguration;
import java.util.Map;
import java.util.Queue;
import java.util.LinkedList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.ChatColor;

public class EmporiumSurvival extends JavaPlugin {

    private int mergeRadius;
    private int checkInterval;
    private boolean debugMode;

    private KitManager kitManager;
    private LinkService linkService;
    // map of player UUID -> protection expiry epoch millis
    private final Map<UUID, Long> rtpProtected = new ConcurrentHashMap<>();
    // RTP queue (players waiting to be processed)
    private final Queue<UUID> rtpQueue = new LinkedList<>();
    private final Random rtpRandom = new Random();
    private boolean rtpBusy = false;
    private BukkitRunnable rtpQueueNotifier = null;
    // UUID of the player currently holding the Mace (if any)
    private volatile java.util.UUID maceHolder = null;
    // Mace expiry task / remaining seconds
    private BukkitRunnable maceExpiryTask = null;
    private long maceExpiryRemainingSeconds = 0L;

    // Timed events
    private PlayerDataManager playerDataManager;
    private org.bukkit.scheduler.BukkitRunnable keyCountdownTask;
    private org.bukkit.scheduler.BukkitRunnable stackingTask;
    private com.emporium.survival.manager.CrateManager crateManager;
    private com.emporium.survival.manager.AuctionManager auctionManager;
    private com.emporium.survival.listener.CombatListener combatListener;
    private com.emporium.survival.manager.RestoreManager restoreManager;
    private com.emporium.survival.commands.admin.OrbitalStrike orbitalStrike;
    private com.emporium.survival.manager.SpawnManager spawnManager;
    private com.antixray.EmporiumAntiXPlugin antiX;
    private com.emporium.survival.manager.TeleportManager teleportManager;
    private com.emporium.survival.commands.survival.economy.ShopCommand shopCommand;
    private com.emporium.survival.security.SurvivalDefense survivalDefense;
    private com.emporium.survival.commands.admin.player.OffendPlugin offendPlugin;
    // Scheduler adapter for Folia/Paper compatibility
    private SchedulerAdapter schedulerAdapter;
    // One-time queued update book pages (cleared after shown once)
    private volatile java.util.List<String> queuedUpdateBookPages = null;
    // Players who were presented the update book GUI and are expected to edit/sign
    // it
    private final java.util.Set<java.util.UUID> awaitingUpdateWriters = java.util.Collections
            .synchronizedSet(new java.util.HashSet<>());

    private FileConfiguration combatConfig;
    private FileConfiguration chatConfig;
    private FileConfiguration storeConfig;
    private FileConfiguration deathMessagesConfig;
    private FileConfiguration restoreConfig;
    private FileConfiguration crateConfig;
    private FileConfiguration keyConfig;

    public FileConfiguration getCombatConfig() {
        return combatConfig;
    }

    public FileConfiguration getChatConfig() {
        return chatConfig;
    }

    public FileConfiguration getStoreConfig() {
        return storeConfig;
    }

    public FileConfiguration getDeathMessagesConfig() {
        return deathMessagesConfig;
    }

    public FileConfiguration getCrateConfig() {
        return crateConfig;
    }

    public FileConfiguration getKeyConfig() {
        return keyConfig;
    }

    public FileConfiguration getRestoreConfig() {
        return restoreConfig;
    }

    private void loadChatConfig() {
        File chatFile = new File(getDataFolder(), "chat/config.yml");
        if (!chatFile.exists()) {
            chatFile.getParentFile().mkdirs();
            saveResource("chat/config.yml", false);
        }
        chatConfig = YamlConfiguration.loadConfiguration(chatFile);
    }

    private void loadCombatConfig() {
        File combatFile = new File(getDataFolder(), "combat/config.yml");
        if (!combatFile.exists()) {
            saveResource("combat/config.yml", false);
        }
        combatConfig = YamlConfiguration.loadConfiguration(combatFile);
    }

    private void loadStoreConfig() {
        File storeFile = new File(getDataFolder(), "store/config.yml");
        if (!storeFile.exists()) {
            storeFile.getParentFile().mkdirs();
            saveResource("store/config.yml", false);
        }
        storeConfig = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(storeFile);
    }

    private void loadDeathMessagesConfig() {
        File deathFile = new File(getDataFolder(), "deathmes/config.yml");
        if (!deathFile.exists()) {
            deathFile.getParentFile().mkdirs();
            saveResource("deathmes/config.yml", false);
        }
        deathMessagesConfig = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(deathFile);
    }

    private void loadCrateConfig() {
        File crateFile = new File(getDataFolder(), "crates/crate/config.yml");
        if (!crateFile.exists()) {
            saveResource("crates/crate/config.yml", false);
        }
        crateConfig = YamlConfiguration.loadConfiguration(crateFile);
    }

    private void loadKeyConfig() {
        File keyFile = new File(getDataFolder(), "crates/key/config.yml");
        if (!keyFile.exists()) {
            saveResource("crates/key/config.yml", false);
        }
        keyConfig = YamlConfiguration.loadConfiguration(keyFile);
    }

    private void loadRestoreConfig() {
        File restoreFile = new File(getDataFolder(), "restore/config.yml");
        if (!restoreFile.exists()) {
            restoreFile.getParentFile().mkdirs();
            saveResource("restore/config.yml", false);
        }
        restoreConfig = YamlConfiguration.loadConfiguration(restoreFile);
    }

    /**
     * Initialize the scheduler adapter based on whether the server is running Folia
     * or Bukkit/Paper
     */
    private void initializeSchedulerAdapter() {
        try {
            // Try to load a Folia-specific class to detect if we're running on Folia
            Class.forName("io.papermc.paper.threadedregions.scheduler.RegionScheduler");
            schedulerAdapter = new FoliaSchedulerAdapter(this);
            getLogger().info("Folia detected - using Folia scheduler adapter");
        } catch (ClassNotFoundException e) {
            // Folia classes not found, use standard Bukkit scheduler
            schedulerAdapter = new BukkitSchedulerAdapter(this);
            getLogger().info("Using Bukkit/Paper scheduler adapter");
        }
    }

    /**
     * Get the scheduler adapter for cross-platform scheduling
     * 
     * @return the scheduler adapter
     */
    public SchedulerAdapter getSchedulerAdapter() {
        return schedulerAdapter;
    }

    @Override
    public void onEnable() {
        // Initialize scheduler adapter based on platform (Folia or Bukkit/Paper)
        initializeSchedulerAdapter();

        // Load configuration
        saveDefaultConfig();
        loadConfigValues();
        loadCombatConfig();
        loadChatConfig();
        loadCrateConfig();
        loadKeyConfig();
        loadStoreConfig();
        loadDeathMessagesConfig();
        loadRestoreConfig();
        // Load persisted ignores
        try {
            com.emporium.survival.manager.IgnoreManager.load(getDataFolder());
        } catch (Throwable ignored) {
        }

        // Initialize AmethystItem (restored)
        try {
            com.emporium.survival.events.AmethystItem.init(this);
        } catch (Throwable ignored) {
        }
        try {
            getServer().getPluginManager().registerEvents(new com.emporium.survival.events.AmethystListener(this),
                    this);
        } catch (Throwable ignored) {
        }

        // Initialize RedstoneManager
        try {
            com.emporium.survival.manager.RedstoneManager redstoneManager = new com.emporium.survival.manager.RedstoneManager(
                    this);
            getCommand("unbanredstone").setExecutor(redstoneManager);
            getCommand("redstone").setExecutor(redstoneManager);
        } catch (Throwable ignored) {
        }

        // Register MessageHider to hide join/quit messages and disable advancements
        try {
            com.emporium.system.MessageHider mh = new com.emporium.system.MessageHider(this);
            getServer().getPluginManager().registerEvents(mh, this);
        } catch (Throwable ignored) {
        }

        try {
            getServer().getPluginManager().registerEvents(new com.emporium.survival.listener.CommandHideListener(this),
                    this);
        } catch (Throwable t) {
            getLogger().warning("Failed to register CommandHideListener: " + t.getMessage());
        }

        // Redstone Logging
        new com.emporium.survival.commands.admin.player.RedstoneLogger(this);

        // Ensure kit file exists in plugin folder and load it
        saveResource("kit.yml", false);
        kitManager = new KitManager(this);
        // Ensure mathematics default config is saved so admin GUI and logic can read it
        try {
            saveResource("mathemathics/config.yml", false);
        } catch (Throwable ignored) {
        }

        // Gameplay difficulty system removed; rely on vanilla difficulty settings.

        // Seed anti-cracker (block /seed usage in configured worlds)
        if (getConfig().getBoolean("settings.seed-anti-cracker.enabled", false)) {
            new SeedAntiCracker(this);
        }

        // LagClear removed: no startup task

        // Register listener for returning players and giving kits
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new com.emporium.survival.listener.RTPProtectionListener(this), this);
        // Mace feature removed: no listener registered

        // Start link code API (HTTP) if enabled
        linkService = new LinkService(this);
        linkService.start();

        // Register PlaceholderAPI placeholders if available
        try {
            new PAPIHook(this).register();
        } catch (Throwable ignored) {
        }

        // Log Vault / Economy provider info to help diagnose missing economy service
        try {
            org.bukkit.plugin.Plugin vault = getServer().getPluginManager().getPlugin("Vault");
            if (vault == null || !vault.isEnabled()) {
                getLogger().warning("Vault plugin not found or not enabled; economy features will be unavailable.");
            } else {
                var reg = getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
                if (reg == null) {
                    getLogger().warning(
                            "Vault present but no Economy provider registered. Install a Vault-compatible economy plugin (e.g. EssentialsX).");
                } else {
                    org.bukkit.plugin.Plugin prov = reg.getPlugin();
                    String provName = prov == null ? "(unknown)" : prov.getName();
                    getLogger().info("Economy provider found: " + provName + " (via Vault)");
                }
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to query Vault/Economy: " + t.getMessage());
        }

        // If no external Economy provider is present, register our simple built-in
        // provider
        try {
            var reg = getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            if (reg == null) {
                // Register internal provider
                com.emporium.survival.economy.EmporiumVaultEconomy simple = new com.emporium.survival.economy.EmporiumVaultEconomy(
                        this);
                getServer().getServicesManager().register(net.milkbowl.vault.economy.Economy.class, simple, this,
                        org.bukkit.plugin.ServicePriority.Normal);
                // getLogger().info("Registered internal EmporiumVaultEconomy provider (no
                // external provider found).");
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to register internal economy provider: " + t.getMessage());
        }

        // Mace persistence removed

        // Register /link command
        if (getCommand("link") != null) {
            getCommand("link").setExecutor(new com.emporium.survival.commands.discord.LinkCommand(this));
        }

        // Register /offend command handler (offend resources initialized)
        try {
            offendPlugin = new com.emporium.survival.commands.admin.player.OffendPlugin(
                    this);
            if (getCommand("offend") != null) {
                getCommand("offend").setExecutor(offendPlugin);
                getCommand("offend").setTabCompleter(offendPlugin);
            }
            try {
                getServer().getPluginManager().registerEvents(
                        new com.emporium.survival.listener.BanListener(offendPlugin),
                        this);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }

        // Ensure mute resources are available and register mute commands/listener
        try {
            saveResource("mute/config.yml", false);
        } catch (Throwable ignored) {
        }

        try {
            com.emporium.survival.commands.admin.player.MuteCommand mute = new com.emporium.survival.commands.admin.player.MuteCommand(
                    this);
            if (getCommand("mute") != null) {
                getCommand("mute").setExecutor(mute);
                getCommand("mute").setTabCompleter(mute);
            }
            if (getCommand("unmute") != null) {
                getCommand("unmute").setExecutor(mute);
            }
            if (getCommand("checkmute") != null) {
                getCommand("checkmute").setExecutor(mute);
                getCommand("checkmute").setTabCompleter(mute);
            }
            try {
                pm.registerEvents(mute, this);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }

        // Initialize MathematicsQuestions (loads its config and starts scheduler)
        try {
            new com.emporium.survival.mathematics.MathematicsQuestions(this);
        } catch (Throwable ignored) {
        }

        // Initialize spawn manager (persisted spawns)
        try {
            spawnManager = new com.emporium.survival.manager.SpawnManager(this);
        } catch (Throwable ignored) {
        }
        try {
            teleportManager = new com.emporium.survival.manager.TeleportManager(this);
        } catch (Throwable ignored) {
        }

        // Register chat formatter/listener
        try {
            new com.emporium.survival.chat.ChatListener(this);
        } catch (Throwable ignored) {
        }
        // Register private message handler to override vanilla /msg formatting
        try {
            new com.emporium.survival.chat.PrivateMessageListener(this);
        } catch (Throwable ignored) {
        }
        try {
            pm.registerEvents(new com.emporium.survival.listener.ChatFilter(this), this);
        } catch (Throwable ignored) {
        }
        try {
            pm.registerEvents(new com.emporium.survival.listener.DeathMessageListener(this), this);
        } catch (Throwable ignored) {
        }

        try {
            survivalDefense = new SurvivalDefense(this);
            survivalDefense.onEnable();
            // Connect OffendPlugin to SurvivalDefense if both initialized
            if (offendPlugin != null) {
                survivalDefense.setOffendPlugin(offendPlugin);
            }
            getLogger().info("Anti-Give Shield Activated.");
        } catch (Throwable t) {
            getLogger().warning("Failed to register SurvivalDefense: " + t.getMessage());
        }
        // temporary test command removed

        // Start timed events (Apocalypse, Supply Drops, Mine Event)
        initTimedEvents();

        // Initialize integrated Anti-XRay manager
        try {
            antiX = new com.antixray.EmporiumAntiXPlugin(this);
            antiX.onLoad();
            antiX.onEnable();
            // Ensure command is registered on the host plugin command map
            try {
                if (getCommand("antixray") != null) {
                    getCommand("antixray").setExecutor(antiX);
                    getCommand("antixray").setTabCompleter(antiX);
                }
            } catch (Throwable t) {
                getLogger().warning("Failed to register antixray command on host: " + t.getMessage());
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to initialize Anti-XRay manager: " + t.getMessage());
        }

        if (getCommand("emporiumsurvival") != null) {
            com.emporium.survival.commands.EmporiumCommand empCmd = new com.emporium.survival.commands.EmporiumCommand(
                    this);
            getCommand("emporiumsurvival").setExecutor(empCmd);
            getCommand("emporiumsurvival").setTabCompleter(empCmd);
        }
        // Supply drop command removed
        if (getCommand("invlookup") != null) {
            getCommand("invlookup").setExecutor(new com.emporium.survival.commands.admin.player.InventoryLookUp(this));
        }
        if (getCommand("enderlookup") != null) {
            getCommand("enderlookup")
                    .setExecutor(new com.emporium.survival.commands.admin.player.EnderChestLookUp(this));
        }
        if (getCommand("nv") != null) {
            getCommand("nv").setExecutor(new com.emporium.survival.commands.survival.NightVisionCommand(this));
        }
        if (getCommand("amethyst") != null) {
            com.emporium.survival.commands.admin.server.AmethystCommand amCmd = new com.emporium.survival.commands.admin.server.AmethystCommand(
                    this);
            getCommand("amethyst").setExecutor(amCmd);
            getCommand("amethyst").setTabCompleter(amCmd);
        }
        if (getCommand("anvil") != null) {
            getCommand("anvil").setExecutor(new com.emporium.survival.commands.premium.milk_rank.AnvilCommand(this));
        }
        if (getCommand("fly") != null) {
            getCommand("fly").setExecutor(new com.emporium.survival.commands.premium.milk_plus_rank.flyCommand(this));
        }
        if (getCommand("echest") != null) {
            getCommand("echest")
                    .setExecutor(new com.emporium.survival.commands.premium.milk_plus_rank.EChestCommand(this));
        }

        if (getCommand("key") != null) {
            getCommand("key").setExecutor(new com.emporium.survival.commands.admin.KeyCommand(this));
            getCommand("key").setTabCompleter(new com.emporium.survival.commands.admin.KeyCommand(this));
        }
        if (getCommand("announce") != null) {
            com.emporium.survival.commands.admin.AnnounceCommand ac = new com.emporium.survival.commands.admin.AnnounceCommand(
                    this);
            getCommand("announce").setExecutor(ac);
            getCommand("announce").setTabCompleter(ac);
        }

        if (getCommand("crate") != null) {
            com.emporium.survival.commands.admin.CrateCommand cc = new com.emporium.survival.commands.admin.CrateCommand(
                    this);
            getCommand("crate").setExecutor(cc);
            getCommand("crate").setTabCompleter(cc);
        }
        // Register /sus admin audit GUI
        try {
            if (getCommand("sus") != null) {
                com.emporium.survival.commands.admin.SusCommand sus = new com.emporium.survival.commands.admin.SusCommand(
                        this);
                getCommand("sus").setExecutor(sus);
                try {
                    pm.registerEvents(sus, this);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        if (getCommand("itemname") != null) {
            com.emporium.survival.commands.premium.milk_rank.ItemNameCommand inc = new com.emporium.survival.commands.premium.milk_rank.ItemNameCommand(
                    this);
            getCommand("itemname").setExecutor(inc);
            getCommand("itemname").setTabCompleter(inc);
        }
        if (getCommand("warp") != null) {
            com.emporium.survival.commands.WarpCommand wc = new com.emporium.survival.commands.WarpCommand(this);
            getCommand("warp").setExecutor(wc);
            getCommand("warp").setTabCompleter(wc);
            try {
                new com.emporium.survival.listener.WarpListener(this, wc);
            } catch (Throwable ignored) {
            }
        }

        if (getCommand("spawn") != null) {
            SpawnCommand sc = new SpawnCommand(this);
            getCommand("spawn").setExecutor(sc);
            getCommand("spawn").setTabCompleter(sc);
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.SpawnClickListener(this), this);
            } catch (Throwable ignored) {
            }
        }

        if (getCommand("setspawn") != null) {
            getCommand("setspawn").setExecutor(new com.emporium.survival.commands.admin.SetSpawnCommand(this));
        }
        // Register silent spectator command (/gsmp)
        if (getCommand("gsmp") != null) {
            com.emporium.survival.commands.admin.SpectatorMode gs = new com.emporium.survival.commands.admin.SpectatorMode(
                    this);
            getCommand("gsmp").setExecutor(gs);
            try {
                getServer().getPluginManager().registerEvents(gs, this);
            } catch (Throwable ignored) {
            }
        }
        // Register TPA commands and GUI listener
        if (getCommand("tpa") != null) {
            com.emporium.survival.commands.survival.TpaCommand tpaCmd = new com.emporium.survival.commands.survival.TpaCommand(
                    this);
            if (getCommand("tpa") != null) {
                getCommand("tpa").setExecutor(tpaCmd);
                getCommand("tpa").setTabCompleter(tpaCmd);
            }
            if (getCommand("tpahere") != null)
                getCommand("tpahere").setExecutor(tpaCmd);
            if (getCommand("tpacancel") != null)
                getCommand("tpacancel").setExecutor(tpaCmd);
            if (getCommand("tpaccept") != null)
                getCommand("tpaccept").setExecutor(tpaCmd);
            if (getCommand("tpadeny") != null)
                getCommand("tpadeny").setExecutor(tpaCmd);
            if (getCommand("tpauto") != null)
                getCommand("tpauto").setExecutor(tpaCmd);
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.TpaClickListener(tpaCmd, this), this);
            } catch (Throwable ignored) {
            }
        }
        // Register /ignore command
        if (getCommand("ignore") != null) {
            getCommand("ignore").setExecutor(new com.emporium.survival.commands.survival.IgnoreCommand(this));
            getCommand("ignore").setTabCompleter(new com.emporium.survival.commands.survival.IgnoreCommand(this));
        }
        if (getCommand("unignore") != null) {
            getCommand("unignore").setExecutor(new com.emporium.survival.commands.survival.UnignoreCommand(this));
            getCommand("unignore").setTabCompleter(new com.emporium.survival.commands.survival.UnignoreCommand(this));
        }
        // Register update command and listener for one-time server update book
        if (getCommand("update") != null) {
            getCommand("update").setExecutor(new com.emporium.survival.commands.admin.server.UpdateCommand(this));
        }
        try {
            pm.registerEvents(new com.emporium.survival.listener.UpdateBookListener(this), this);
        } catch (Throwable ignored) {
        }
        if (getCommand("repair") != null) {
            getCommand("repair")
                    .setExecutor(new com.emporium.survival.commands.premium.milk_plus_rank.RepairCommand(this));
        }
        if (getCommand("hidename") != null) {
            getCommand("hidename")
                    .setExecutor(new com.emporium.survival.commands.premium.milk_plus_rank.HideNameCommand(this));
        }
        if (getCommand("craft") != null) {
            getCommand("craft").setExecutor(new com.emporium.survival.commands.premium.milk_rank.CraftCommand(this));
        }
        if (getCommand("settings") != null) {
            getCommand("settings").setExecutor(new com.emporium.survival.commands.settings.SettingsCommand(this));
        }
        if (getCommand("bottle") != null) {
            com.emporium.survival.commands.premium.milk_rank.BottleXpStore bottleCmd = new com.emporium.survival.commands.premium.milk_rank.BottleXpStore(
                    this);
            getCommand("bottle").setExecutor(bottleCmd);
            getCommand("bottle").setTabCompleter(bottleCmd);
        }
        if (getCommand("discord") != null) {
            getCommand("discord").setExecutor(new com.emporium.survival.commands.discord.DiscordCommand(this));
        }
        if (getCommand("store") != null) {
            getCommand("store").setExecutor(new com.emporium.survival.commands.StoreCommand(this));
        }

        if (getCommand("shop") != null) {
            this.shopCommand = new com.emporium.survival.commands.survival.economy.ShopCommand(this);
            getCommand("shop").setExecutor(this.shopCommand);
            try {
                getServer().getPluginManager().registerEvents(this.shopCommand, this);
            } catch (Throwable ignored) {
            }
        }

        // Register /sell command and load sell prices (in-command loader)
        try {
            saveResource("economy/sell/sell.yml", false);
        } catch (Throwable ignored) {
        }
        com.emporium.survival.commands.survival.economy.SellCommand sellCommand = new com.emporium.survival.commands.survival.economy.SellCommand(
                this);
        if (getCommand("sell") != null) {
            getCommand("sell").setExecutor(sellCommand);
        }

        if (getCommand("stats") != null) {
            getCommand("stats").setExecutor(new com.emporium.survival.commands.survival.StatsCommand(this));
        }

        // Initialize Auction manager and register /auction command
        try {
            auctionManager = new com.emporium.survival.manager.AuctionManager(this);
            com.emporium.survival.commands.auction.AuctionCommand aucCmd = new com.emporium.survival.commands.auction.AuctionCommand(
                    auctionManager);
            if (getCommand("auction") != null) {
                getCommand("auction").setExecutor(aucCmd);
                try {
                    getCommand("auction").setTabCompleter(aucCmd);
                } catch (Throwable ignored) {
                }
            }
            try {
                getServer().getPluginManager().registerEvents(aucCmd, this);
            } catch (Throwable ignored) {
            }
            Bukkit.getLogger()
                    .info("[EmporiumSurvival] auction command registered: " + (getCommand("auction") != null));
        } catch (Throwable ignored) {
        }

        // Register /sellhistory command
        try {
            com.emporium.survival.commands.survival.economy.SellHistoryCommand shc = new com.emporium.survival.commands.survival.economy.SellHistoryCommand(
                    this);
            if (getCommand("sellhistory") != null)
                getCommand("sellhistory").setExecutor(shc);
        } catch (Throwable ignored) {
        }

        if (getCommand("balance") != null) {
            com.emporium.survival.commands.survival.economy.BalanceCommand bc = new com.emporium.survival.commands.survival.economy.BalanceCommand(
                    this);
            getCommand("balance").setExecutor(bc);
            getCommand("balance").setTabCompleter(bc);
        }
        if (getCommand("baltop") != null) {
            com.emporium.survival.commands.survival.economy.BaltopCommand bc = new com.emporium.survival.commands.survival.economy.BaltopCommand(
                    this);
            getCommand("baltop").setExecutor(bc);
            try {
                getServer().getPluginManager().registerEvents(bc, this);
            } catch (Throwable ignored) {
            }
        }

        if (getCommand("pay") != null) {
            com.emporium.survival.commands.survival.economy.PayCommand pc = new com.emporium.survival.commands.survival.economy.PayCommand(
                    this);
            getCommand("pay").setExecutor(pc);
            getCommand("pay").setTabCompleter(pc);
        }
        if (getCommand("economy") != null) {
            com.emporium.survival.commands.survival.economy.admin.economyCommand ec = new com.emporium.survival.commands.survival.economy.admin.economyCommand(
                    this);
            getCommand("economy").setExecutor(ec);
            getCommand("economy").setTabCompleter(ec);
            try {
                pm.registerEvents(ec, this);
            } catch (Throwable ignored) {
            }
        }
        if (getCommand("shards") != null) {
            com.emporium.survival.commands.survival.economy.admin.ShardsCommand sc = new com.emporium.survival.commands.survival.economy.admin.ShardsCommand(
                    this);
            getCommand("shards").setExecutor(sc);
            getCommand("shards").setTabCompleter(sc);
            try {
                pm.registerEvents(sc, this);
            } catch (Throwable ignored) {
            }
        }
        if (getCommand("billford") != null) {
            com.emporium.survival.commands.survival.economy.BillfordCommand bf = new com.emporium.survival.commands.survival.economy.BillfordCommand(
                    this);
            getCommand("billford").setExecutor(bf);
            try {
                getServer().getPluginManager().registerEvents(bf, this);
            } catch (Throwable ignored) {
            }
        }
        if (getCommand("advent") != null) {
            com.emporium.survival.commands.AdventCommand advCmd = new com.emporium.survival.commands.AdventCommand(
                    this);
            getCommand("advent").setExecutor(advCmd);
            getCommand("advent").setTabCompleter(advCmd);
        }
        // Register mathematics admin command
        try {
            if (getCommand("mathematics") != null) {
                com.emporium.survival.mathematics.MathematicsAdminCommand mac = new com.emporium.survival.mathematics.MathematicsAdminCommand(
                        this);
                getCommand("mathematics").setExecutor(mac);
                getCommand("mathematics").setTabCompleter(mac);
                getServer().getPluginManager().registerEvents(mac, this);
            }
        } catch (Throwable ignored) {
        }
        try {
            getServer().getPluginManager().registerEvents(new com.emporium.survival.listener.StoreClickListener(this),
                    this);
        } catch (Throwable ignored) {
        }
        try {
            getServer().getPluginManager().registerEvents(new com.emporium.survival.listener.AdventClickListener(this),
                    this);
        } catch (Throwable ignored) {
        }
        if (getCommand("duel") != null) {
            com.emporium.survival.commands.DuelCommand duelCmd = new com.emporium.survival.commands.DuelCommand(this);
            getCommand("duel").setExecutor(duelCmd);
            getCommand("duel").setTabCompleter(duelCmd);
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.DuelClickListener(duelCmd, this), this);
            } catch (Throwable ignored) {
            }
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.DuelMovementListener(duelCmd), this);
            } catch (Throwable ignored) {
            }
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.DuelListener(duelCmd, this), this);
            } catch (Throwable ignored) {
            }
            try {
                combatListener = new com.emporium.survival.listener.CombatListener(this);
                getServer().getPluginManager().registerEvents(combatListener, this);
            } catch (Throwable ignored) {
            }
        }
        if (getCommand("echest") != null) {
            getCommand("echest")
                    .setExecutor(new com.emporium.survival.commands.premium.milk_plus_rank.EChestCommand(this));
        }

        // Register SmartSpawner handler (spawner give command + GUI listener)
        try {
            new com.spawners.smartspawner.SmartSpawnerPlugin(this);
        } catch (Throwable ignored) {
        }

        // Initialize OrbitalStrike helper (registers /orbital command and events)
        try {
            orbitalStrike = new com.emporium.survival.commands.admin.OrbitalStrike(this);
        } catch (Throwable ignored) {
        }

        getLogger().info("EmporiumSurvival has been enabled!");
        // getLogger().info("Item Stacking Radius: " + mergeRadius);

        // Initialize player data persistence, crate manager and countdown task
        try {
            playerDataManager = new PlayerDataManager(this);
            crateManager = new com.emporium.survival.manager.CrateManager(this);
            // Initialize restore manager (handles region save/restore)
            try {
                restoreManager = new com.emporium.survival.manager.RestoreManager(this);
            } catch (Throwable ignored) {
            }
            getServer().getPluginManager().registerEvents(new KeyCountdownListener(this), this);
            try {
                getServer().getPluginManager()
                        .registerEvents(new com.emporium.survival.listener.CrateProtectionListener(this), this);
            } catch (Throwable ignored) {
            }
            startKeyCountdownTask();
        } catch (Throwable ignored) {
        }

        // Register /regrestore command (avoid conflict with FAWE /restore)
        try {
            if (getCommand("regrestore") != null) {
                com.emporium.survival.commands.admin.RestoreCommand rc = new com.emporium.survival.commands.admin.RestoreCommand(
                        this, restoreManager);
                getCommand("regrestore").setExecutor(rc);
                getCommand("regrestore").setTabCompleter(rc);
                try {
                    getServer().getPluginManager().registerEvents(
                            new com.emporium.survival.listener.RestoreClickListener(restoreManager), this);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }

        // Hook into PlaceholderAPI
        try {
            new com.emporium.survival.placeholder.PAPIHook(this).register();
        } catch (Throwable ignored) {
        }

        // Start the stacking task
        startStackingTask();
    }

    @Override
    public void onDisable() {
        // Ensure persisted state saved
        // Mace persistence removed
        try {
            if (linkService != null)
                linkService.stop();
        } catch (Throwable ignored) {
        }
        // LagClear removed: nothing to cancel
        try {
            shutdownTimedEvents();
        } catch (Throwable ignored) {
        }
        try {
            if (playerDataManager != null)
                playerDataManager.saveAll();
        } catch (Throwable ignored) {
        }
        try {
            com.emporium.survival.manager.IgnoreManager.save(getDataFolder());
        } catch (Throwable ignored) {
        }
        try {
            if (keyCountdownTask != null)
                keyCountdownTask.cancel();
        } catch (Throwable ignored) {
        }
        try {
            if (stackingTask != null)
                stackingTask.cancel();
        } catch (Throwable ignored) {
        }
        try {
            if (orbitalStrike != null)
                orbitalStrike.disable();
        } catch (Throwable ignored) {
        }
        try {
            if (antiX != null)
                antiX.onDisable();
        } catch (Throwable ignored) {
        }
        try {
            com.emporium.survival.events.AmethystItem.shutdown();
        } catch (Throwable ignored) {
        }
        try {
            if (auctionManager != null)
                auctionManager.close();
        } catch (Throwable ignored) {
        }
        getLogger().info("EmporiumSurvival has been disabled.");
    }

    private void initTimedEvents() {
        // Events removed; nothing to initialize
    }

    // Reload all configs and restart timed events
    public void reloadAll() {
        reloadConfig();
        loadConfigValues();
        loadCombatConfig();
        loadChatConfig();
        loadCrateConfig();
        loadKeyConfig();
        loadStoreConfig();
        loadDeathMessagesConfig();
        loadRestoreConfig();

        // Reload orbital strike config if present
        try {
            if (orbitalStrike != null)
                orbitalStrike.reloadConfigFile();
        } catch (Throwable ignored) {
        }

        // LagClear removed: no reload/start behavior
        // Restart timed events to pick up new configs (no-op)
        initTimedEvents();

        // Restart key countdown task so updated minutes/seconds are used
        try {
            if (keyCountdownTask != null) {
                keyCountdownTask.cancel();
                keyCountdownTask = null;
            }
            startKeyCountdownTask();
            try {
                if (stackingTask != null) {
                    stackingTask.cancel();
                    stackingTask = null;
                }
                startStackingTask();
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }

        // Reload shop configs if shop command is present
        try {
            if (shopCommand != null)
                shopCommand.reload();
        } catch (Throwable ignored) {
        }

        // Reload Amethyst item configs
        try {
            com.emporium.survival.events.AmethystItem.reloadConfig();
            getLogger().info("Reloaded Amethyst item configs");
        } catch (Throwable e) {
            getLogger().warning("Failed to reload Amethyst configs: " + e.getMessage());
        }

        // Reload Auction configs
        try {
            if (auctionManager != null) {
                auctionManager.reload();
            }
        } catch (Throwable e) {
            getLogger().warning("Failed to reload Auction configs: " + e.getMessage());
        }

        // Reload economy sell prices
        try {
            org.bukkit.command.PluginCommand sellCmd = getCommand("sell");
            if (sellCmd != null
                    && sellCmd.getExecutor() instanceof com.emporium.survival.commands.survival.economy.SellCommand) {
                ((com.emporium.survival.commands.survival.economy.SellCommand) sellCmd.getExecutor()).reload();
                getLogger().info("Reloaded sell prices from sell.yml");
            }
        } catch (Throwable e) {
            getLogger().warning("Failed to reload sell prices: " + e.getMessage());
        }

        // Reload spawner configs
        try {
            org.bukkit.command.PluginCommand spawnerCmd = getCommand("customspawner");
            if (spawnerCmd != null
                    && spawnerCmd.getExecutor() instanceof com.spawners.smartspawner.SmartSpawnerPlugin) {
                ((com.spawners.smartspawner.SmartSpawnerPlugin) spawnerCmd.getExecutor()).reload();
                getLogger().info("Reloaded spawner configs and sell prices");
            }
        } catch (Throwable e) {
            getLogger().warning("Failed to reload spawner configs: " + e.getMessage());
        }

        getLogger().info("EmporiumSurvival configs reloaded successfully!");

        // Reload Security Config
        try {
            if (survivalDefense != null) {
                survivalDefense.reloadConfig();
                getLogger().info("Reloaded security config");
            }
        } catch (Throwable e) {
            getLogger().warning("Failed to reload security config: " + e.getMessage());
        }
    }

    private void shutdownTimedEvents() {
        // Events removed; nothing to shut down
    }

    private void loadConfigValues() {
        FileConfiguration config = getConfig();
        int baseMergeRadius = config.getInt("settings.merge-radius", 5);
        int baseCheckInterval = config.getInt("settings.check-interval-ticks", 20); // Default 1 second

        // Difficulty system removed: use configured values directly
        mergeRadius = Math.max(1, baseMergeRadius);
        checkInterval = Math.max(1, baseCheckInterval);
        debugMode = config.getBoolean("settings.debug", false);

        // getLogger().info("Config loaded. MergeRadius: " + mergeRadius + ",
        // CheckInterval: " + checkInterval);
        // Debug: log crate GUI titles to verify config values

    }

    private void startStackingTask() {
        try {
            if (stackingTask != null) {
                stackingTask.cancel();
                stackingTask = null;
            }
        } catch (Throwable ignored) {
        }

        stackingTask = new BukkitRunnable() {
            @Override
            public void run() {
                stackItems();
            }
        };
        stackingTask.runTaskTimer(this, (long) checkInterval, (long) checkInterval);
    }

    public boolean isInCombat(java.util.UUID id) {
        try {
            if (id == null)
                return false;
            if (combatListener == null)
                return false;
            return combatListener.isInCombat(id);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public PlayerDataManager getPlayerDataManager() {
        return this.playerDataManager;
    }

    public com.emporium.survival.manager.CrateManager getCrateManager() {
        return this.crateManager;
    }

    public com.emporium.survival.manager.SpawnManager getSpawnManager() {
        return this.spawnManager;
    }

    public com.emporium.survival.manager.TeleportManager getTeleportManager() {
        return this.teleportManager;
    }

    public com.emporium.survival.manager.AuctionManager getAuctionManager() {
        return this.auctionManager;
    }

    // Normalize configured key names by stripping a trailing " Key" if present.
    public String normalizeKeyName(String s) {
        if (s == null)
            return "";
        s = s.trim();
        if (s.length() == 0)
            return s;
        if (s.toLowerCase().endsWith(" key")) {
            return s.substring(0, s.length() - 4).trim();
        }
        return s;
    }

    private void startKeyCountdownTask() {
        long defaultSeconds = getKeyConfig().getLong("keys-countdown.minutes", 0) * 60L
                + getKeyConfig().getLong("keys-countdown.seconds", 0);
        keyCountdownTask = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        PlayerData pd = playerDataManager.getOrCreate(p.getUniqueId(), p.getName(), defaultSeconds);
                        // decrement only if player is online (they are) and countdown > 0
                        if (pd.getCountdownSeconds() > 0) {
                            pd.decrementCountdown();
                            if (pd.getCountdownSeconds() <= 0) {
                                // award configured key (use normalized name and configurable amount)
                                int rewardAmount = Math.max(1, getKeyConfig().getInt("keys-countdown.amount", 1));
                                // reset to configured duration
                                pd.setCountdownSeconds(defaultSeconds);
                                // award key uses normalized internal name (strip trailing ' Key' if present)
                                String rewardKeyRaw = getKeyConfig().getString("keys-countdown.key-reward",
                                        "Common");
                                String rewardKeyNorm = normalizeKeyName(rewardKeyRaw);
                                // store normalized key amount times
                                for (int i = 0; i < rewardAmount; i++)
                                    pd.addKey(rewardKeyNorm);
                                // configurable message (supports {key}, {amount}, {total}, {player})
                                try {
                                    String msgTpl = getKeyConfig().getString("keys-countdown.messages.received",
                                            "&aYou received {amount}x {key} key! Total {total}.");
                                    String raw = msgTpl.replace("{key}", rewardKeyNorm)
                                            .replace("{amount}", Integer.toString(rewardAmount))
                                            .replace("{total}", Integer.toString(pd.getKeys(rewardKeyNorm)))
                                            .replace("{player}", p.getName());
                                    try {
                                        int a = raw.indexOf('[');
                                        int b = raw.indexOf(']', a);
                                        if (a >= 0 && b > a) {
                                            String beforeRaw = raw.substring(0, a);
                                            String clickableRaw = raw.substring(a, b + 1);
                                            String afterRaw = raw.substring(b + 1);
                                            if (beforeRaw.length() >= 2
                                                    && beforeRaw.charAt(beforeRaw.length() - 2) == '&') {
                                                String code = beforeRaw.substring(beforeRaw.length() - 2);
                                                clickableRaw = code + clickableRaw;
                                                beforeRaw = beforeRaw.substring(0, beforeRaw.length() - 2);
                                            }
                                            TextComponent t1 = new TextComponent(
                                                    org.bukkit.ChatColor.translateAlternateColorCodes('&', beforeRaw));
                                            TextComponent t2 = new TextComponent(org.bukkit.ChatColor
                                                    .translateAlternateColorCodes('&', clickableRaw));
                                            TextComponent t3 = new TextComponent(
                                                    org.bukkit.ChatColor.translateAlternateColorCodes('&', afterRaw));
                                            t2.setClickEvent(
                                                    new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/warp crate"));
                                            t2.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                                    new ComponentBuilder("Click to teleport").create()));
                                            try {
                                                p.spigot().sendMessage(t1, t2, t3);
                                            } catch (Throwable ignored) {
                                                p.sendMessage(
                                                        org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                                            }
                                        } else {
                                            p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                                        }
                                    } catch (Throwable ignored) {
                                        p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', raw));
                                    }
                                } catch (Throwable t) {
                                    p.sendMessage(org.bukkit.ChatColor.GREEN + "You received a " + rewardKeyNorm
                                            + " key! Total " + pd.getKeys(rewardKeyNorm));
                                }
                                // play configured give sound (fallback to villager no)
                                try {
                                    String soundCfg = getKeyConfig().getString("keys-countdown.sounds.give",
                                            getKeyConfig().getString("keys-countdown.reward-sound", ""));
                                    if (soundCfg != null && !soundCfg.isEmpty()) {
                                        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
                                        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                                        try {
                                            org.bukkit.Sound s = org.bukkit.Sound.valueOf(enumName);
                                            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
                                        } catch (Throwable t) {
                                            try {
                                                org.bukkit.Sound s2 = org.bukkit.Sound.valueOf("ENTITY_VILLAGER_NO");
                                                p.playSound(p.getLocation(), s2, 1.0f, 1.0f);
                                            } catch (Throwable ignored2) {
                                            }
                                        }
                                    }
                                } catch (Throwable ignored) {
                                }
                                // persist player immediately
                                playerDataManager.savePlayer(p.getUniqueId());
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        };
        keyCountdownTask.runTaskTimer(this, 20L, 20L);
    }

    // Persistence helpers for mace holder
    private Path getMaceDbPath() {
        File data = getDataFolder();
        if (!data.exists())
            data.mkdirs();
        return data.toPath().resolve("mace.db");
    }

    private void saveMaceHolderToDisk() {
        try {
            Path p = getMaceDbPath();
            if (maceHolder == null) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
                return;
            }
            Files.writeString(p, maceHolder.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Throwable t) {
            getLogger().warning("Failed to save mace.db: " + t.getMessage());
        }
    }

    private void loadMaceHolderFromDisk() {
        try {
            Path p = getMaceDbPath();
            if (!Files.exists(p))
                return;
            String s = Files.readString(p, StandardCharsets.UTF_8).trim();
            if (s.isEmpty())
                return;
            try {
                java.util.UUID u = java.util.UUID.fromString(s);
                // If the holder is online, initialize via setMaceHolder to start tasks/lore.
                Player holderPlayer = Bukkit.getPlayer(u);
                if (holderPlayer != null && holderPlayer.isOnline()) {
                    setMaceHolder(u);
                } else {
                    this.maceHolder = u;
                }
                getLogger().info("Loaded mace holder from mace.db: " + s);
            } catch (IllegalArgumentException ia) {
                getLogger().warning("Invalid UUID in mace.db: " + s);
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to read mace.db: " + t.getMessage());
        }
    }

    private void stackItems() {
        for (World world : Bukkit.getWorlds()) {
            // Get all item entities in the world
            List<Item> items = (List<Item>) world.getEntitiesByClass(Item.class);

            // Iterate through items to find merge candidates
            for (Item mainItem : items) {
                // Skip if item is already dead/picked up or invalid
                if (!mainItem.isValid() || mainItem.isDead())
                    continue;

                ItemStack mainStack = mainItem.getItemStack();
                int maxStackSize = mainStack.getMaxStackSize();

                // If stack is already full, we can't merge *into* it (but others might merge
                // into it, handled in their loop)
                // However, for simplicity, we skip full sources to prevent logic loops
                if (mainStack.getAmount() >= maxStackSize)
                    continue;

                // Scan for nearby entities within the config radius
                List<Entity> nearbyEntities = mainItem.getNearbyEntities(mergeRadius, mergeRadius, mergeRadius);

                for (Entity entity : nearbyEntities) {
                    // Check if the nearby entity is an Item
                    if (!(entity instanceof Item))
                        continue;

                    Item otherItem = (Item) entity;

                    // Basic validity checks
                    if (otherItem.equals(mainItem))
                        continue; // Don't merge with self
                    if (!otherItem.isValid() || otherItem.isDead())
                        continue;

                    ItemStack otherStack = otherItem.getItemStack();

                    // Check if items are similar (Type, Meta, etc.)
                    if (mainStack.isSimilar(otherStack)) {
                        attemptMerge(mainItem, otherItem, maxStackSize);

                        // If main item becomes full during this inner loop, break inner loop
                        if (mainItem.getItemStack().getAmount() >= maxStackSize) {
                            break;
                        }
                    }
                }
            }
        }
    }

    private void attemptMerge(Item target, Item source, int maxStackSize) {
        ItemStack targetStack = target.getItemStack();
        ItemStack sourceStack = source.getItemStack();

        int spaceAvailable = maxStackSize - targetStack.getAmount();

        if (spaceAvailable <= 0)
            return;

        int amountToMove = Math.min(spaceAvailable, sourceStack.getAmount());

        if (amountToMove > 0) {
            // Update target amount
            targetStack.setAmount(targetStack.getAmount() + amountToMove);
            target.setItemStack(targetStack);

            // Update source amount
            int remainingSourceAmount = sourceStack.getAmount() - amountToMove;

            if (remainingSourceAmount <= 0) {
                source.remove(); // Remove the source item entity if empty
                if (debugMode) {
                    getLogger().info("Merged " + amountToMove + " items. Source removed.");
                }
            } else {
                sourceStack.setAmount(remainingSourceAmount);
                source.setItemStack(sourceStack); // Update the source entity with remainder
                if (debugMode) {
                    getLogger().info("Merged " + amountToMove + " items. Source remains with " + remainingSourceAmount);
                }
            }

            // Visual feedback (optional, keeps items fresh)
            target.setPickupDelay(Math.min(target.getPickupDelay(), source.getPickupDelay()));
            target.setTicksLived(1); // Reset despawn timer for the combined stack
        }
    }

    // RTP protection API
    public void protectPlayerForRtp(UUID playerUuid, int seconds) {
        long expiry = System.currentTimeMillis() + Math.max(1, seconds) * 1000L;
        rtpProtected.put(playerUuid, expiry);
    }

    public LinkService getLinkService() {
        return linkService;
    }

    public void unprotectPlayerForRtp(UUID playerUuid) {
        rtpProtected.remove(playerUuid);
    }

    public boolean isPlayerProtectedForRtp(UUID playerUuid) {
        Long exp = rtpProtected.get(playerUuid);
        if (exp == null)
            return false;
        if (System.currentTimeMillis() > exp) {
            rtpProtected.remove(playerUuid);
            return false;
        }
        return true;
    }

    // RTP queue API
    public synchronized int enqueueRtp(Player player) {
        UUID id = player.getUniqueId();
        // avoid duplicates
        if (rtpQueue.contains(id)) {
            int pos = 1;
            for (UUID u : rtpQueue) {
                if (u.equals(id))
                    return pos;
                pos++;
            }
            return pos;
        }
        rtpQueue.add(id);
        int position = rtpQueue.size();
        // Start or ensure the notifier is running so queued players see updates
        if (rtpQueueNotifier == null) {
            rtpQueueNotifier = new BukkitRunnable() {
                @Override
                public void run() {
                    // Snapshot queue to avoid concurrent modification
                    List<UUID> snapshot = new ArrayList<>(rtpQueue);
                    int pos = 1;
                    for (UUID uid : snapshot) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p == null || !p.isOnline()) {
                            pos++;
                            continue;
                        }
                        String msg = "&7ꜰɪɴᴅɪɴɢ ѕᴀꜰᴇ ʟᴏᴄᴀᴛɪᴏɴѕ ǫᴜᴇᴜᴇ &b#" + pos;
                        p.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                                new TextComponent(ChatColor.translateAlternateColorCodes('&', msg)));
                        pos++;
                    }
                    // if queue becomes empty, cancel this notifier
                    if (rtpQueue.isEmpty()) {
                        this.cancel();
                        rtpQueueNotifier = null;
                    }
                }
            };
            rtpQueueNotifier.runTaskTimer(this, 0L, 20L); // update every 20 ticks (1s)
        }
        // If not busy, start processing immediately
        if (!rtpBusy) {
            processNextRtp();
        }
        return position;
    }

    // Start or continue processing the RTP queue. Must be called on main thread.
    public synchronized void processNextRtp() {
        UUID next = rtpQueue.poll();
        if (next == null) {
            rtpBusy = false;
            // cancel notifier if running
            if (rtpQueueNotifier != null) {
                rtpQueueNotifier.cancel();
                rtpQueueNotifier = null;
            }
            return;
        }
        rtpBusy = true;
        Player player = Bukkit.getPlayer(next);
        if (player == null || !player.isOnline()) {
            // Skip and continue
            // schedule next tick to avoid deep recursion
            new BukkitRunnable() {
                @Override
                public void run() {
                    processNextRtp();
                }
            }.runTask(this);
            return;
        }

        // Perform the RTP for this player
        performRtp(player);
    }

    // Performs the actual teleport and landing protection; will call
    // processNextRtp()
    // when the player lands or is skipped.
    public void performRtp(Player player) {
        // Read min/max from config
        double minX = getConfig().getDouble("settings.rtp.min-x", -1000.0);
        double minZ = getConfig().getDouble("settings.rtp.min-z", -1000.0);
        double maxX = getConfig().getDouble("settings.rtp.max-x", 1000.0);
        double maxZ = getConfig().getDouble("settings.rtp.max-z", 1000.0);

        String worldName = getConfig().getString("settings.rtp.world", player.getWorld().getName());
        World targetWorld = Bukkit.getWorld(worldName);
        if (targetWorld == null) {
            player.sendMessage(org.bukkit.ChatColor.RED + "Configured RTP world '" + worldName + "' is not loaded.");
            // skip and move on to next in queue
            new BukkitRunnable() {
                @Override
                public void run() {
                    processNextRtp();
                }
            }.runTask(this);
            return;
        }

        // Prepare ignore-materials from config
        List<String> ignoreNames = getConfig().getStringList("settings.rtp.ignore-blocks");
        java.util.Set<Material> ignoreMaterials = new java.util.HashSet<>();
        for (String name : ignoreNames) {
            Material m = Material.matchMaterial(name);
            if (m != null)
                ignoreMaterials.add(m);
        }

        // Unsafe blocks to land on (defaults cover suffocation/hazard cases)
        List<String> unsafeNames = getConfig().getStringList("settings.rtp.unsafe-blocks");
        java.util.Set<Material> unsafeBlocks = new java.util.HashSet<>();
        if (unsafeNames == null || unsafeNames.isEmpty()) {
            String[] defaults = new String[] { "LAVA", "WATER", "CACTUS", "MAGMA_BLOCK", "FIRE", "SOUL_FIRE",
                    "CAMPFIRE", "SOUL_CAMPFIRE", "POWDER_SNOW", "SWEET_BERRY_BUSH" };
            for (String d : defaults) {
                Material m = Material.matchMaterial(d);
                if (m != null)
                    unsafeBlocks.add(m);
            }
        } else {
            for (String name : unsafeNames) {
                Material m = Material.matchMaterial(name);
                if (m != null)
                    unsafeBlocks.add(m);
            }
        }

        // How many attempts to try finding a safe spot
        int attempts = getConfig().getInt("settings.rtp.search-attempts", 20);

        Location teleportLoc = null;
        for (int i = 0; i < attempts; i++) {
            double tx = minX + rtpRandom.nextDouble() * (maxX - minX);
            double tz = minZ + rtpRandom.nextDouble() * (maxZ - minZ);
            Location candidate = findSafeLocation(targetWorld, tx, tz, ignoreMaterials, unsafeBlocks);
            if (candidate != null) {
                candidate.setPitch(player.getLocation().getPitch());
                candidate.setYaw(player.getLocation().getYaw());
                teleportLoc = candidate;
                break;
            }
        }

        if (teleportLoc == null) {
            player.sendMessage("Could not find a safe random location. Try again later.");
            // done with this player; move to next
            new BukkitRunnable() {
                @Override
                public void run() {
                    processNextRtp();
                }
            }.runTask(this);
            return;
        }

        // Teleport and protect
        player.teleport(teleportLoc);
        player.setFallDistance(0.0f);
        player.setNoDamageTicks(20 * 4);

        int protectionSeconds = getConfig().getInt("settings.rtp.protection-seconds", 10);
        protectPlayerForRtp(player.getUniqueId(), protectionSeconds);

        // Schedule effect application one tick later and a landing monitor
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    // continue with next queued player
                    processNextRtp();
                    return;
                }
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,
                        20 * Math.max(5, protectionSeconds), 0, false, false));

                // Show configured title/subtitle and play sound if configured
                try {
                    String titleCfg = getConfig().getString("settings.rtp.title.title", "&cɢᴏᴏᴅʟᴜᴄᴋ");
                    String subtitleCfg = getConfig().getString("settings.rtp.title.subtitle", "{biome} | &aᴏᴠᴇʀᴡᴏʀʟᴅ");
                    String soundCfg = getConfig().getString("settings.rtp.title.sound",
                            "minecraft:entity.zombified_piglin.death");

                    // Use the placeholder resolver to support {biome} and %player_mace% etc.
                    String titleText = net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&',
                            resolvePlaceholders(titleCfg, player));
                    String subtitleText = net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&',
                            resolvePlaceholders(subtitleCfg, player));

                    // Send title (fadeIn=10, stay=60, fadeOut=10)
                    player.sendTitle(titleText, subtitleText, 10, 60, 10);

                    // Play sound if valid
                    if (soundCfg != null && !soundCfg.isEmpty()) {
                        String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
                        enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
                        try {
                            org.bukkit.Sound sound = org.bukkit.Sound.valueOf(enumName);
                            player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
                        } catch (IllegalArgumentException ignored) {
                            // invalid sound name; ignore
                        }
                    }
                } catch (Throwable ignored) {
                }

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (!player.isOnline()) {
                            cancel();
                            processNextRtp();
                            return;
                        }
                        if (player.isOnGround()) {
                            player.removePotionEffect(PotionEffectType.SLOW_FALLING);
                            unprotectPlayerForRtp(player.getUniqueId());
                            cancel();
                            // process next player in queue
                            processNextRtp();
                        }
                    }
                }.runTaskTimer(EmporiumSurvival.this, 2L, 2L);
            }
        }.runTaskLater(this, 1L);
    }

    // Find a safe location near x/z with solid ground and 2-block headroom; avoid
    // unsafe and ignored blocks.
    private Location findSafeLocation(World world, double x, double z, java.util.Set<Material> ignore,
            java.util.Set<Material> unsafe) {
        int xi = (int) Math.floor(x);
        int zi = (int) Math.floor(z);

        org.bukkit.block.Block top = world.getHighestBlockAt(xi, zi);
        if (top == null)
            return null;
        if (ignore.contains(top.getType()))
            return null;

        int y = top.getY() + 1;
        int maxY = world.getMaxHeight() - 1;
        if (y >= maxY)
            return null;
        if (y <= world.getMinHeight())
            return null;

        org.bukkit.block.Block feet = world.getBlockAt(xi, y, zi);
        org.bukkit.block.Block head = world.getBlockAt(xi, y + 1, zi);
        org.bukkit.block.Block ground = world.getBlockAt(xi, y - 1, zi);

        if (!feet.isPassable() || !head.isPassable())
            return null;
        if (unsafe.contains(ground.getType()))
            return null;
        if (ground.isLiquid())
            return null;
        if (ground.getType() == Material.AIR)
            return null;

        return new Location(world, x, y, z);
    }

    // Placeholder resolver: supports {biome} and %player_mace% (also {player_mace})
    public String resolvePlaceholders(String input, Player player) {
        if (input == null)
            return "";
        String out = input;

        // biome replacement
        String biomeName = "unknown";
        try {
            org.bukkit.block.Biome b = player.getLocation().getBlock().getBiome();
            biomeName = b.name().replace('_', ' ').toLowerCase();
            biomeName = Character.toUpperCase(biomeName.charAt(0)) + biomeName.substring(1);
        } catch (Throwable ignored) {
        }
        out = out.replace("{biome}", biomeName);

        // player_mace placeholder - support %player_mace% and {player_mace}
        String maceName = "None";
        try {
            java.util.UUID u = maceHolder;
            if (u != null) {
                org.bukkit.OfflinePlayer off = Bukkit.getOfflinePlayer(u);
                if (off != null && off.getName() != null) {
                    maceName = off.getName();
                } else {
                    Player p = Bukkit.getPlayer(u);
                    maceName = (p != null) ? p.getName() : "None";
                }
            }
        } catch (Throwable ignored) {
        }

        out = out.replace("%player_mace%", maceName);
        out = out.replace("{player_mace}", maceName);

        return out;
    }

    // API for Mace holder tracking
    public void setMaceHolder(java.util.UUID playerUuid) {
        this.maceHolder = playerUuid;
        // start expiry/task for the new holder
        try {
            if (playerUuid == null) {
                cancelMaceExpiryTask();
                return;
            }
            Player p = Bukkit.getPlayer(playerUuid);
            if (p == null || !p.isOnline()) {
                cancelMaceExpiryTask();
                return;
            }
            // consolidate to single mace, remove ground mace items, apply lore and start
            // expiry
            consolidateMaceToSingle(p);
            removeGroundMaceItems();
            long configured = getConfig().getLong("settings.mace.self-destruct-duration-seconds", 86400L);
            this.maceExpiryRemainingSeconds = Math.max(0L, configured);
            applyMaceLoreToPlayer(p, this.maceExpiryRemainingSeconds);
            startMaceExpiryTask(p);
        } catch (Throwable ignored) {
        }
        // persist new holder
        try {
            saveMaceHolderToDisk();
        } catch (Throwable ignored) {
        }
    }

    public void clearMaceHolder() {
        this.maceHolder = null;
        cancelMaceExpiryTask();
        try {
            saveMaceHolderToDisk();
        } catch (Throwable ignored) {
        }
    }

    public java.util.UUID getMaceHolder() {
        return this.maceHolder;
    }

    // Remove all items matching the Mace definition from a player's inventory (no
    // drops)
    public void removeMaceFromPlayer(Player p) {
        if (p == null)
            return;
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        try {
            // inventory contents
            org.bukkit.inventory.PlayerInventory inv = p.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (itemMatchesMace(it, maceName)) {
                    inv.setItem(i, null);
                }
            }
            // armor
            ItemStack[] armor = inv.getArmorContents();
            for (int i = 0; i < armor.length; i++) {
                if (itemMatchesMace(armor[i], maceName))
                    armor[i] = null;
            }
            inv.setArmorContents(armor);
            // ender chest
            try {
                org.bukkit.inventory.Inventory ender = p.getEnderChest();
                removeMaceFromInventory(ender, maceName);
            } catch (Throwable ignored) {
            }
            // Update player inventory to client
            p.updateInventory();
        } catch (Throwable ignored) {
        }
    }

    // Remove matching items from a generic inventory
    public void removeMaceFromInventory(org.bukkit.inventory.Inventory inv, String maceName) {
        if (inv == null)
            return;
        try {
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (itemMatchesMace(it, maceName))
                    inv.setItem(i, null);
            }
        } catch (Throwable ignored) {
        }
    }

    // Check whether any Mace exists anywhere on the server (players, enderchest,
    // containers, ground, item frames)
    public boolean maceExistsAnywhere() {
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        // if we already have a tracked holder, quick true
        if (maceHolder != null)
            return true;
        try {
            // online players inventory + ender chest
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (isPlayerHoldingMace(p))
                    return true;
                try {
                    org.bukkit.inventory.Inventory ender = p.getEnderChest();
                    for (ItemStack it : ender.getContents()) {
                        if (itemMatchesMace(it, maceName))
                            return true;
                    }
                } catch (Throwable ignored) {
                }
            }

            // ground items and item frames and entity inventories
            for (World w : Bukkit.getWorlds()) {
                // ground items
                List<Item> items = (List<Item>) w.getEntitiesByClass(Item.class);
                for (Item it : items) {
                    if (itemMatchesMace(it.getItemStack(), maceName))
                        return true;
                }

                // tile-entity inventories in loaded chunks
                for (org.bukkit.Chunk c : w.getLoadedChunks()) {
                    try {
                        for (org.bukkit.block.BlockState bs : c.getTileEntities()) {
                            if (bs instanceof org.bukkit.inventory.InventoryHolder) {
                                org.bukkit.inventory.Inventory inv = ((org.bukkit.inventory.InventoryHolder) bs)
                                        .getInventory();
                                for (ItemStack is : inv.getContents()) {
                                    if (itemMatchesMace(is, maceName))
                                        return true;
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }

                // entity-based inventories (minecart chests etc.) and item frames
                for (org.bukkit.entity.Entity e : w.getEntities()) {
                    try {
                        if (e instanceof org.bukkit.entity.ItemFrame) {
                            org.bukkit.entity.ItemFrame f = (org.bukkit.entity.ItemFrame) e;
                            if (itemMatchesMace(f.getItem(), maceName))
                                return true;
                        }
                        if (e instanceof org.bukkit.inventory.InventoryHolder) {
                            org.bukkit.inventory.Inventory inv = ((org.bukkit.inventory.InventoryHolder) e)
                                    .getInventory();
                            for (ItemStack is : inv.getContents()) {
                                if (itemMatchesMace(is, maceName))
                                    return true;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // Remove any Mace items server-wide except optionally for one player's
    // inventory (pass null to remove everywhere)
    public void removeMaceFromAllExcept(Player except) {
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        try {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (except != null && p.getUniqueId().equals(except.getUniqueId()))
                    continue;
                removeMaceFromPlayer(p);
                // also clear ender chest
                try {
                    removeMaceFromInventory(p.getEnderChest(), maceName);
                } catch (Throwable ignored) {
                }
            }

            for (World w : Bukkit.getWorlds()) {
                // ground
                List<Item> items = (List<Item>) w.getEntitiesByClass(Item.class);
                for (Item it : items) {
                    try {
                        if (itemMatchesMace(it.getItemStack(), maceName))
                            it.remove();
                    } catch (Throwable ignored) {
                    }
                }
                // chunks
                for (org.bukkit.Chunk c : w.getLoadedChunks()) {
                    try {
                        for (org.bukkit.block.BlockState bs : c.getTileEntities()) {
                            if (bs instanceof org.bukkit.inventory.InventoryHolder) {
                                org.bukkit.inventory.Inventory inv = ((org.bukkit.inventory.InventoryHolder) bs)
                                        .getInventory();
                                removeMaceFromInventory(inv, maceName);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
                // entity inventories and item frames
                for (org.bukkit.entity.Entity e : w.getEntities()) {
                    try {
                        if (e instanceof org.bukkit.entity.ItemFrame) {
                            org.bukkit.entity.ItemFrame f = (org.bukkit.entity.ItemFrame) e;
                            if (itemMatchesMace(f.getItem(), maceName))
                                f.setItem(null);
                        }
                        if (e instanceof org.bukkit.inventory.InventoryHolder) {
                            org.bukkit.inventory.Inventory inv = ((org.bukkit.inventory.InventoryHolder) e)
                                    .getInventory();
                            removeMaceFromInventory(inv, maceName);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // Consolidate multiple Mace items in player's inventory down to a single item.
    // Keeps main hand if present, otherwise keeps the first found.
    public void consolidateMaceToSingle(Player p) {
        if (p == null)
            return;
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        try {
            org.bukkit.inventory.PlayerInventory inv = p.getInventory();
            int keepIndex = -1;
            // prefer main hand
            ItemStack main = inv.getItemInMainHand();
            if (itemMatchesMace(main, maceName)) {
                // find index of main hand slot in inventory
                keepIndex = inv.getHeldItemSlot();
            }
            // find first matching if none in main
            if (keepIndex == -1) {
                for (int i = 0; i < inv.getSize(); i++) {
                    ItemStack it = inv.getItem(i);
                    if (itemMatchesMace(it, maceName)) {
                        keepIndex = i;
                        break;
                    }
                }
            }
            // remove all other matching items
            if (keepIndex != -1) {
                for (int i = 0; i < inv.getSize(); i++) {
                    if (i == keepIndex)
                        continue;
                    ItemStack it = inv.getItem(i);
                    if (itemMatchesMace(it, maceName))
                        inv.setItem(i, null);
                }
                // armor
                ItemStack[] armor = inv.getArmorContents();
                for (int i = 0; i < armor.length; i++) {
                    if (itemMatchesMace(armor[i], maceName))
                        armor[i] = null;
                }
                inv.setArmorContents(armor);
                p.updateInventory();
            }
        } catch (Throwable ignored) {
        }
    }

    // Remove any Mace item entities on the ground across all worlds
    public void removeGroundMaceItems() {
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        try {
            for (World w : Bukkit.getWorlds()) {
                List<Item> items = (List<Item>) w.getEntitiesByClass(Item.class);
                for (Item it : items) {
                    try {
                        if (itemMatchesMace(it.getItemStack(), maceName)) {
                            it.remove();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void startMaceExpiryTask(Player holder) {
        cancelMaceExpiryTask();
        if (holder == null)
            return;
        maceExpiryTask = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    if (maceHolder == null) {
                        cancel();
                        return;
                    }
                    Player p = Bukkit.getPlayer(maceHolder);
                    if (p == null || !p.isOnline()) {
                        // Keep the tracked holder for display even if they log out; just stop the
                        // expiry loop.
                        cancel();
                        return;
                    }
                    if (maceExpiryRemainingSeconds <= 0) {
                        // destroy mace
                        removeMaceFromPlayer(p);
                        try {
                            p.sendMessage(org.bukkit.ChatColor.RED + "The Mace has self-destructed.");
                        } catch (Throwable ignored) {
                        }
                        try {
                            p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
                        } catch (Throwable ignored) {
                        }
                        clearMaceHolder();
                        cancel();
                        return;
                    }
                    // update lore with remaining seconds
                    applyMaceLoreToPlayer(p, maceExpiryRemainingSeconds);
                    // decrement by 60 seconds (task runs every minute)
                    maceExpiryRemainingSeconds = Math.max(0L, maceExpiryRemainingSeconds - 60L);
                } catch (Throwable ignored) {
                }
            }
        };
        // run every 60 seconds (1200 ticks)
        maceExpiryTask.runTaskTimer(this, 0L, 1200L);
    }

    private void cancelMaceExpiryTask() {
        try {
            if (maceExpiryTask != null) {
                maceExpiryTask.cancel();
                maceExpiryTask = null;
            }
        } catch (Throwable ignored) {
        }
    }

    // Check if a player has the configured Mace anywhere in their inventory
    // (main/off hand, inventory, armor)
    public boolean isPlayerHoldingMace(Player p) {
        if (p == null)
            return false;
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        try {
            // main + off
            ItemStack main = p.getInventory().getItemInMainHand();
            if (itemMatchesMace(main, maceName))
                return true;
            ItemStack off = p.getInventory().getItemInOffHand();
            if (itemMatchesMace(off, maceName))
                return true;

            // inventory contents
            for (ItemStack it : p.getInventory().getContents()) {
                if (itemMatchesMace(it, maceName))
                    return true;
            }

            // armor
            for (ItemStack it : p.getInventory().getArmorContents()) {
                if (itemMatchesMace(it, maceName))
                    return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean itemMatchesMace(ItemStack it, String maceName) {
        if (it == null)
            return false;
        String needle = (maceName == null) ? "" : maceName.trim().toLowerCase();
        // First try display name if present
        try {
            if (it.hasItemMeta()) {
                ItemMeta meta = it.getItemMeta();
                if (meta != null && meta.hasDisplayName()) {
                    String display = org.bukkit.ChatColor.stripColor(meta.getDisplayName()).toLowerCase();
                    if (!needle.isEmpty() && display.contains(needle))
                        return true;
                }
            }
        } catch (Throwable ignored) {
        }

        // Fallback: match by material name (e.g. material MACE)
        try {
            String mat = (it.getType() == null) ? "" : it.getType().name().toLowerCase();
            if (!needle.isEmpty() && mat.contains(needle))
                return true;
        } catch (Throwable ignored) {
        }

        return false;
    }

    // Force a rescan of online players to find the current mace holder.
    // Picks the first online player who matches and sets them as holder; clears
    // otherwise.
    public void rescanMaceHolder() {
        java.util.UUID found = null;
        String maceName = getConfig().getString("settings.mace.item-name", "Mace");
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                if (isPlayerHoldingMace(p)) {
                    found = p.getUniqueId();
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        if (found != null)
            setMaceHolder(found);
        else
            clearMaceHolder();
    }

    // Apply configured lore to all Mace items a player has (inventory, hands,
    // armor)
    // This overload takes the remaining seconds to render into the lore.
    public void applyMaceLoreToPlayer(Player p, long seconds) {
        if (p == null)
            return;
        String loreFmt = getConfig().getString("settings.mace.lore", "&cѕᴇʟꜰ ᴅɪѕᴛʀᴜᴄᴛ {days} {hours} {minutes}");
        String rendered = renderDurationPlaceholders(loreFmt, seconds);
        java.util.List<String> loreLines = new java.util.ArrayList<>();
        loreLines.add(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', rendered));
        try {
            org.bukkit.inventory.PlayerInventory inv = p.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (itemMatchesMace(it, getConfig().getString("settings.mace.item-name", "Mace"))) {
                    if (it.getItemMeta() == null)
                        continue;
                    ItemMeta meta = it.getItemMeta();
                    meta.setLore(loreLines);
                    it.setItemMeta(meta);
                    inv.setItem(i, it);
                }
            }
            // hands
            ItemStack main = inv.getItemInMainHand();
            if (itemMatchesMace(main, getConfig().getString("settings.mace.item-name", "Mace"))) {
                ItemMeta meta = main.getItemMeta();
                if (meta != null) {
                    meta.setLore(loreLines);
                    main.setItemMeta(meta);
                    inv.setItemInMainHand(main);
                }
            }
            ItemStack off = inv.getItemInOffHand();
            if (itemMatchesMace(off, getConfig().getString("settings.mace.item-name", "Mace"))) {
                ItemMeta meta = off.getItemMeta();
                if (meta != null) {
                    meta.setLore(loreLines);
                    off.setItemMeta(meta);
                    inv.setItemInOffHand(off);
                }
            }
            // armor
            ItemStack[] armor = inv.getArmorContents();
            for (int i = 0; i < armor.length; i++) {
                if (itemMatchesMace(armor[i], getConfig().getString("settings.mace.item-name", "Mace"))) {
                    ItemMeta meta = armor[i].getItemMeta();
                    if (meta != null) {
                        meta.setLore(loreLines);
                        armor[i].setItemMeta(meta);
                    }
                }
            }
            inv.setArmorContents(armor);
            p.updateInventory();
        } catch (Throwable ignored) {
        }
    }

    // Backwards-compatible overload that uses configured seconds
    public void applyMaceLoreToPlayer(Player p) {
        long seconds = getConfig().getLong("settings.mace.self-destruct-duration-seconds", 86400L);
        applyMaceLoreToPlayer(p, seconds);
    }

    private String renderDurationPlaceholders(String fmt, long seconds) {
        if (fmt == null)
            return "";
        // Compute totals first so placeholders are consistent.
        long totalHours = seconds / 3600L;
        long totalMinutes = seconds / 60L;
        // Derive days from total hours (so 24h -> 1 day)
        long days = totalHours / 24L;
        // Hours within current day (0-23)
        long hours = (seconds % 86400L) / 3600L;
        // Render minutes as a countdown within the current hour so full-hour values
        // display as "59" at the start (e.g. 86400s -> 59 minutes).
        long minutes = 0L;
        if (seconds > 0) {
            minutes = ((seconds - 1L) % 3600L) / 60L;
        } else {
            minutes = 0L;
        }
        String out = fmt.replace("{days}", Long.toString(days)).replace("{hours}", Long.toString(hours))
                .replace("{minutes}", Long.toString(minutes));
        out = out.replace("{total_hours}", Long.toString(totalHours)).replace("{total_minutes}",
                Long.toString(totalMinutes));
        return out;
    }

    // Queue a one-time update book (pages) to be shown to the next player who
    // joins.
    public synchronized void queueUpdateBook(java.util.List<String> pages) {
        if (pages == null || pages.isEmpty()) {
            this.queuedUpdateBookPages = null;
        } else {
            // make a defensive copy
            this.queuedUpdateBookPages = new java.util.ArrayList<>(pages);
        }
    }

    // Atomically retrieve and clear the queued update book pages. Returns null if
    // none queued.
    public synchronized java.util.List<String> pollAndClearQueuedUpdateBook() {
        if (this.queuedUpdateBookPages == null)
            return null;
        java.util.List<String> out = this.queuedUpdateBookPages;
        this.queuedUpdateBookPages = null;
        return out;
    }

    public synchronized boolean hasQueuedUpdateBook() {
        return this.queuedUpdateBookPages != null && !this.queuedUpdateBookPages.isEmpty();
    }

    // Mark that a player was shown the update book GUI and their next book edit
    // should be treated as the server update
    public void markPlayerAsUpdateWriter(java.util.UUID playerUuid) {
        if (playerUuid == null)
            return;
        awaitingUpdateWriters.add(playerUuid);
    }

    // Remove marking
    public void unmarkPlayerAsUpdateWriter(java.util.UUID playerUuid) {
        if (playerUuid == null)
            return;
        awaitingUpdateWriters.remove(playerUuid);
    }

    public boolean isPlayerMarkedAsUpdateWriter(java.util.UUID playerUuid) {
        if (playerUuid == null)
            return false;
        return awaitingUpdateWriters.contains(playerUuid);
    }
}