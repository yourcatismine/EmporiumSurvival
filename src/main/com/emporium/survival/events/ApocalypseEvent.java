package com.emporium.survival.events;

import java.io.File;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.Sound;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatColor;

import java.util.regex.Pattern;
import java.util.regex.Matcher;

import com.emporium.survival.EmporiumSurvival;

public class ApocalypseEvent implements Listener {

	private final EmporiumSurvival plugin;
	private final File configFile;
	private YamlConfiguration config;

	private BossBar bossBar;
	private BukkitRunnable countdownTask;
	private BukkitRunnable waveTask;
	private boolean active = false;
	private long countdownTicks;
	private long countdownTotalTicks;
	private final Set<String> ignoredWorlds = new HashSet<>();
	private final Random random = new Random();
	private int flashLastSeconds = 5;
	private String startSound = "minecraft:event.mob_effect.raid_omen";
	private static final Pattern HEX_PATTERN = Pattern.compile("(?i)&#([0-9a-fA-F]{6})");
	private static final Pattern HEX_PATTERN_ALT = Pattern.compile("(?i)<#([0-9a-fA-F]{6})>");
	private static final long VISIBILITY_THRESHOLD_TICKS = 3 * 60 * 20; // 3 minutes

	public ApocalypseEvent(EmporiumSurvival plugin) {
		this.plugin = plugin;
		this.configFile = new File(plugin.getDataFolder(), "events" + File.separator + "apocalypse.yml");
	}

	public void start() {
		loadConfig();
		if (!config.getBoolean("enabled", true)) return;

		PluginManager pm = plugin.getServer().getPluginManager();
		pm.registerEvents(this, plugin);

		double initialDelayMinutes = config.getDouble("initial-delay-minutes", 10.0);
		scheduleCountdownMinutes(initialDelayMinutes);
	}

	public void shutdown() {
		if (countdownTask != null) countdownTask.cancel();
		if (waveTask != null) waveTask.cancel();
		if (bossBar != null) {
			bossBar.removeAll();
			bossBar = null;
		}
	}

	private void loadConfig() {
		if (!configFile.exists()) {
			configFile.getParentFile().mkdirs();
			plugin.saveResource("events/apocalypse.yml", false);
		}
		this.config = YamlConfiguration.loadConfiguration(configFile);
		ignoredWorlds.clear();
		ignoredWorlds.addAll(config.getStringList("ignored-worlds"));
		flashLastSeconds = config.getInt("bossbar.flash-last-seconds", 5);
		startSound = config.getString("bossbar.start-sound", "minecraft:event.mob_effect.raid_omen");
	}

	private void scheduleCountdownMinutes(double minutes) {
		long ticks = Math.max(1, (long) Math.round(minutes * 60 * 20));
		scheduleCountdownTicks(ticks);
	}

	private void scheduleCountdownTicks(long ticks) {
		if (bossBar == null) createBossBar();
		countdownTicks = ticks;
		countdownTotalTicks = ticks;
		bossBar.setColor(BarColor.RED);
		bossBar.setStyle(parseStyle(config.getString("bossbar.style", "SEGMENTED_20")));
		bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&cApocalypse in {time}"), ticks));
		bossBar.setProgress(1.0);
		updateBossBarPlayers();
		bossBar.setVisible(ticks <= VISIBILITY_THRESHOLD_TICKS);
		if (countdownTask != null) countdownTask.cancel();
		countdownTask = new BukkitRunnable() {
			@Override
			public void run() {
				if (countdownTicks <= 0) {
					playStartSound();
					beginApocalypse();
					return;
				}
				if (countdownTicks <= flashLastSeconds * 20) {
					bossBar.setColor(randomColor());
					playSoundFlexibleForAll("minecraft:block.note_block.banjo");
				}
				bossBar.setVisible(countdownTicks <= VISIBILITY_THRESHOLD_TICKS);
				bossBar.setTitle(format(config.getString("bossbar.title-waiting", "&cApocalypse in {time}"), countdownTicks));
				bossBar.setProgress(Math.max(0.0, Math.min(1.0, countdownTicks / (double) countdownTotalTicks)));
				countdownTicks -= 20;
			}
		};
		countdownTask.runTaskTimer(plugin, 0L, 20L);
	}

