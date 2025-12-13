package com.emporium.survival.commands.discord;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.link.LinkService;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.Sound;

public class LinkCommand implements CommandExecutor {
    private final EmporiumSurvival plugin;

    public LinkCommand(EmporiumSurvival plugin) {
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

        if (args.length < 1) {
            player.sendMessage(color(config.getString("settings.link-api.messages.usage", "&cUsage: /link <code>")));
            return true;
        }

        LinkService service = plugin.getLinkService();
        if (service == null) {
            player.sendMessage(color(config.getString("settings.link-api.messages.disabled", "&cLinking is not enabled.")));
            return true;
        }

        String code = args[0];
        if (service.redeem(code, player)) {
            player.sendMessage(color(config.getString("settings.link-api.messages.success", "&aCode accepted. Your account has been linked.")));
            playSound(player, config.getString("settings.link-api.messages.success-sound", "minecraft:block.note_block.bell"));
            plugin.getLogger().info("Player " + player.getName() + " redeemed link code " + code.toUpperCase());
        } else {
            player.sendMessage(color(config.getString("settings.link-api.messages.invalid", "&cInvalid or expired code.")));
            playSound(player, config.getString("settings.link-api.messages.invalid-sound", "minecraft:block.note_block.bass"));
        }
        return true;
    }

    private String color(String input) {
        if (input == null) return "";
        return ChatColor.translateAlternateColorCodes('&', input);
    }

    private void playSound(Player player, String soundName) {
        if (player == null || soundName == null || soundName.isEmpty()) return;
        try {
            String enumName = soundName.contains(":") ? soundName.split(":", 2)[1] : soundName;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
            // invalid sound key; ignore
        }
    }
}
