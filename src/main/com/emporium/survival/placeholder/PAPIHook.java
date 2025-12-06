package com.emporium.survival.placeholder;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import com.emporium.survival.EmporiumSurvival;

/**
 * Registers PlaceholderAPI expansions when PlaceholderAPI is available.
 */
public final class PAPIHook {

	private final EmporiumSurvival plugin;

	public PAPIHook(EmporiumSurvival plugin) {
		this.plugin = plugin;
	}

	/**
	 * Register custom placeholders for the plugin.
	 */
	public void register() {
		Plugin papi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI");
		if (papi == null || !papi.isEnabled()) {
			plugin.getLogger().info("PlaceholderAPI not found; skipping placeholder registration.");
			return;
		}

		boolean registered = new MaceExpansion(plugin).register();
		if (registered) {
			plugin.getLogger().info("Registered PlaceholderAPI placeholders (e.g. %emporium_mace%).");
		} else {
			plugin.getLogger().warning("Failed to register PlaceholderAPI placeholders.");
		}
	}
}