	private void beginApocalypse() {
		active = true;
		if (countdownTask != null) countdownTask.cancel();
		bossBar.setColor(BarColor.PURPLE);
		long durationSeconds = Math.max(60, config.getLong("duration-minutes", 20L) * 60L);
		bossBar.setTitle(format(config.getString("bossbar.title-active", "&4Apocalypse active ({time})"), durationSeconds * 20));
		bossBar.setVisible(true);
		updateBossBarPlayers();
		sendConfiguredTitle("titles.start.title", "titles.start.subtitle");
		sendConfiguredActionbar("actionbar.start");

		long waveIntervalSeconds = Math.max(10, config.getLong("apocalypse.wave-interval-seconds", 30));
		waveTask = new BukkitRunnable() {
			@Override
			public void run() {
				spawnWave();
			}
		};
		waveTask.runTaskTimer(plugin, 0L, waveIntervalSeconds * 20L);

		long intervalTicks = Math.max(1, (long) Math.round(config.getDouble("interval-minutes", 90.0) * 60 * 20));
		new BukkitRunnable() {
			long remainingSeconds = durationSeconds;
			@Override
			public void run() {
				if (remainingSeconds <= 0) {
					endApocalypse();
					scheduleCountdownTicks(intervalTicks);
					this.cancel();
					return;
				}
				bossBar.setTitle(format(config.getString("bossbar.title-active", "&4Apocalypse active ({time})"), remainingSeconds * 20));
				bossBar.setProgress(Math.max(0.0, Math.min(1.0, remainingSeconds / (double) durationSeconds)));
				remainingSeconds--;
			}
		}.runTaskTimer(plugin, 0L, 20L);
	}

	private void endApocalypse() {
		active = false;
		if (waveTask != null) waveTask.cancel();
	}

	private void spawnWave() {
		int zombiesPerWave = Math.max(4, config.getInt("apocalypse.zombie-wave-size", 12));
		int perPlayer = Math.max(1, config.getInt("apocalypse.extra-zombies-per-player", 3));

		for (World world : Bukkit.getWorlds()) {
			if (isIgnored(world)) continue;

			Location spawnLoc = world.getSpawnLocation();
			for (int i = 0; i < zombiesPerWave; i++) {
				world.spawnEntity(randomNearby(spawnLoc, 16), EntityType.ZOMBIE);
			}

			for (Player player : world.getPlayers()) {
				for (int i = 0; i < perPlayer; i++) {
					world.spawnEntity(randomNearby(player.getLocation(), 12), EntityType.ZOMBIE);
				}
			}

		}
	}

	private Location randomNearby(Location base, int radius) {
		double dx = (random.nextDouble() * radius * 2) - radius;
		double dz = (random.nextDouble() * radius * 2) - radius;
		Location loc = base.clone().add(dx, 0, dz);
		int y = base.getWorld().getHighestBlockYAt(loc.getBlockX(), loc.getBlockZ());
		loc.setY(y + 1);
		return loc;
	}

	private void createBossBar() {
		bossBar = Bukkit.createBossBar("Apocalypse", BarColor.RED, BarStyle.SEGMENTED_20);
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

	private void playStartSound() {
		if (startSound == null || startSound.isEmpty()) return;
		playSoundFlexibleForAll(startSound);
	}

	private void playSoundFlexible(Player player, String soundName) {
		if (soundName == null || soundName.isEmpty()) return;
		try {
			Sound s = Sound.valueOf(soundName.toUpperCase());
			player.playSound(player.getLocation(), s, 1.0f, 1.0f);
			return;
		} catch (IllegalArgumentException ignored) {
			// try namespaced
		}
		player.playSound(player.getLocation(), soundName, 1.0f, 1.0f);
	}

	private void playSoundFlexibleForAll(String soundName) {
		for (Player p : Bukkit.getOnlinePlayers()) {
			playSoundFlexible(p, soundName);
		}
	}

	private void sendConfiguredTitle(String titlePath, String subtitlePath) {
		String rawTitle = config.getString(titlePath, "");
		String rawSub = config.getString(subtitlePath, "");
		String title = colorize(rawTitle);
		String sub = colorize(rawSub);
		if (title.isEmpty() && sub.isEmpty()) return;
		for (Player p : Bukkit.getOnlinePlayers()) {
			try { p.sendTitle(title, sub, 10, 60, 10); } catch (Throwable ignored) {}
		}
	}

	private void sendConfiguredActionbar(String path) {
		String raw = config.getString(path, "");
		String msg = colorize(raw);
		if (msg.isEmpty()) return;
		TextComponent comp = new TextComponent(msg);
		for (Player p : Bukkit.getOnlinePlayers()) {
			p.spigot().sendMessage(ChatMessageType.ACTION_BAR, comp);
		}
	}

	private String colorize(String raw) {
		if (raw == null) return "";
		String step = ChatColor.translateAlternateColorCodes('&', raw);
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

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		if (bossBar != null) bossBar.addPlayer(event.getPlayer());
	}
}
