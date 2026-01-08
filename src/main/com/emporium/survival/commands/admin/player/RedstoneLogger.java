package com.emporium.survival.commands.admin.player;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class RedstoneLogger implements Listener, CommandExecutor {

    private final EmporiumSurvival plugin;
    private final Set<UUID> enabledAdmins = new HashSet<>();
    private final EnumSet<Material> redstoneItems;

    public RedstoneLogger(EmporiumSurvival plugin) {
        this.plugin = plugin;

        this.redstoneItems = EnumSet.of(
                Material.REDSTONE_WIRE,
                Material.REDSTONE_TORCH, Material.REDSTONE_WALL_TORCH,
                Material.REPEATER, Material.COMPARATOR,
                Material.PISTON, Material.STICKY_PISTON,
                Material.OBSERVER,
                Material.HOPPER, Material.DROPPER, Material.DISPENSER,
                Material.REDSTONE_BLOCK, Material.REDSTONE_LAMP,
                Material.DAYLIGHT_DETECTOR,
                Material.LEVER, Material.TRIPWIRE_HOOK,
                Material.TNT, Material.TRAPPED_CHEST,
                Material.TARGET, Material.LECTERN);

        for (Material mat : Material.values()) {
            if (mat.name().contains("_BUTTON") || mat.name().contains("_PRESSURE_PLATE")) {
                redstoneItems.add(mat);
            }
        }

        if (plugin.getCommand("redstonealerts") != null) {
            plugin.getCommand("redstonealerts").setExecutor(this);
        }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can toggle alerts.");
            return true;
        }

        if (!player.hasPermission("emporium.admin.redstone")) {
            player.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (enabledAdmins.contains(player.getUniqueId())) {
            enabledAdmins.remove(player.getUniqueId());
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&cRedstone&8] &7Alerts &cdisabled&7."));
        } else {
            enabledAdmins.add(player.getUniqueId());
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&cRedstone&8] &7Alerts &aenabled&7."));
        }
        return true;
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!redstoneItems.contains(event.getBlock().getType())) {
            return;
        }

        if (enabledAdmins.isEmpty())
            return;

        Player placer = event.getPlayer();
        // Insert a color code in the middle of the name to break "Mentions"
        // e.g., "Notch" becomes "N§fotch" visually identical but breaks string matching
        String safeName = placer.getName();
        if (safeName.length() > 1) {
            safeName = safeName.substring(0, 1) + "§f" + safeName.substring(1);
        }

        String blockName = formatBlockName(event.getBlock().getType());
        int x = event.getBlock().getX();
        int y = event.getBlock().getY();
        int z = event.getBlock().getZ();
        String worldName = placer.getWorld().getName();
        String dimColor = getWorldColor(placer.getWorld().getEnvironment());

        TextComponent prefix = new TextComponent(ChatColor.translateAlternateColorCodes('&',
                "&8[&cRS&8] &f" + safeName + " &7placed &c" + blockName + " &7at "));

        TextComponent coords = new TextComponent(
                ChatColor.translateAlternateColorCodes('&', "&8[&a" + x + ", " + y + ", " + z + "&8]"));
        coords.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tp " + x + " " + y + " " + z));
        coords.setHoverEvent(
                new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§eClick to teleport").create()));

        TextComponent suffix = new TextComponent(
                ChatColor.translateAlternateColorCodes('&', " &7in " + dimColor + worldName));

        prefix.addExtra(coords);
        prefix.addExtra(suffix);

        for (UUID adminUUID : enabledAdmins) {
            Player admin = plugin.getServer().getPlayer(adminUUID);
            if (admin != null && admin.isOnline()) {
                admin.spigot().sendMessage(prefix);
            }
        }
    }

    private String formatBlockName(Material mat) {
        String name = mat.name().toLowerCase().replace("_", " ");
        StringBuilder sb = new StringBuilder();
        for (String word : name.split(" ")) {
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    private String getWorldColor(org.bukkit.World.Environment env) {
        switch (env) {
            case NETHER:
                return "&c";
            case THE_END:
                return "&d";
            default:
                return "&a";
        }
    }
}