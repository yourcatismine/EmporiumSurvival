package com.emporium.survival.commands.admin.player;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.listener.BanListener;
import com.emporium.survival.manager.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.StringUtil;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public class OffendPlugin implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private DatabaseManager dbManager;
    private FileConfiguration offendConfig;

    public OffendPlugin(EmporiumSurvival plugin) {
        this.plugin = plugin;

        try {
            loadOffendConfig();
            this.dbManager = new DatabaseManager(plugin);

            String[] commands = { "offend", "unban", "checkban" };
            for (String cmd : commands) {
                if (plugin.getCommand(cmd) != null) {
                    plugin.getCommand(cmd).setExecutor(this);
                    plugin.getCommand(cmd).setTabCompleter(this);
                }
            }

            plugin.getServer().getPluginManager().registerEvents(new BanListener(this), plugin);
            // plugin.getLogger().info("Offend module loaded successfully!");

        } catch (Exception e) {
            plugin.getLogger().severe("Error enabling Offend module: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void loadOffendConfig() {
        if (!plugin.getDataFolder().exists())
            plugin.getDataFolder().mkdirs();

        File offendDir = new File(plugin.getDataFolder(), "offend");
        if (!offendDir.exists()) {
            offendDir.mkdirs();
        }

        File configFile = new File(offendDir, "config.yml");
        if (!configFile.exists()) {
            try {
                plugin.saveResource("offend/config.yml", false);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not save default offend config: " + e.getMessage());
            }
        }
        offendConfig = YamlConfiguration.loadConfiguration(configFile);

        // Validation: Check if it has the "reasons" section which is unique to
        // offend/config.yml
        if (!offendConfig.contains("reasons")) {
            plugin.getLogger().warning("Offend config appears invalid (missing 'reasons'). Regenerating...");

            // Backup bad config
            File backup = new File(offendDir, "config_bad_" + System.currentTimeMillis() + ".yml");
            if (configFile.renameTo(backup)) {
                plugin.getLogger().info("Backed up invalid config to " + backup.getName());
            }

            // Force regenerate
            try {
                plugin.saveResource("offend/config.yml", true);
                offendConfig = YamlConfiguration.loadConfiguration(configFile);
                plugin.getLogger().info("Regenerated offend config successfully.");
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to regenerate offend config: " + e.getMessage());
            }
        }
    }

    public FileConfiguration getOffendConfig() {
        return (offendConfig != null) ? offendConfig : plugin.getConfig();
    }

    public DatabaseManager getDatabaseManager() {
        return dbManager;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("unban") || command.getName().equalsIgnoreCase("checkban")) {
            if (args.length == 1) {
                // Async fetch to prevent lag on tab complete? Ideally yes, but list is usually
                // small.
                // For now, keeping main thread is okay unless you have 10k banned players.
                List<String> bannedPlayers = dbManager.getBannedPlayerNames();
                return StringUtil.copyPartialMatches(args[0], bannedPlayers, new ArrayList<>());
            }
        }
        if (command.getName().equalsIgnoreCase("offend")) {
            if (args.length == 1)
                return null;
            if (args.length == 2) {
                List<String> reasons = new ArrayList<>();
                if (getOffendConfig().getConfigurationSection("reasons") != null) {
                    reasons.addAll(getOffendConfig().getConfigurationSection("reasons").getKeys(false));
                }
                return StringUtil.copyPartialMatches(args[1], reasons, new ArrayList<>());
            }
        }
        return Collections.emptyList();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // === CHECKBAN ===
        if (command.getName().equalsIgnoreCase("checkban")) {
            if (!sender.hasPermission("emporium.admin.checkban")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Usage: /checkban <player/ID>");
                return true;
            }

            String input = args[0];

            // ASYNC Processing
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                DatabaseManager.BanInfo info = null;

                // 1. Try online player first (Fast)
                Player online = Bukkit.getPlayer(input);
                if (online != null) {
                    info = dbManager.getBanInfo(online.getUniqueId());
                } else {
                    // 2. Try Local DB by Name (Fast, no API call)
                    info = dbManager.getBanInfoByName(input);
                }

                // 3. Try Local DB by ID
                if (info == null) {
                    String cleanId = input.replace("#", "");
                    info = dbManager.getBanInfoById(cleanId);
                }

                // Note: We deliberately DO NOT call Bukkit.getOfflinePlayer(input) here.
                // If they aren't online and aren't in our ban DB, they aren't banned.
                // Calling getOfflinePlayer causes the "Couldn't find profile" error for invalid
                // names.

                DatabaseManager.BanInfo finalInfo = info;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (finalInfo != null
                            && (finalInfo.expire == -1 || finalInfo.expire > System.currentTimeMillis())) {
                        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy HH:mm");
                        String bannedDate = sdf.format(new Date(finalInfo.date));
                        String expiryDate = (finalInfo.expire == -1) ? "Never (Permanent)"
                                : sdf.format(new Date(finalInfo.expire));
                        String bannedBy = (finalInfo.bannedBy != null) ? finalInfo.bannedBy : "Console";
                        String targetDisplay = (finalInfo.playerName != null) ? finalInfo.playerName : input;

                        sender.sendMessage(
                                ChatColor.translateAlternateColorCodes('&', "&c&m---------------------------------"));
                        sender.sendMessage(ChatColor.RED + " Ban Details: " + ChatColor.WHITE + targetDisplay);
                        sender.sendMessage("");
                        sender.sendMessage(ChatColor.RED + " Status: " + ChatColor.GREEN + "Banned");
                        sender.sendMessage(ChatColor.RED + " Reason: " + ChatColor.WHITE + finalInfo.reason);
                        sender.sendMessage(ChatColor.RED + " Ban ID: " + ChatColor.WHITE + "#" + finalInfo.id);
                        sender.sendMessage(ChatColor.RED + " Banned By: " + ChatColor.WHITE + bannedBy);
                        sender.sendMessage(ChatColor.RED + " Date: " + ChatColor.WHITE + bannedDate);
                        sender.sendMessage(ChatColor.RED + " Expires: " + ChatColor.WHITE + expiryDate);
                        sender.sendMessage(
                                ChatColor.translateAlternateColorCodes('&', "&c&m---------------------------------"));
                    } else {
                        sender.sendMessage(ChatColor.RED + "No active ban found for player or ID: " + input);
                    }
                });
            });
            return true;
        }

        // === UNBAN ===
        else if (command.getName().equalsIgnoreCase("unban")) {
            if (!sender.hasPermission("emporium.admin.unban")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Usage: /unban <player>");
                return true;
            }

            String targetName = args[0];
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                DatabaseManager.BanInfo info = dbManager.getBanInfoByName(targetName);
                if (info != null) {
                    // Safe unban by name (verified in DB)
                    dbManager.removeBan(info.playerName);

                    // Reset offense count for the specific reason
                    if (info.uuid != null && info.reasonKey != null) {
                        dbManager.resetOffenseCount(info.uuid, info.reasonKey);
                    }

                    Bukkit.getScheduler().runTask(plugin, () -> sender
                            .sendMessage(
                                    ChatColor.GREEN + "Successfully unbanned " + ChatColor.YELLOW + info.playerName));
                } else {
                    // Player not found in active bans by name.
                    // Fallback: Check if user provided a valid UUID directly?
                    try {
                        UUID u = UUID.fromString(targetName);
                        DatabaseManager.BanInfo uuidInfo = dbManager.getBanInfo(u);
                        if (uuidInfo != null) {
                            dbManager.removeBan(u);

                            if (uuidInfo.reasonKey != null) {
                                dbManager.resetOffenseCount(u.toString(), uuidInfo.reasonKey);
                            }

                            Bukkit.getScheduler().runTask(plugin, () -> sender
                                    .sendMessage(
                                            ChatColor.GREEN + "Successfully unbanned UUID " + ChatColor.YELLOW + u));
                            return;
                        }
                    } catch (IllegalArgumentException ignored) {
                    }

                    // Report failure without attempting API lookup
                    Bukkit.getScheduler().runTask(plugin,
                            () -> sender.sendMessage(ChatColor.RED + "No active ban found for '" + targetName + "'."));
                }
            });
            return true;
        }

        // === OFFEND (BAN) ===
        else if (command.getName().equalsIgnoreCase("offend")) {
            if (!sender.hasPermission("emporium.admin.offend")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /offend <player> <reason>");
                return true;
            }

            String targetName = args[0];
            String reasonKey = args[1];

            if (!getOffendConfig().contains("reasons." + reasonKey)) {
                sender.sendMessage(ChatColor.RED + "Reason '" + reasonKey + "' not found.");
                return true;
            }

            // Try online player first (fast, sync, no lookup lag)
            Player onlineTarget = Bukkit.getPlayer(targetName);
            if (onlineTarget != null) {
                // For online players, getName() is always correct/current
                processOffend(sender, onlineTarget, onlineTarget.getName(), reasonKey);
                return true;
            }

            // Async lookup for offline player
            sender.sendMessage(ChatColor.GRAY + "Looking up player '" + targetName + "'...");
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
                    if (!target.hasPlayedBefore() && !target.isOnline()) {
                        sender.sendMessage(
                                ChatColor.YELLOW + "Warning: " + targetName + " has never played on this server.");
                    }
                    // Pass targetName from args to preserve casing user typed
                    processOffend(sender, target, targetName, reasonKey);
                } catch (Throwable t) {
                    sender.sendMessage(ChatColor.RED + "Error resolving player: " + t.getMessage());
                }
            });
            return true;
        }

        return false;
    }

    private void processOffend(CommandSender sender, OfflinePlayer target, String displayTargetName, String reasonKey) {
        // Enforce Async for DB operations (this method should be called from async or
        // wrapped in async if not)
        // Since we call this from both sync(online) and async(offline), we need to
        // ensure thread safety
        // But `Bukkit.getPlayer` returns Player which is safe, but DB ops must be
        // async.
        // Let's ensure this runs on async thread.

        if (Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin,
                    () -> processOffend(sender, target, displayTargetName, reasonKey));
            return;
        }

        UUID targetUUID = target.getUniqueId();
        // Use the display name passed in (either legitimate online name, or manual
        // offline override)
        String targetName = displayTargetName != null ? displayTargetName
                : (target.getName() != null ? target.getName() : "Unknown");

        // 1. Read & Calculate (Background Thread)
        int currentCount = dbManager.getOffenseCount(targetUUID, reasonKey);
        int newCount = currentCount + 1;

        // 2. Write New Count (Background Thread)
        dbManager.setOffenseCount(targetUUID, reasonKey, newCount);

        // 3. Logic config
        String path = "reasons." + reasonKey;
        String rawDuration = getOffendConfig().getString(path + ".offenses." + newCount);
        if (rawDuration == null) {
            int maxDefined = 0;
            if (getOffendConfig().getConfigurationSection(path + ".offenses") != null) {
                for (String key : getOffendConfig().getConfigurationSection(path + ".offenses").getKeys(false)) {
                    try {
                        int num = Integer.parseInt(key);
                        if (num > maxDefined)
                            maxDefined = num;
                    } catch (Exception ignored) {
                    }
                }
                rawDuration = getOffendConfig().getString(path + ".offenses." + maxDefined);
            }
        }
        if (rawDuration == null)
            rawDuration = "30d";

        String displayReason = getOffendConfig().getString(path + ".display_reason", "Banned");
        boolean wipeData = getOffendConfig().getBoolean(path + ".delete_data", false);
        long expiresAt = parseDuration(rawDuration);
        String banId = String.valueOf(new Random().nextInt(900) + 100);

        // 4. Write Ban to DB (Background Thread - The heaviest part)
        dbManager.addBan(targetUUID, targetName, banId, reasonKey, displayReason, newCount,
                System.currentTimeMillis(), expiresAt, sender.getName());

        // 5. Switch back to Main Thread for Kick & Effects
        String finalRawDuration = rawDuration; // For lambda
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (wipeData)
                wipePlayerData(target);

            if (target.isOnline()) {
                String kickMsg = ChatColor.translateAlternateColorCodes('&',
                        "&cYou have been banned.\n&fReason: " + displayReason);
                ((Player) target).kickPlayer(kickMsg);
            }

            String readableDuration = finalRawDuration.endsWith("d") ? finalRawDuration.replace("d", " Day")
                    : finalRawDuration;
            String msg1 = getOffendConfig().getString("messages.admin_line_1", "&cPunished. Offense: %count%");
            String msg2 = getOffendConfig().getString("messages.admin_line_2", "&cBanned %player% for %duration%");

            sender.sendMessage(
                    ChatColor.translateAlternateColorCodes('&', msg1.replace("%count%", String.valueOf(newCount))));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', msg2
                    .replace("%player%", targetName)
                    .replace("%duration%", readableDuration)
                    .replace("%reason%", displayReason)));
        });

    }

    private long parseDuration(String str) {
        if (str == null || str.equalsIgnoreCase("permanent"))
            return -1;
        Calendar cal = Calendar.getInstance();
        if (str.endsWith("d"))
            cal.add(Calendar.DAY_OF_MONTH, Integer.parseInt(str.replace("d", "")));
        else if (str.endsWith("m"))
            cal.add(Calendar.MINUTE, Integer.parseInt(str.replace("m", "")));
        return cal.getTimeInMillis();
    }

    private void wipePlayerData(OfflinePlayer target) {
        try {
            // 1. Wipe Economy (Money)
            try {
                net.milkbowl.vault.economy.Economy econ = plugin.getServer().getServicesManager()
                        .getRegistration(net.milkbowl.vault.economy.Economy.class).getProvider();
                if (econ != null && econ.hasAccount(target)) {
                    econ.withdrawPlayer(target, econ.getBalance(target));
                }
            } catch (Throwable ignored) {
            }

            // 2. Wipe Shards & Custom PlayerData
            try {
                com.emporium.survival.manager.PlayerData pd = plugin.getPlayerDataManager().get(target.getUniqueId());
                if (pd != null) {
                    pd.setShards(0);
                    pd.setShopSpent(0);
                    pd.getAllKeys().clear(); // Wipe all keys
                    plugin.getPlayerDataManager().savePlayer(target.getUniqueId());
                }
            } catch (Throwable ignored) {
            }

            // 3. Wipe Auctions
            try {
                com.emporium.survival.manager.AuctionManager am = plugin.getAuctionManager();
                if (am != null) {
                    // Remove from global list
                    List<com.emporium.survival.manager.AuctionItem> toRemove = new ArrayList<>();
                    for (com.emporium.survival.manager.AuctionItem item : am.getAllAuctions()) {
                        if (item.getOwnerUUID().equals(target.getUniqueId())) {
                            toRemove.add(item);
                        }
                    }
                    for (com.emporium.survival.manager.AuctionItem item : toRemove) {
                        am.removeAuction(item);
                    }

                    // Remove from player's personal auction DB (requires a dummy item to match
                    // owner, or iteration?
                    // Actually AuctionManager doesn't expose a "wipe all for player" easily without
                    // iterating.
                    // But we can delete the player's auction DB file directly!
                    File playerAuctionFile = new File(plugin.getDataFolder(),
                            "resources/economy/auction/players/" + target.getUniqueId() + "-auction.db");
                    if (playerAuctionFile.exists()) {
                        playerAuctionFile.delete();
                    }
                }
            } catch (Throwable ignored) {
            }

            // 4. Wipe Sell History (SellHistoryCommand)
            try {
                File sellFile = new File("src/main/resources/economy/sell/" + target.getUniqueId() + "-history.db");
                if (sellFile.exists()) {
                    sellFile.delete();
                }
            } catch (Throwable ignored) {
            }

            // 5. Wipe Vanilla Data (Inventory, EnderChest, Stats)
            if (target.isOnline()) {
                Player p = (Player) target;
                p.getInventory().clear();
                p.getEnderChest().clear();
                p.setExp(0);
                p.setLevel(0);
                p.setHealth(0);

                // Reset General Stats
                try {
                    p.setStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE, 0);
                    p.setStatistic(org.bukkit.Statistic.PLAYER_KILLS, 0);
                    p.setStatistic(org.bukkit.Statistic.DEATHS, 0);
                    p.setStatistic(org.bukkit.Statistic.MOB_KILLS, 0);
                } catch (Throwable ignored) {
                }

                // Reset Block Stats (Placed/Broken)
                for (org.bukkit.Material m : org.bukkit.Material.values()) {
                    try {
                        if (m.isBlock()) {
                            try {
                                p.setStatistic(org.bukkit.Statistic.MINE_BLOCK, m, 0);
                            } catch (Throwable ignored) {
                            }
                        }
                        if (m.isItem()) {
                            try {
                                p.setStatistic(org.bukkit.Statistic.USE_ITEM, m, 0);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                // Delete player.dat file for offline players (wipes inv, echest, stats,
                // location)
                File worldFolder = Bukkit.getWorlds().get(0).getWorldFolder();
                File playerData = new File(worldFolder, "playerdata/" + target.getUniqueId() + ".dat");
                if (playerData.exists())
                    playerData.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public void systemBan(OfflinePlayer target, String reason, String source) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            // Check if player is already permanently banned
            if (dbManager.isBanned(target.getUniqueId())) {
                DatabaseManager.BanInfo existingBan = dbManager.getBanInfo(target.getUniqueId());
                if (existingBan != null && existingBan.expire == -1) {
                    // Player is already permanently banned, just kick them if online
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (target.isOnline()) {
                            String kickMsg = ChatColor.translateAlternateColorCodes('&',
                                    "&cYou have been banned.\n&fReason: " + existingBan.reason);
                            ((Player) target).kickPlayer(kickMsg);
                        }
                        plugin.getLogger().info(
                                "Player " + target.getName() + " tried to join but is already permanently banned.");
                    });
                    return; // Don't add another ban entry
                }
            }

            String banId = String.valueOf(new Random().nextInt(900) + 100);

            // Permanent ban for system detected exploits
            long expiresAt = -1;
            int offenseCount = 0; // System bans don't have offense counts

            // Log to DB
            dbManager.addBan(target.getUniqueId(),
                    target.getName(),
                    banId,
                    "EXPLOIT", // Internal key
                    reason, // Display reason (the custom one we pass)
                    offenseCount,
                    System.currentTimeMillis(),
                    expiresAt,
                    source); // Banned By

            // Kick player & Wipe Data (Sync)
            Bukkit.getScheduler().runTask(plugin, () -> {
                // Wipe player data on main thread
                wipePlayerData(target);

                if (target.isOnline()) {
                    String kickMsg = ChatColor.translateAlternateColorCodes('&',
                            "&cYou have been banned.\n&fReason: " + reason);
                    ((Player) target).kickPlayer(kickMsg);
                }
                plugin.getLogger().warning("System Ban: " + target.getName() + " for " + reason);
            });
        });
    }
}