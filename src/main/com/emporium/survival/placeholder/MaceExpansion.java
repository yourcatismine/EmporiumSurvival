package com.emporium.survival.placeholder;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.emporium.survival.EmporiumSurvival;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;

/**
 * PlaceholderAPI expansion providing mace-related placeholders.
 */
public class MaceExpansion extends PlaceholderExpansion {

	private final EmporiumSurvival plugin;

	public MaceExpansion(EmporiumSurvival plugin) {
		this.plugin = plugin;
	}

	@Override
	public String getIdentifier() {
		return "emporium";
	}

	@Override
	public String getAuthor() {
		return String.join(",", plugin.getDescription().getAuthors());
	}

	@Override
	public String getVersion() {
		return plugin.getDescription().getVersion();
	}

	@Override
	public boolean persist() {
		return true;
	}

	@Override
	public boolean canRegister() {
		return true;
	}

	@Override
	public String onRequest(OfflinePlayer player, String params) {
		if (params == null) return "";

		String key = params.toLowerCase(Locale.ROOT);
		switch (key) {
			case "mace":
			case "player_mace":
			case "mace_holder":
				return resolveMaceHolder();
			default:
				return null;
		}
	}

	private String resolveMaceHolder() {
		UUID holder = plugin.getMaceHolder();
		if (holder == null) return "None";

		// Use OfflinePlayer so we can still show the name if the holder is offline.
		org.bukkit.OfflinePlayer offline = Bukkit.getOfflinePlayer(holder);
		String name = (offline != null && offline.getName() != null) ? offline.getName() : null;
		if (name != null) return name;

		Player player = Bukkit.getPlayer(holder);
		return (player != null) ? player.getName() : holder.toString();
	}
}
