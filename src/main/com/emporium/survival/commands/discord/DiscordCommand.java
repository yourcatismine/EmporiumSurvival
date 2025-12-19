package com.emporium.survival.commands.discord;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.Sound;

public class DiscordCommand implements CommandExecutor {
    private final EmporiumSurvival plugin;

    public DiscordCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        Player player = (Player) sender;
        FileConfiguration config = plugin.getConfig();

        String message = config.getString("settings.discord.message", null);
        if (message == null || message.trim().isEmpty()) {
            message = config.getString("discord.message", "&aJoin our Discord: &bhttps://discord.gg/example");
        }
        String link = config.getString("settings.discord.link", null);
        if (link == null || link.trim().isEmpty()) {
            link = config.getString("discord.link", "https://discord.gg/example");
        }

        // Create clickable message
        TextComponent textComponent = new TextComponent(color(message));
        textComponent.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, link));

        player.spigot().sendMessage(textComponent);

        // Play sound
        String soundStr = config.getString("settings.discord.sound", null);
        if (soundStr == null) soundStr = config.getString("discord.sound", null);
        if (soundStr != null && !soundStr.isEmpty()) {
            try {
                Sound sound = Sound.valueOf(soundStr.replace("minecraft:", "").toUpperCase());
                player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid sound in config: " + soundStr);
            }
        }

        return true;
    }

    private String color(String input) {
        if (input == null) return "";
        return ChatColor.translateAlternateColorCodes('&', input);
    }
}
