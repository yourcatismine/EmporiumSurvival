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

		// Register our placeholders via PlaceholderAPI expansion
		try {
			new com.emporium.survival.placeholder.EmporiumPlaceholders(plugin).register();
			// plugin.getLogger().info("Registered Emporium placeholders with
			// PlaceholderAPI.");
		} catch (Throwable t) {
			plugin.getLogger().warning("Failed to register Emporium placeholders: " + t.getMessage());
		}
	}
}
