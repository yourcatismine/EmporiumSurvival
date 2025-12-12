package com.emporium.survival.events;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.Sound;
import net.md_5.bungee.api.ChatColor;

import com.emporium.survival.EmporiumSurvival;

public class SupplyDrops implements Listener {

	private final EmporiumSurvival plugin;
	private final File configFile;
	private YamlConfiguration config;

	private BossBar bossBar;
	private BukkitRunnable countdownTask;
	private boolean active = false;
	private long countdownTicks;
	private long countdownTotalTicks;
	private final Random random = new Random();
	private final Set<String> ignoredWorlds = new HashSet<>();
	private final Set<Material> blockedBottomBlocks = new HashSet<>();
	private int flashLastSeconds = 5;
	private Location lastDropChest = null;
	private File lootDbFile;
	private YamlConfiguration lootDb;
	private static final long VISIBILITY_THRESHOLD_TICKS = 3 * 60 * 20; // 3 minutes

	public SupplyDrops(EmporiumSurvival plugin) {
		this.plugin = plugin;
		this.configFile = new File(plugin.getDataFolder(), "events" + File.separator + "supply_drops.yml");
	}

	public void start() {
		loadConfig();
		if (!config.getBoolean("enabled", true)) return;

		PluginManager pm = plugin.getServer().getPluginManager();
		pm.registerEvents(this, plugin);

		double initialDelayMinutes = config.getDouble("initial-delay-minutes", 5.0);
		scheduleCountdownMinutes(initialDelayMinutes);
	}

	public void shutdown() {
		if (countdownTask != null) countdownTask.cancel();
		if (bossBar != null) {
			bossBar.removeAll();
			bossBar = null;
		}
	}

	private void loadConfig() {
		if (!configFile.exists()) {
			configFile.getParentFile().mkdirs();
			plugin.saveResource("events/supply_drops.yml", false);
		}
		this.config = YamlConfiguration.loadConfiguration(configFile);
		lootDbFile = new File(plugin.getDataFolder(), "supply_drops.db");
		lootDb = YamlConfiguration.loadConfiguration(lootDbFile);
		ignoredWorlds.clear();
		ignoredWorlds.addAll(config.getStringList("ignored-worlds"));
		blockedBottomBlocks.clear();
		for (String name : config.getStringList("drops.blacklist-blocks")) {
			Material mat = Material.matchMaterial(name);
			if (mat != null) blockedBottomBlocks.add(mat);
		}
		flashLastSeconds = config.getInt("bossbar.flash-last-seconds", 5);
	}

	private void scheduleCountdownMinutes(double minutes) {
		long ticks = Math.max(1, (long) Math.round(minutes * 60 * 20));
		scheduleCountdownTicks(ticks);
	}

	private void scheduleCountdownTicks(long ticks) {
		if (bossBar == null) createBossBar();
		countdownTicks = ticks;
		countdownTotalTicks = ticks;
		if (bossBar != null) {
			bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&eSupply drop in {time}"), ticks));
			bossBar.setColor(BarColor.YELLOW);
			bossBar.setStyle(parseStyle(config.getString("bossbar.style", "SEGMENTED_20")));
			updateBossBarPlayers();
			bossBar.setVisible(ticks <= VISIBILITY_THRESHOLD_TICKS);
		}
		if (countdownTask != null) countdownTask.cancel();
		countdownTask = new BukkitRunnable() {
			@Override
			public void run() {
				if (countdownTicks <= 0) {
					startDrop();
					return;
				}
				if (countdownTicks <= flashLastSeconds * 20) {
					if (bossBar == null) createBossBar();
					if (bossBar != null) {
						bossBar.setColor(randomColor());
					}
					playCountdownSound();
				}
				if (bossBar != null) {
					bossBar.setVisible(countdownTicks <= VISIBILITY_THRESHOLD_TICKS);
					bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&eSupply drop in {time}"), countdownTicks));
					bossBar.setProgress(Math.max(0.0, Math.min(1.0, countdownTicks / (double) countdownTotalTicks)));
				}
				countdownTicks -= 20; // update once per second
			}
		};
		countdownTask.runTaskTimer(plugin, 0L, 20L);
	}

