package com.emporium.survival.commands.admin.player;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class EnderChestLookUp implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;

    public EnderChestLookUp(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player p = (Player) sender;
        if (!p.hasPermission("emporium.admin.enderchestlookup")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage(ChatColor.GOLD + "Usage: /enderlookup <player>");
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            p.sendMessage(ChatColor.RED + "Player not online: " + args[0]);
            return true;
        }

        String cfgTitle = plugin.getConfig().getString("admin-gui.lookup-ender-title", "&6EnderChest - {player}");
        String title = ChatColor.translateAlternateColorCodes('&', cfgTitle.replace("{player}", target.getName()));
        Inventory ender = Bukkit.createInventory(new LookupHolder(target.getUniqueId(), LookupType.ENDER), target.getEnderChest().getSize(), title);
        ItemStack[] contents = target.getEnderChest().getContents();
        for (int i = 0; i < contents.length && i < ender.getSize(); i++) {
            ender.setItem(i, contents[i]);
        }
        p.openInventory(ender);
        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        InventoryHolder holder = inv.getHolder();
        if (!(holder instanceof LookupHolder lh)) return;
        if (lh.type != LookupType.ENDER) return;

        UUID targetId = lh.target;
        Player target = Bukkit.getPlayer(targetId);
        if (target == null || !target.isOnline()) return;

        ItemStack[] newContents = new ItemStack[inv.getSize()];
        for (int i = 0; i < inv.getSize(); i++) newContents[i] = inv.getItem(i);
        try { target.getEnderChest().setContents(newContents); } catch (Throwable ignored) {}
        try { target.updateInventory(); } catch (Throwable ignored) {}
    }

    private enum LookupType { INVENTORY, ENDER }

    private static class LookupHolder implements InventoryHolder {
        final UUID target;
        final LookupType type;
        LookupHolder(UUID target, LookupType type) { this.target = target; this.type = type; }
        @Override public Inventory getInventory() { return null; }
    }
}
