package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.WarpManager;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.Location;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class WarpCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    private final WarpManager warpManager;

    private static class TeleportContext {
        public BukkitRunnable task;
        public Location target;
        public int remaining;
    }

    private final Map<UUID, TeleportContext> pending = new HashMap<>();

    public WarpCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.warpManager = new WarpManager(plugin);
    }

    private String cfgMsg(String key, String def) {
        try {
            String s = plugin.getConfig().getString("settings.warp.messages." + key, def);
            if (s == null) s = def;
            return net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', s);
        } catch (Throwable t) { return def; }
    }

    private String cfgString(String path, String def) {
        try { String s = plugin.getConfig().getString(path, def); return s == null ? def : s; } catch (Throwable t) { return def; }
    }

    private Sound parseSoundConfig(String path, Sound fallback) {
        try {
            String soundCfg = cfgString(path, "");
            if (soundCfg == null || soundCfg.isEmpty()) return fallback;
            String enumName = soundCfg.contains(":") ? soundCfg.split(":",2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            try { return Sound.valueOf(enumName); } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        return fallback;
    }

    public WarpManager getWarpManager() { return this.warpManager; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(net.md_5.bungee.api.ChatColor.YELLOW + "Usage: /warp <warp>");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("create")) {
            if (!sender.hasPermission("emporium.admin.warp")) {
                sender.sendMessage(cfgMsg("no-permission", "&cYou do not have permission to do that."));
                return true;
            }
            if (!(sender instanceof Player)) {
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(net.md_5.bungee.api.ChatColor.YELLOW + "Usage: /warp create <name>");
                return true;
            }
            String name = args[1];
            Player p = (Player) sender;
            boolean ok = warpManager.saveWarp(name, p.getLocation());
            if (ok) sender.sendMessage(cfgMsg("saved", "&aSaved warp: {name}").replace("{name}", name));
            else sender.sendMessage(cfgMsg("save-failed", "&cFailed to save warp."));
            return true;
        }

        // treat first arg as warp name for players
        String warpName = args[0];
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Console must specify coordinates or use admin create.");
            return true;
        }
        Player p = (Player) sender;
        Location tgt = warpManager.getWarp(warpName);
        if (tgt == null) {
            p.sendMessage(cfgMsg("warp-not-found", "&cWarp not found: {name}").replace("{name}", warpName));
            return true;
        }

        // don't start a new teleport while one is pending
        if (pending.containsKey(p.getUniqueId())) {
            p.sendMessage(cfgMsg("already-teleporting", "&cYou are already teleporting. Wait for the countdown to finish or move to cancel."));
            return true;
        }

        int seconds = plugin.getConfig().getInt("settings.warp.countdown", 5);
        final Sound tickSound = parseSoundConfig("settings.warp.tick-sound", null);
        TeleportContext ctx = new TeleportContext();
        ctx.remaining = Math.max(0, seconds);
        ctx.target = tgt;
        ctx.task = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    if (!p.isOnline()) { cancelPending(p.getUniqueId(), false); return; }
                    if (ctx.remaining <= 0) {
                        // perform teleport
                        pending.remove(p.getUniqueId());
                        try { p.teleport(ctx.target); } catch (Throwable ignored) {}
                        // clear actionbar
                        try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent("")); } catch (Throwable ignored) {}
                        try { p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f); } catch (Throwable ignored) {}
                        this.cancel();
                        return;
                    }
                    // actionbar message
                    String tpl = cfgString("settings.warp.actionbar", "&fTeleporting in &a{seconds}s");
                    String msg = tpl.replace("{seconds}", Integer.toString(ctx.remaining));
                    msg = net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', msg);
                    try { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg)); } catch (Throwable ignored) {}
                    // tick sound
                    try { if (tickSound != null) p.playSound(p.getLocation(), tickSound, 1.0f, 1.0f); } catch (Throwable ignored) {}
                    ctx.remaining--;
                } catch (Throwable ignored) {}
            }
        };
        pending.put(p.getUniqueId(), ctx);
        ctx.task.runTaskTimer(plugin, 0L, 20L);
        return true;
    }

    public boolean hasPending(java.util.UUID uuid) { return pending.containsKey(uuid); }

    public boolean cancelPending(java.util.UUID uuid, boolean playSound) {
        TeleportContext t = pending.remove(uuid);
        if (t == null) return false;
        try { t.task.cancel(); } catch (Throwable ignored) {}
        try {
            Player p = plugin.getServer().getPlayer(uuid);
            if (p != null) {
                try {
                    String cancelBar = cfgMsg("cancel-actionbar", "&cTeleport cancelled");
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(cancelBar));
                } catch (Throwable ignored) {}
                if (playSound) try { Sound s = parseSoundConfig("settings.warp.cancel-sound", org.bukkit.Sound.ENTITY_VILLAGER_NO); if (s != null) p.playSound(p.getLocation(), s, 1.0f, 1.0f); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            // suggest admin subcommands
            if (sender.hasPermission("emporium.admin.warp")) out.add("create");
            // suggest warps
            try { out.addAll(warpManager.listWarps()); } catch (Throwable ignored) {}
            String cur = args[0].toLowerCase();
            List<String> res = new ArrayList<>();
            for (String s : out) if (s.toLowerCase().startsWith(cur)) res.add(s);
            return res;
        }
        return Collections.emptyList();
    }
}