	private void startDrop() {
		if (countdownTask != null) countdownTask.cancel();
		countdownTask = null;
		active = true;
		if (bossBar == null) createBossBar();
		if (bossBar != null) {
			bossBar.setColor(BarColor.YELLOW);
			bossBar.setTitle(format(config.getString("bossbar.title-active", "&6Supply drop falling!"), 0));
			bossBar.setProgress(1.0);
			bossBar.setVisible(true);
			updateBossBarPlayers();
		}

		Location dropLocation = chooseLocation();
		if (dropLocation == null) {
			plugin.getLogger().warning("SupplyDrops: no suitable world found (all ignored?). Skipping this cycle.");
			long intervalTicks = Math.max(1, (long) Math.round(config.getDouble("interval-minutes", 30.0) * 60 * 20));
			scheduleCountdownTicks(intervalTicks);
			active = false;
			return;
		}

		dropCrate(dropLocation);

		long activeSeconds = Math.max(30, config.getLong("drops.loot-window-seconds", 180));
		long intervalTicks = Math.max(1, (long) Math.round(config.getDouble("interval-minutes", 30.0) * 60 * 20));

		new BukkitRunnable() {
			long remaining = activeSeconds;
			@Override
			public void run() {
				if (remaining <= 0) {
					removeLastChest();
					active = false;
					scheduleCountdownTicks(intervalTicks);
					this.cancel();
					return;
				}
					if (remaining <= flashLastSeconds) {
						if (bossBar == null) createBossBar();
						if (bossBar != null) bossBar.setColor(randomColor());
						playCountdownSound();
					}
					if (bossBar != null) {
						bossBar.setVisible(true);
						bossBar.setTitle(format(config.getString("bossbar.title-active", "&6Supply drop active! {time}"), remaining * 20));
						bossBar.setProgress(Math.max(0.0, Math.min(1.0, remaining / (double) activeSeconds)));
					}
				remaining--;
			}
		}.runTaskTimer(plugin, 0L, 20L);
	}

	private void createBossBar() {
		bossBar = Bukkit.createBossBar("Supply drop", BarColor.YELLOW, BarStyle.SEGMENTED_20);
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

	private Location chooseLocation() {
		List<World> allowed = new ArrayList<>();
		for (World w : Bukkit.getWorlds()) {
			if (!isIgnored(w)) allowed.add(w);
		}
		if (allowed.isEmpty()) return null;

		double minRadius = config.getDouble("drops.radius-min", 150.0);
		double maxRadius = Math.max(minRadius + 1, config.getDouble("drops.radius-max", 500.0));
		int dropHeightSetting = config.getInt("drops.drop-height", 200);

		// Try multiple times to find a non-blacklisted ground block
		for (int attempt = 0; attempt < 40; attempt++) {
			World world = allowed.get(random.nextInt(allowed.size()));
			Location spawn = world.getSpawnLocation();
			double angle = random.nextDouble() * Math.PI * 2;
			double radius = minRadius + (random.nextDouble() * (maxRadius - minRadius));
			double x = spawn.getX() + Math.cos(angle) * radius;
			double z = spawn.getZ() + Math.sin(angle) * radius;
			int groundY = world.getHighestBlockYAt((int) Math.round(x), (int) Math.round(z));
			Material ground = world.getBlockAt((int) Math.round(x), groundY, (int) Math.round(z)).getType();
			if (blockedBottomBlocks.contains(ground)) {
				continue; // avoid water/lava/etc
			}
			int dropHeight = (int) Math.max(groundY + 5, dropHeightSetting);
			return new Location(world, x, dropHeight, z);
		}
		return null;
	}

	private void dropCrate(Location drop) {
		int groundY = drop.getWorld().getHighestBlockYAt(drop.getBlockX(), drop.getBlockZ());
		Location chestLoc = new Location(drop.getWorld(), drop.getBlockX(), groundY + 1, drop.getBlockZ());
		chestLoc.getBlock().setType(Material.CHEST);
		lastDropChest = chestLoc;
		if (chestLoc.getBlock().getState() instanceof Chest chest) {
			List<ItemStack> loot = pickLoot();
			int slot = 0;
			for (ItemStack item : loot) {
				if (slot >= chest.getBlockInventory().getSize()) break;
				chest.getBlockInventory().setItem(slot++, item);
			}
		}

		String message = config.getString("drops.announce", "&6Supply drop landed at &e{world} &7x:{x} y:{y} z:{z}");
		String formatted = message
				.replace("{world}", chestLoc.getWorld().getName())
				.replace("{x}", String.valueOf(chestLoc.getBlockX()))
				.replace("{y}", String.valueOf(chestLoc.getBlockY()))
				.replace("{z}", String.valueOf(chestLoc.getBlockZ()));
		Bukkit.broadcastMessage(format(formatted, 0));

		sendDropTitle(chestLoc);

		String soundName = config.getString("drops.sound", "minecraft:entity.ender_dragon.growl");
		try {
			Sound s = Sound.valueOf(soundName.toUpperCase());
			chestLoc.getWorld().playSound(chestLoc, s, 1.0f, 1.0f);
		} catch (IllegalArgumentException ignored) {
			// custom namespaced sound could be played through API, skip if invalid
		}
	}

	private void sendDropTitle(Location chestLoc) {
		String titleRaw = config.getString("drops.title.main", "<#F97300>&lѕ<#F97300>&lᴜ<#F97300>&lᴘ<#F97300>&lᴘ<#F97300>&lʟ<#F97300>&lʏ <#F97300>&lʟ<#F97300>&lᴀ<#F97300>&lɴ<#F97300>&lᴅ<#F97300>&lᴇ<#F97300>&lᴅ");
		String subtitleRaw = config.getString("drops.title.subtitle", "{world}︱{x},{y},{z}");
		String soundRaw = config.getString("drops.title.sound", "minecraft:entity.ender_dragon.growl");

		String subtitle = subtitleRaw
				.replace("{world}", chestLoc.getWorld().getName())
				.replace("{x}", String.valueOf(chestLoc.getBlockX()))
				.replace("{y}", String.valueOf(chestLoc.getBlockY()))
				.replace("{z}", String.valueOf(chestLoc.getBlockZ()));

		String coloredTitle = colorizeHex(titleRaw);
		String coloredSubtitle = colorizeHex(subtitle);

		for (Player p : Bukkit.getOnlinePlayers()) {
			p.sendTitle(coloredTitle, coloredSubtitle, 10, 60, 10);
			playSoundFlexible(p, soundRaw);
		}
	}

	private List<ItemStack> pickLoot() {
		ConfigurationSection tiers = config.getConfigurationSection("drops.tiers");
		if (tiers == null || tiers.getKeys(false).isEmpty()) {
			return defaultLoot();
		}
		double roll = random.nextDouble();
		double cumulative = 0.0;
		List<ItemStack> chosen = defaultLoot();
		for (String key : tiers.getKeys(false)) {
			double weight = tiers.getDouble(key + ".chance", 0.0);
			if (weight <= 0) continue;
			cumulative += weight;
			if (roll <= cumulative) {
				List<ItemStack> fromDb = getTierItemsFromDb(key);
				chosen = fromDb.isEmpty() ? loadItems(tiers.getConfigurationSection(key + ".items")) : fromDb;
				break;
			}
		}
		if (chosen.isEmpty()) chosen = defaultLoot();
		return chosen;
	}

	private List<ItemStack> defaultLoot() {
		List<ItemStack> loot = new ArrayList<>();
		loot.add(new ItemStack(Material.COOKED_BEEF, 16));
		loot.add(new ItemStack(Material.GOLDEN_APPLE, 2));
		loot.add(new ItemStack(Material.IRON_SWORD, 1));
		loot.add(new ItemStack(Material.EXPERIENCE_BOTTLE, 16));
		return loot;
	}

	private List<ItemStack> loadItems(ConfigurationSection section) {
		List<ItemStack> items = new ArrayList<>();
		if (section == null) return items;
		for (String key : section.getKeys(false)) {
			String typeName = section.getString(key + ".type", "");
			Material mat = Material.matchMaterial(typeName);
			if (mat == null) continue;
			int amount = Math.max(1, section.getInt(key + ".amount", 1));
			ItemStack stack = new ItemStack(mat, amount);
			ConfigurationSection enchSec = section.getConfigurationSection(key + ".enchants");
			if (enchSec != null) {
				ItemMeta meta = stack.getItemMeta();
				for (String enchKey : enchSec.getKeys(false)) {
					Enchantment ench = Enchantment.getByName(enchKey.toUpperCase());
					int level = enchSec.getInt(enchKey, 1);
					if (ench != null && meta != null) {
						meta.addEnchant(ench, level, true);
					}
				}
				if (meta != null) stack.setItemMeta(meta);
			}
			items.add(stack);
		}
		return items;
	}

	private BarColor randomColor() {
		BarColor[] colors = BarColor.values();
		return colors[random.nextInt(colors.length)];
	}

	private void playCountdownSound() {
		for (Player p : Bukkit.getOnlinePlayers()) {
			p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BANJO, 1.0f, 1.0f);
		}
	}

