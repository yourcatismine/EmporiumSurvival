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

public class InventoryLookUp implements CommandExecutor, Listener {

    public InventoryLookUp(EmporiumSurvival plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player p = (Player) sender;
        if (!p.hasPermission("emporium.admin.inventorylookup")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage(ChatColor.GOLD + "Usage: /invlookup <player>");
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            p.sendMessage(ChatColor.RED + "Player not online: " + args[0]);
            return true;
        }

        String cfgTitle = "&fɪɴᴠᴇɴᴛᴏʀʏ - {player}";
        String title = ChatColor.translateAlternateColorCodes('&', cfgTitle.replace("{player}", target.getName()));
        Inventory inv = Bukkit.createInventory(new LookupHolder(target.getUniqueId(), LookupType.INVENTORY), 54, title);

        // copy main contents
        ItemStack[] contents = target.getInventory().getContents();
        for (int i = 0; i < contents.length && i < inv.getSize(); i++) {
            inv.setItem(i, contents[i]);
        }

        // copy armor to slots near bottom for convenience
        ItemStack[] armor = target.getInventory().getArmorContents();
        int armorStart = 45;
        for (int i = 0; i < armor.length && armorStart + i < inv.getSize(); i++) {
            inv.setItem(armorStart + i, armor[i]);
        }

        // offhand to last slot
        try {
            inv.setItem(inv.getSize() - 1, target.getInventory().getItemInOffHand());
        } catch (Throwable ignored) {
        }

        p.openInventory(inv);
        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        InventoryHolder holder = inv.getHolder();
        if (!(holder instanceof LookupHolder lh))
            return;
        if (lh.type != LookupType.INVENTORY)
            return;

        UUID targetId = lh.target;
        Player target = Bukkit.getPlayer(targetId);
        if (target == null || !target.isOnline())
            return;

        // apply back main contents
        ItemStack[] newContents = new ItemStack[36];
        for (int i = 0; i < newContents.length && i < inv.getSize(); i++) {
            newContents[i] = inv.getItem(i);
        }
        try {
            target.getInventory().setContents(newContents);
        } catch (Throwable ignored) {
        }

        // apply armor
        ItemStack[] newArmor = new ItemStack[4];
        int armorStart = 45;
        for (int i = 0; i < newArmor.length && armorStart + i < inv.getSize(); i++) {
            newArmor[i] = inv.getItem(armorStart + i);
        }
        try {
            target.getInventory().setArmorContents(newArmor);
        } catch (Throwable ignored) {
        }

        // apply offhand (last slot)
        try {
            target.getInventory().setItemInOffHand(inv.getItem(inv.getSize() - 1));
        } catch (Throwable ignored) {
        }

        // ensure client sees updates
        try {
            target.updateInventory();
        } catch (Throwable ignored) {
        }
    }

    private enum LookupType {
        INVENTORY, ENDER
    }

    private static class LookupHolder implements InventoryHolder {
        final UUID target;
        final LookupType type;

        LookupHolder(UUID target, LookupType type) {
            this.target = target;
            this.type = type;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
