package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Random;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import org.bukkit.Material;

public class RTPCommand implements CommandExecutor {
    private final EmporiumSurvival plugin;
    private final Random random = new Random();

    public RTPCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true; // only players
        Player player = (Player) sender;

        // OP-only: silently ignore non-ops (do not show usage/messages)
        if (!player.isOp()) return true;

        // Enqueue the player for RTP processing and show their queue position via action bar
        int pos = plugin.enqueueRtp(player);
        String msg = "&7ꜰɪɴᴅɪɴɢ ѕᴀꜰᴇ ʟᴏᴄᴀᴛɪᴏɴѕ ǫᴜᴇᴜᴇ &b#" + pos;
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.translateAlternateColorCodes('&', msg)));

        return true;
    }
}