	private String colorizeHex(String input) {
		if (input == null) return "";
		Pattern pattern = Pattern.compile("<#([A-Fa-f0-9]{6})>");
		Matcher matcher = pattern.matcher(input);
		StringBuffer sb = new StringBuffer();
		while (matcher.find()) {
			String hex = matcher.group(1);
			matcher.appendReplacement(sb, ChatColor.of("#" + hex).toString());
		}
		matcher.appendTail(sb);
		return ChatColor.translateAlternateColorCodes('&', sb.toString());
	}

	private void playSoundFlexible(Player player, String soundName) {
		if (soundName == null || soundName.isEmpty()) return;
		try {
			Sound s = Sound.valueOf(soundName.toUpperCase());
			player.playSound(player.getLocation(), s, 1.0f, 1.0f);
			return;
		} catch (IllegalArgumentException ignored) {
			// try namespaced string
		}
		player.playSound(player.getLocation(), soundName, 1.0f, 1.0f);
	}

	private void removeLastChest() {
		if (lastDropChest == null) return;
		try {
			if (lastDropChest.getBlock().getState() instanceof Chest chest) {
				chest.getBlockInventory().clear();
			}
			lastDropChest.getBlock().setType(Material.AIR);
		} catch (Throwable ignored) {
			// safe cleanup best-effort
		}
		lastDropChest = null;
	}

	// Admin GUI helpers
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
		// clone to avoid mutating config objects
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
			plugin.getLogger().warning("Failed to save supply_drops.db: " + e.getMessage());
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

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		if (bossBar != null) bossBar.addPlayer(event.getPlayer());
	}
}
