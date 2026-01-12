package com.emporium.survival.commands.survival;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.ClickEvent;
import org.bukkit.Sound;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.lang.reflect.Method;
import java.util.*;
// BukkitRunnable import removed

public class TpaCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;

    public static class TpaRequest {
        public UUID from;
        public UUID to;
        public boolean here; // if true: request target to teleport to sender
        public long created = System.currentTimeMillis();

        public TpaRequest(UUID from, UUID to, boolean here) {
            this.from = from;
            this.to = to;
            this.here = here;
        }
    }

    // map: target -> list of requests (multiple players can request to same target)
    private final Map<UUID, List<TpaRequest>> pendingByTarget = new HashMap<>();
    // map: requester -> target (tracks outgoing request target for quick cancel)
    private final Map<UUID, UUID> pendingByRequester = new HashMap<>();
    // players who auto-accept
    private final Set<UUID> autoAccept = new HashSet<>();
    // players who skip the local confirmation GUI and send requests immediately
    private final Set<UUID> tpaconfirmHidden = new HashSet<>();
    // players who disabled receiving tpa/tpahere requests (if present, requests are
    // blocked)
    private final Set<UUID> tpaDisabled = new HashSet<>();
    private final Set<UUID> tpahereDisabled = new HashSet<>();

    // exposed for Settings GUI to toggle persistently
    public boolean isTpaDisabled(UUID id) {
        return id != null && tpaDisabled.contains(id);
    }

    public boolean isTpahereDisabled(UUID id) {
        return id != null && tpahereDisabled.contains(id);
    }

    public void setTpaDisabled(UUID id, boolean disabled) {
        if (id == null)
            return;
        if (disabled)
            tpaDisabled.add(id);
        else
            tpaDisabled.remove(id);
    }

    public void setTpahereDisabled(UUID id, boolean disabled) {
        if (id == null)
            return;
        if (disabled)
            tpahereDisabled.add(id);
        else
            tpahereDisabled.remove(id);
    }

    public boolean isTpaconfirmHidden(UUID id) {
        return id != null && tpaconfirmHidden.contains(id);
    }

    public void setTpaconfirmHidden(UUID id, boolean hidden) {
        if (id == null)
            return;
        if (hidden)
            tpaconfirmHidden.add(id);
        else
            tpaconfirmHidden.remove(id);
    }

    // map requester -> (target -> last request epoch millis)
    private final Map<UUID, Map<UUID, Long>> lastRequestTimestamps = new HashMap<>();

    public TpaCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void villagerNo(Player p) {
        if (p == null)
            return;
        try {
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    private int getPing(Player p) {
        try {
            Method m = p.getClass().getMethod("getPing");
            Object val = m.invoke(p);
            if (val instanceof Integer)
                return (Integer) val;
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private Inventory buildGui(Player viewer, Player target, boolean here) {
        String title = color("&7ᴄᴏɴꜰɪʀᴍ ʀᴇǫᴜᴇѕᴛ");
        Inventory inv = Bukkit.createInventory(null, 27, title);

        // slot 10 - red glass CANCEL
        ItemStack cancel = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta cm = cancel.getItemMeta();
        cm.setDisplayName(color("&4ᴄᴀɴᴄᴇʟ"));
        cm.setLore(Collections.singletonList(color("&fClick to cancel the teleport")));
        cancel.setItemMeta(cm);
        inv.setItem(10, cancel);

        // slot 12 - grass block LOCATION
        ItemStack loc = new ItemStack(Material.GRASS_BLOCK);
        ItemMeta lm = loc.getItemMeta();
        lm.setDisplayName(color("&aʟᴏᴄᴀᴛɪᴏɴ"));
        String dim = "Overworld";
        try {
            org.bukkit.World.Environment env = target.getWorld().getEnvironment();
            switch (env) {
                case NETHER:
                    dim = "Nether";
                    break;
                case THE_END:
                    dim = "End";
                    break;
                default:
                    dim = "Overworld";
                    break;
            }
        } catch (Throwable ignored) {
        }
        lm.setLore(Collections.singletonList(color("&7" + dim)));
        loc.setItemMeta(lm);
        inv.setItem(12, loc);

        // slot 13 - player head
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        OfflinePlayer off = Bukkit.getOfflinePlayer(target.getUniqueId());
        try {
            sm.setOwningPlayer(off);
        } catch (Throwable ignored) {
        }
        sm.setDisplayName(color("&aᴘʟᴀʏᴇʀ"));
        sm.setLore(Collections.singletonList(color("&7" + target.getName())));
        head.setItemMeta(sm);
        inv.setItem(13, head);

        // slot 14 - feather REGION (info only)
        ItemStack feather = new ItemStack(Material.FEATHER);
        ItemMeta fm = feather.getItemMeta();
        fm.setDisplayName(color("&aʀᴇɢɪᴏɴ"));
        int ping = getPing(target);
        String pingStr = ping >= 0 ? Integer.toString(ping) : "?";
        List<String> lore = new ArrayList<>();
        lore.add(color("&7PH Asia (&a" + pingStr + "&7)"));
        fm.setLore(lore);
        feather.setItemMeta(fm);
        inv.setItem(14, feather);

        // slot 16 - green glass CONFIRM (send request)
        ItemStack confirm = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta cm2 = confirm.getItemMeta();
        cm2.setDisplayName(color("&aᴄᴏɴꜰɪʀᴍ"));
        if (here)
            cm2.setLore(Collections.singletonList(color("&fClick to send " + target.getName() + " a tpahere request")));
        else
            cm2.setLore(Collections.singletonList(color("&fClick to send " + target.getName() + " a tpa request")));
        confirm.setItemMeta(cm2);
        inv.setItem(16, confirm);

        return inv;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(color("&cThis command is for players only."));
            return true;
        }
        Player p = (Player) sender;
        String cmd = command.getName().toLowerCase();

        try {
            if (cmd.equals("tpa")) {
                if (args.length < 1) {
                    villagerNo(p);
                    return true;
                }
                Player tgt = Bukkit.getPlayerExact(args[0]);
                if (tgt == null || !tgt.isOnline()) {
                    p.sendMessage(color("&cThis user is not online"));
                    villagerNo(p);
                    return true;
                }
                // If player has 'hide tpa confirm' enabled, skip local GUI and send request
                // immediately
                if (isTpaconfirmHidden(p.getUniqueId())) {
                    // send request and notify requester since GUI is skipped
                    sendRequestAndNotifyRequester(p, tgt, false);
                    return true;
                }
                Inventory inv = buildGui(p, tgt, false);
                p.openInventory(inv);
                return true;
            }

            if (cmd.equals("tpahere")) {
                if (args.length < 1) {
                    p.sendMessage(color("&eUsage: /tpahere <player>"));
                    return true;
                }
                Player tgt = Bukkit.getPlayerExact(args[0]);
                if (tgt == null || !tgt.isOnline()) {
                    p.sendMessage(color("&cThis user is not online"));
                    villagerNo(p);
                    return true;
                }
                // If player has 'hide tpa confirm' enabled, skip local GUI and send request
                // immediately
                if (isTpaconfirmHidden(p.getUniqueId())) {
                    // send request and notify requester since GUI is skipped
                    sendRequestAndNotifyRequester(p, tgt, true);
                    return true;
                }
                // open GUI confirmation like /tpa but mark as 'here'
                Inventory inv = buildGui(p, tgt, true);
                p.openInventory(inv);
                return true;
            }

            if (cmd.equals("tpacancel")) {
                // cancel outgoing request by this player; optional arg: target player name
                if (args.length >= 1) {
                    Player specified = Bukkit.getPlayerExact(args[0]);
                    if (specified == null || !specified.isOnline()) {
                        p.sendMessage(color("&cThis user is not online"));
                        villagerNo(p);
                        return true;
                    }
                    UUID targetId = specified.getUniqueId();
                    List<TpaRequest> lst = pendingByTarget.get(targetId);
                    TpaRequest found = null;
                    if (lst != null) {
                        java.util.Iterator<TpaRequest> it = lst.iterator();
                        while (it.hasNext()) {
                            TpaRequest r = it.next();
                            if (r.from.equals(p.getUniqueId())) {
                                found = r;
                                it.remove();
                                break;
                            }
                        }
                        if (lst.isEmpty())
                            pendingByTarget.remove(targetId);
                    }
                    UUID curTarget = pendingByRequester.get(p.getUniqueId());
                    if (curTarget != null && curTarget.equals(targetId))
                        pendingByRequester.remove(p.getUniqueId());
                    if (found == null) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                    String name = specified.getName();
                    if (found.here)
                        p.sendMessage(color("&7You cancelled tpahere request to " + name));
                    else
                        p.sendMessage(color("&7You cancelled tpa request to " + name));
                    return true;
                }
                // cancel outgoing request by this player (no args)
                UUID target = pendingByRequester.remove(p.getUniqueId());
                if (target == null) {
                    p.sendMessage(color("&cYou have no pending tpa request."));
                    villagerNo(p);
                    return true;
                }
                List<TpaRequest> lst = pendingByTarget.get(target);
                TpaRequest found = null;
                if (lst != null) {
                    java.util.Iterator<TpaRequest> it = lst.iterator();
                    while (it.hasNext()) {
                        TpaRequest r = it.next();
                        if (r.from.equals(p.getUniqueId())) {
                            found = r;
                            it.remove();
                            break;
                        }
                    }
                    if (lst.isEmpty())
                        pendingByTarget.remove(target);
                }
                String targetName = "<player>";
                try {
                    Player t = Bukkit.getPlayer(target);
                    if (t != null)
                        targetName = t.getName();
                } catch (Throwable ignored) {
                }
                if (found != null) {
                    if (found.here)
                        p.sendMessage(color("&7You cancelled tpahere request to " + targetName));
                    else
                        p.sendMessage(color("&7You cancelled tpa request to " + targetName));
                } else {
                    p.sendMessage(color("&eTPA request cancelled."));
                }
                return true;
            }

            if (cmd.equals("tpaccept")) {
                // accept incoming request to this player; optional arg: player name to accept
                List<TpaRequest> lst = pendingByTarget.get(p.getUniqueId());
                TpaRequest req = null;
                if (args.length >= 1) {
                    Player specified = Bukkit.getPlayerExact(args[0]);
                    if (specified == null || !specified.isOnline()) {
                        p.sendMessage(color("&cThis user is not online"));
                        villagerNo(p);
                        return true;
                    }
                    if (lst == null || lst.isEmpty()) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                    for (TpaRequest r : lst)
                        if (r.from.equals(specified.getUniqueId())) {
                            req = r;
                            break;
                        }
                    if (req == null) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                } else {
                    // accept most recent request
                    if (lst == null || lst.isEmpty()) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                    req = lst.get(lst.size() - 1);
                }
                // remove request from lists
                lst.remove(req);
                if (lst.isEmpty())
                    pendingByTarget.remove(p.getUniqueId());
                pendingByRequester.remove(req.from);
                Player from = Bukkit.getPlayer(req.from);
                if (from == null || !from.isOnline()) {
                    p.sendMessage(color("&cRequester is no longer online."));
                    villagerNo(p);
                    return true;
                }
                // schedule a 5-second teleport countdown for the player who will be moved
                scheduleTeleport(req, p, from);
                return true;
            }

            if (cmd.equals("tpadeny")) {
                List<TpaRequest> lst = pendingByTarget.get(p.getUniqueId());
                TpaRequest req = null;
                if (args.length >= 1) {
                    Player specified = Bukkit.getPlayerExact(args[0]);
                    if (specified == null || !specified.isOnline()) {
                        p.sendMessage(color("&cThis user is not online"));
                        villagerNo(p);
                        return true;
                    }
                    if (lst == null || lst.isEmpty()) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                    for (TpaRequest r : lst)
                        if (r.from.equals(specified.getUniqueId())) {
                            req = r;
                            break;
                        }
                    if (req == null) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                } else {
                    // deny most recent request
                    if (lst == null || lst.isEmpty()) {
                        p.sendMessage(color("&cNo teleport requests."));
                        villagerNo(p);
                        return true;
                    }
                    req = lst.get(lst.size() - 1);
                }
                lst.remove(req);
                if (lst.isEmpty())
                    pendingByTarget.remove(p.getUniqueId());
                pendingByRequester.remove(req.from);
                Player from = Bukkit.getPlayer(req.from);
                if (from != null && from.isOnline())
                    from.sendMessage(color("&cYour tpa request was denied."));
                String deniedMsg = color(
                        "&7You denied " + (from != null ? from.getName() : "<player>") + " tpa request");
                p.sendMessage(deniedMsg);
                return true;
            }

            if (cmd.equals("tpauto")) {
                UUID id = p.getUniqueId();
                if (autoAccept.contains(id)) {
                    autoAccept.remove(id);
                    p.sendMessage(color("&7You turned off tpauto."));
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(color("&7You turned off tpauto.")));
                    } catch (Throwable ignored) {
                    }
                    try {
                        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                } else {
                    autoAccept.add(id);
                    p.sendMessage(color("&7You turned on tpauto."));
                    try {
                        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(color("&7You turned on tpauto.")));
                    } catch (Throwable ignored) {
                    }
                    try {
                        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }

        } catch (Throwable t) {
            /* swallow */ }

        return true;
    }

    // send tpa request from 'from' to 'to', here=true means request target to
    // teleport to sender
    // returns true if the request was sent or auto-accepted; false if
    // ignored/blocked (self, cooldown, offline)
    public boolean sendRequest(Player from, Player to, boolean here) {
        UUID tid = to.getUniqueId();
        UUID fid = from.getUniqueId();
        // If the target has ignored the requester, quietly block and notify requester
        try {
            if (com.emporium.survival.manager.IgnoreManager.isIgnored(tid, fid)) {
                try {
                    from.sendMessage(color("&7You are ignored by this player"));
                } catch (Throwable ignored) {
                }
                return false;
            }
        } catch (Throwable ignored) {
        }
        // block sending requests to targets who are currently in combat
        try {
            if (plugin != null && plugin.isInCombat(tid)) {
                String text = "&cThat player is in combat.";
                try {
                    from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(color(text)));
                } catch (Throwable ignored) {
                }
                try {
                    from.sendMessage(color(text));
                } catch (Throwable ignored) {
                }
                villagerNo(from);
                return false;
            }
        } catch (Throwable ignored) {
        }
        // respect per-player disable flags: if target disabled this kind of request,
        // silently block and notify requester
        if (here) {
            if (tpahereDisabled.contains(tid)) {
                String text = "&cUser disabled tpahere request";
                try {
                    from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(color(text)));
                } catch (Throwable ignored) {
                }
                try {
                    from.sendMessage(color(text));
                } catch (Throwable ignored) {
                }
                villagerNo(from);
                return false;
            }
        } else {
            if (tpaDisabled.contains(tid)) {
                String text = "&cUser disabled tpa request";
                try {
                    from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(color(text)));
                } catch (Throwable ignored) {
                }
                try {
                    from.sendMessage(color(text));
                } catch (Throwable ignored) {
                }
                villagerNo(from);
                return false;
            }
        }
        // silently ignore sending a request to yourself
        if (fid.equals(tid))
            return false;
        // enforce 5-second cooldown per requester->target
        try {
            long now = System.currentTimeMillis();
            Map<UUID, Long> m = lastRequestTimestamps.get(fid);
            if (m == null) {
                m = new HashMap<>();
                lastRequestTimestamps.put(fid, m);
            }
            Long prev = m.get(tid);
            if (prev != null) {
                long diff = now - prev;
                if (diff < 5000L) {
                    int secs = (int) ((5000L - diff + 999L) / 1000L);
                    String msg = color("&cPlease wait " + secs + " more seconds before requesting again.");
                    try {
                        from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                new net.md_5.bungee.api.chat.TextComponent(msg));
                    } catch (Throwable ignored) {
                    }
                    try {
                        from.sendMessage(msg);
                    } catch (Throwable ignored) {
                    }
                    villagerNo(from);
                    return false;
                }
            }
            m.put(tid, now);
        } catch (Throwable ignored) {
        }
        // if target auto-accept: behave like they accepted normally (use 5s countdown)
        if (autoAccept.contains(tid)) {
            TpaRequest req = new TpaRequest(fid, tid, here);
            try {
                scheduleTeleport(req, to, from);
            } catch (Throwable ignored) {
            }
            return true;
        }
        // create request (append to target's request list)
        TpaRequest req = new TpaRequest(fid, tid, here);
        List<TpaRequest> lst = pendingByTarget.get(tid);
        if (lst == null) {
            lst = new ArrayList<>();
            pendingByTarget.put(tid, lst);
        }
        lst.add(req);
        pendingByRequester.put(fid, tid);

        // schedule silent expiration of this request after 60 seconds
        try {
            plugin.getSchedulerAdapter().runTaskLater(() -> {
                try {
                    List<TpaRequest> cur = pendingByTarget.get(tid);
                    if (cur != null) {
                        java.util.Iterator<TpaRequest> it = cur.iterator();
                        boolean removed = false;
                        while (it.hasNext()) {
                            TpaRequest r = it.next();
                            if (r.from.equals(fid) && r.to.equals(tid)) {
                                it.remove();
                                removed = true;
                                break;
                            }
                        }
                        if (cur.isEmpty())
                            pendingByTarget.remove(tid);
                        if (removed) {
                            UUID mapped = pendingByRequester.get(fid);
                            if (mapped != null && mapped.equals(tid))
                                pendingByRequester.remove(fid);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }, 20L * 60L);
        } catch (Throwable ignored) {
        }

        // notify sender: handled by GUI listener to avoid duplicate messages

        // notify target with clickable accept/deny using requested format
        String base = here ? ("&7" + from.getName() + " wants to teleport you to them. ")
                : ("&7" + from.getName() + " wants to teleport to you. ");
        TextComponent msg = new TextComponent(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', base));
        TextComponent accept = new TextComponent(
                net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "[&aAccept&7] "));
        accept.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tpaccept"));
        TextComponent deny = new TextComponent(
                net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', "[&4Deny&7]"));
        deny.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tpadeny"));
        msg.addExtra(accept);
        msg.addExtra(deny);
        try {
            to.spigot().sendMessage(msg);
        } catch (Throwable ignored) {
            to.sendMessage(net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&',
                    "&7" + from.getName() + " wants to teleport to you. Use /tpaccept or /tpadeny."));
        }
        try {
            to.playSound(to.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
        return true;
    }

    /**
     * Helper used when skipping the local GUI: send request and notify the
     * requester
     * with the same feedback the GUI would have shown.
     */
    public boolean sendRequestAndNotifyRequester(Player from, Player to, boolean here) {
        boolean ok = sendRequest(from, to, here);
        if (!ok)
            return false;
        try {
            from.playSound(from.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
        try {
            if (here)
                from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                        new TextComponent(color("&7You sent a teleport here request")));
            else
                from.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                        new TextComponent(color("&7You sent a teleport request")));
        } catch (Throwable ignored) {
        }
        try {
            if (here)
                from.sendMessage(color("&fYou sent &a" + to.getName() + "&7 a teleport here request."));
            else
                from.sendMessage(color("&fYou sent &a" + to.getName() + "&7 a teleport request."));
        } catch (Throwable ignored) {
        }
        return true;
    }

    // schedule a countdown (5s) and then perform teleport
    private void scheduleTeleport(TpaRequest req, Player accepter, Player requester) {
        if (req == null || accepter == null || requester == null)
            return;
        // determine who will move and where
        final Player mover = req.here ? accepter : requester;
        final Player destination = req.here ? requester : accepter;
        if (mover == null || destination == null)
            return;
        if (!mover.isOnline() || !destination.isOnline())
            return;

        // notify requester and accepter of acceptance (wording differs for tpahere)
        try {
            if (req.here)
                requester.sendMessage(color("&7" + accepter.getName() + " accepted your tphere request"));
            else
                requester.sendMessage(color("&7" + accepter.getName() + " accepted your tpa request"));
        } catch (Throwable ignored) {
        }
        // notify accepter with actionbar + chat (different text for tpahere per
        // request)
        try {
            if (req.here)
                accepter.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                        new TextComponent(color("&7You accepted " + requester.getName() + " tpahere request")));
            else
                accepter.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                        new TextComponent(color("&7You accepted " + requester.getName() + " tpa request")));
        } catch (Throwable ignored) {
        }
        try {
            if (req.here)
                accepter.sendMessage(color("&7You accepted " + requester.getName() + " tpahere request"));
            else
                accepter.sendMessage(color("&7You accepted " + requester.getName() + " tpa request"));
        } catch (Throwable ignored) {
        }

        // countdown sequence: 5 -> 1, play enderman teleport sound each second
        final int startBX = mover.getLocation().getBlockX();
        final int startBY = mover.getLocation().getBlockY();
        final int startBZ = mover.getLocation().getBlockZ();
        new Runnable() {
            int seconds = 5;

            @Override
            public void run() {
                if (!mover.isOnline() || !destination.isOnline()) {
                    return;
                }

                // cancel if the mover changed block position (moved)
                try {
                    if (mover.getLocation().getBlockX() != startBX || mover.getLocation().getBlockY() != startBY
                            || mover.getLocation().getBlockZ() != startBZ) {
                        // notify mover only
                        String cancelMsg = color("&cTeleport cancelled because you moved.");
                        try {
                            mover.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                                    new TextComponent(cancelMsg));
                        } catch (Throwable ignored) {
                        }
                        try {
                            mover.sendMessage(cancelMsg);
                        } catch (Throwable ignored) {
                        }
                        try {
                            mover.playSound(mover.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                        } catch (Throwable ignored) {
                        }
                        return;
                    }
                } catch (Throwable ignored) {
                }

                if (seconds <= 0) {
                    // final teleport and sound
                    try {
                        mover.teleport(destination.getLocation());
                    } catch (Throwable ignored) {
                    }
                    try {
                        mover.playSound(mover.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                    return;
                }

                String msg = color("&7Teleporting in &a" + seconds + "s");
                try {
                    mover.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new TextComponent(msg));
                } catch (Throwable ignored) {
                }
                try {
                    mover.sendMessage(msg);
                } catch (Throwable ignored) {
                }

                try {
                    mover.playSound(mover.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }

                seconds--;
                plugin.getSchedulerAdapter().runTaskLater(this, 20L);
            }
        }.run();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player))
            return Collections.emptyList();
        String cmd = command.getName().toLowerCase();
        if (args.length == 1) {
            String cur = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            if (cmd.equals("tpa") || cmd.equals("tpahere")) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(cur))
                        out.add(p.getName());
                }
                return out;
            }
            if (cmd.equals("tpaccept") || cmd.equals("tpadeny")) {
                Player me = (Player) sender;
                List<TpaRequest> lst = pendingByTarget.get(me.getUniqueId());
                if (lst == null || lst.isEmpty())
                    return Collections.emptyList();
                Set<String> seen = new HashSet<>();
                for (TpaRequest r : lst) {
                    Player from = Bukkit.getPlayer(r.from);
                    if (from != null && from.isOnline()) {
                        String name = from.getName();
                        if (name.toLowerCase(Locale.ROOT).startsWith(cur) && !seen.contains(name)) {
                            out.add(name);
                            seen.add(name);
                        }
                    }
                }
                return out;
            }
            if (cmd.equals("tpacancel")) {
                Player me = (Player) sender;
                UUID tid = pendingByRequester.get(me.getUniqueId());
                if (tid != null) {
                    Player t = Bukkit.getPlayer(tid);
                    if (t != null && t.isOnline() && t.getName().toLowerCase(Locale.ROOT).startsWith(cur))
                        out.add(t.getName());
                }
                return out;
            }
        }
        return Collections.emptyList();
    }
}
