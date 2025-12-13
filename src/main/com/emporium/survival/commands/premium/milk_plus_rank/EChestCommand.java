package com.emporium.survival.commands.premium.milk_plus_rank;

import com.emporium.survival.EmporiumSurvival;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.UUID;

public class EChestCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;

    public EChestCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.messages.players-only", "&cOnly players can use this command.")));
            return true;
        }

        Player p = (Player) sender;
        String perm = plugin.getConfig().getString("settings.echest.permission", "");
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.messages.no-permission", "&cYou do not have permission to use that.")));
            playVillagerNo(p);
            return true;
        }

        Inventory ender = p.getEnderChest();
        String title = ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("settings.echest.title", "&6Ender Chest"));
        Inventory copy = plugin.getServer().createInventory(new EHolder(p.getUniqueId()), ender.getSize(), title);
        // copy contents
        try {
            copy.setContents(ender.getContents());
        } catch (Throwable ignored) {}

        p.openInventory(copy);

        String soundKey = plugin.getConfig().getString("settings.echest.sound-open", "minecraft:block.chest.open");
        playSoundFromConfig(p, soundKey);
        return true;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        InventoryHolder holder = inv.getHolder();
        if (!(holder instanceof EHolder)) return;
        EHolder eh = (EHolder) holder;
        UUID targetId = eh.target;
        Player target = plugin.getServer().getPlayer(targetId);
        if (target == null) return;
        try {
            target.getEnderChest().setContents(inv.getContents());
        } catch (Throwable ignored) {}
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void playVillagerNo(Player p) {
        if (p == null) return;
        String[] candidates = new String[]{"ENTITY_VILLAGER_NO", "VILLAGER_NO"};
        for (String name : candidates) {
            try {
                Sound s = Sound.valueOf(name);
                p.playSound(p.getLocation(), s, 1.0f, 1.0f);
                return;
            } catch (IllegalArgumentException ignored) {
            }
        }
        try {
            String enumName = "entity.villager.no".replace('.', '_').toUpperCase();
            Sound s = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), s, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static class EHolder implements InventoryHolder {
        final UUID target;
        EHolder(UUID target) { this.target = target; }
        @Override public Inventory getInventory() { return null; }
    }
}
