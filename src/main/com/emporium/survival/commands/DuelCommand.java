package com.emporium.survival.commands;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.Material;
import java.io.File;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class DuelCommand implements CommandExecutor, TabCompleter {

    private final EmporiumSurvival plugin;
    // players currently in the duel queue
    private final Set<UUID> queue = Collections.synchronizedSet(new HashSet<>());
    // per-player queue timers for actionbar/sound
    private final Map<UUID, BukkitRunnable> queueTimers = Collections.synchronizedMap(new HashMap<>());
    // per-duel timers: player -> timeout task (same task stored for both players)
    private final Map<UUID, BukkitRunnable> duelTimers = Collections.synchronizedMap(new HashMap<>());
    // pending challenges: targetUUID -> challengerUUID
    private final Map<UUID, UUID> pending = Collections.synchronizedMap(new HashMap<>());
    // preconfirm map: challengerUUID -> targetUUID (GUI confirmation by requester)
    private final Map<UUID, UUID> preconfirm = Collections.synchronizedMap(new HashMap<>());
    // pending timeout tasks to cancel if accepted/denied
    private final Map<UUID, BukkitRunnable> timeouts = Collections.synchronizedMap(new HashMap<>());
    // active duels: player -> opponent
    private final Map<UUID, UUID> activeDuels = Collections.synchronizedMap(new HashMap<>());
    // recent matched pairs to avoid repeated awarding (removed - points feature
    // disabled)
    // players frozen during countdown (cannot move position, may look around)
    private final Set<UUID> frozen = Collections.synchronizedSet(new HashSet<>());
    // per-player queue toggle cooldown to prevent spam clicking
    private final Map<UUID, Long> lastQueueToggle = Collections.synchronizedMap(new HashMap<>());

    public DuelCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        try {
            plugin.saveResource("duels/config.yml", false);
        } catch (Throwable ignored) {
        }
    }

    // Public helper to remove a player from the queue (used by listeners)
    public void leaveQueue(UUID id) {
        try {
            if (id == null)
                return;
            queue.remove(id);
            stopQueueTimer(id);
        } catch (Throwable ignored) {
        }
    }

    // Backwards-compatible no-op: record original block state (used by
    // DuelListener)
    public void recordOriginalBlock(UUID player, org.bukkit.block.BlockState state) {
        try {
            // previously used to record blocks for rollback; points system removed so keep
            // as no-op
        } catch (Throwable ignored) {
        }
    }

    // Broadcast a clickable "click to queue" message to all players
    public void broadcastQueuePrompt(Player joined) {
        try {
            FileConfiguration cfg = loadCfg();
            String fmt = cfg.getString("ui.queue.broadcast", "&e{PLAYER} joined the duel queue! &a[CLICK TO QUEUE]");
            String text = translate(fmt).replace("{PLAYER}", joined == null ? "Someone" : joined.getName());
            // build components: message + clickable button
            TextComponent msg = new TextComponent(text);
            // find the clickable label between brackets if present
            String label = cfg.getString("ui.queue.clickLabel", "[CLICK TO QUEUE]");
            TextComponent clickComp = new TextComponent(" " + translate(label));
            clickComp.setColor(net.md_5.bungee.api.ChatColor.GREEN);
            clickComp.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel queue"));
            clickComp.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(translate("&aClick to join the duel queue")).create()));
            for (Player p : Bukkit.getOnlinePlayers()) {
                try {
                    if (joined != null && p.getUniqueId().equals(joined.getUniqueId()))
                        continue;
                    p.spigot().sendMessage(msg, clickComp);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // Register a per-duel timeout task for both players
    private void registerDuelTimer(UUID a, UUID b, BukkitRunnable task) {
        try {
            cancelDuelTimer(a);
            cancelDuelTimer(b);
            duelTimers.put(a, task);
            duelTimers.put(b, task);
        } catch (Throwable ignored) {
        }
    }

    private void cancelDuelTimer(UUID id) {
        try {
            BukkitRunnable t = duelTimers.remove(id);
            if (t != null)
                t.cancel();
        } catch (Throwable ignored) {
        }
    }

    private void cancelDuelTimersForPair(UUID a, UUID b) {
        try {
            cancelDuelTimer(a);
            cancelDuelTimer(b);
        } catch (Throwable ignored) {
        }
    }

    private void startQueueTimer(Player p) {
        try {
            UUID id = p.getUniqueId();
            stopQueueTimer(id);
            FileConfiguration cfg = loadCfg();
            String fmt = cfg.getString("ui.queue.actionbar", "&7Searching players... &a{TIME}");
            String tickSound = cfg.getString("ui.queue.tickSound", "minecraft:block.tripwire.click_on");
            String joinSound = cfg.getString("ui.queue.joinSound", "minecraft:entity.experience_orb.pickup");
            // play join sound immediately
            try {
                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
            } catch (Throwable ex) {
                try {
                    p.playSound(p.getLocation(), joinSound, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            }

            BukkitRunnable task = new BukkitRunnable() {
                int sec = 0;

                @Override
                public void run() {
                    try {
                        sec++;
                        String time = String.format("%02d:%02d", sec / 60, sec % 60);
                        String msg = translate(fmt).replace("{TIME}", time);
                        try {
                            p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
                        } catch (Throwable ignored) {
                        }
                        // tick sound
                        try {
                            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.8f, 1.0f);
                        } catch (Throwable ex) {
                            try {
                                p.playSound(p.getLocation(), tickSound, 0.8f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            queueTimers.put(id, task);
            task.runTaskTimer(plugin, 0L, 20L);
        } catch (Throwable ignored) {
        }
    }

    private void stopQueueTimer(UUID id) {
        try {
            BukkitRunnable t = queueTimers.remove(id);
            if (t != null)
                t.cancel();
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(""));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private FileConfiguration loadCfg() {
        try {
            File f = new File(plugin.getDataFolder(), "duels/config.yml");
            if (!f.exists()) {
                try {
                    plugin.saveResource("duels/config.yml", false);
                } catch (Throwable ignored) {
                }
            }
            return YamlConfiguration.loadConfiguration(f);
        } catch (Throwable t) {
            return YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "duels/config.yml"));
        }
    }

    public String cfgString(String path, String def) {
        try {
            String s = loadCfg().getString(path, def);
            return s == null ? def : s;
        } catch (Throwable t) {
            return def;
        }
    }

    private String translate(String s) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    private void sendError(org.bukkit.command.CommandSender sender, String msg) {
        try {
            sender.sendMessage(net.md_5.bungee.api.ChatColor.RED + msg);
        } catch (Throwable ignored) {
            try {
                sender.sendMessage("\u00A7c" + msg);
            } catch (Throwable ignored2) {
            }
        }
        try {
            if (sender instanceof Player) {
                Player p = (Player) sender;
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                } catch (Throwable t) {
                    try {
                        p.playSound(p.getLocation(), "minecraft:entity.villager.no", 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void openConfirmationGui(Player target, Player challenger) {
        FileConfiguration cfg = loadCfg();
        String title = translate(cfg.getString("gui.title", "&8ᴅᴜᴇʟ ᴄᴏɴꜰɪʀᴍᴀᴛɪᴏɴ"));
        Inventory inv = Bukkit.createInventory(null, 27, title);

        // slot 11: cancel (red glass)
        ItemStack cancel = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta cm = cancel.getItemMeta();
        String cancelName = translate(cfg.getString("items.cancel.name", "&4ᴄᴀɴᴄᴇʟ"));
        List<String> cancelLore = cfg.getStringList("items.cancel.lore");
        cm.setDisplayName(cancelName);
        cm.setLore(cancelLore.stream().map(this::translate).collect(Collectors.toList()));
        cancel.setItemMeta(cm);
        inv.setItem(11, cancel);

        // slot 13: player head
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(challenger);
        String headName = translate(cfg.getString("items.head.name", "&a{GAMERTAG}")).replace("{GAMERTAG}",
                challenger.getName());
        // Set head display name and lore (dimension + Random Teleport)
        sm.setDisplayName(headName);
        String dim = "Overworld";
        try {
            org.bukkit.World.Environment env = challenger.getWorld().getEnvironment();
            if (env == org.bukkit.World.Environment.NETHER)
                dim = "Nether";
            else if (env == org.bukkit.World.Environment.THE_END)
                dim = "End";
            else
                dim = "Overworld";
        } catch (Throwable ignored) {
        }
        List<String> headLore = List.of(
                translate("&fDimension &a{DIMENSION}").replace("{DIMENSION}", dim),
                translate("&fRandom Teleport"));
        sm.setLore(headLore);
        head.setItemMeta(sm);
        inv.setItem(13, head);

        // slot 15: confirm (green glass)
        ItemStack confirm = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta fm = confirm.getItemMeta();
        String confirmName = translate(cfg.getString("items.confirm.name", "&aᴄᴏɴꜰɪʀᴍ"));
        List<String> confirmLore = cfg.getStringList("items.confirm.lore");
        fm.setDisplayName(confirmName);
        fm.setLore(confirmLore.stream().map(this::translate).collect(Collectors.toList()));
        confirm.setItemMeta(fm);
        inv.setItem(15, confirm);

        target.openInventory(inv);
    }

    public boolean isFrozen(UUID id) {
        try {
            return frozen.contains(id);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private org.bukkit.Location findSafeLocation(org.bukkit.World world, org.bukkit.Location base, int maxUp,
            int radius) {
        try {
            int bx = base.getBlockX();
            int bz = base.getBlockZ();
            int baseY = Math.max(1, world.getHighestBlockYAt(bx, bz));
            for (int r = 0; r <= radius; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        int x = bx + dx;
                        int z = bz + dz;
                        for (int yy = baseY; yy <= baseY + maxUp; yy++) {
                            org.bukkit.block.Block b = world.getBlockAt(x, yy, z);
                            org.bukkit.block.Block bAbove = world.getBlockAt(x, yy + 1, z);
                            boolean solid = false;
                            try {
                                solid = b.getType().isSolid() || bAbove.getType().isSolid();
                            } catch (Throwable ignored) {
                                solid = false;
                            }
                            boolean liquid = false;
                            try {
                                String bn = b.getType().name();
                                String ban = bAbove.getType().name();
                                liquid = bn.contains("WATER") || bn.contains("LAVA") || ban.contains("WATER")
                                        || ban.contains("LAVA");
                            } catch (Throwable ignored) {
                                liquid = false;
                            }
                            if (!solid && !liquid) {
                                return new org.bukkit.Location(world, x + 0.5, yy, z + 0.5);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return base;
    }

    public void handleWin(UUID winner, UUID loser) {
        try {
            if (winner == null || loser == null)
                return;
            // notify winner and loser (points feature removed)
            Player w = Bukkit.getPlayer(winner);
            Player l = Bukkit.getPlayer(loser);
            if (w != null && w.isOnline()) {
                w.sendMessage(ChatColor.GREEN + "You won the duel!");
                try {
                    w.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.GREEN + "You won!"));
                } catch (Throwable ignored) {
                }
            }
            if (l != null && l.isOnline()) {
                l.sendMessage(ChatColor.RED + "You lost the duel.");
                try {
                    l.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.RED + "You lost."));
                } catch (Throwable ignored) {
                }
            }
            // cancel any duel timeout/tasks for this pair
            try {
                cancelDuelTimersForPair(winner, loser);
            } catch (Throwable ignored) {
            }
            // cleanup active duel mapping
            try {
                activeDuels.remove(winner);
            } catch (Throwable ignored) {
            }
            try {
                activeDuels.remove(loser);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    // Active duel helpers (safe accessors for listeners)
    public UUID getOpponent(UUID id) {
        try {
            return activeDuels.get(id);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public UUID removeActive(UUID id) {
        try {
            UUID opp = activeDuels.remove(id);
            if (opp != null)
                activeDuels.remove(opp);
            return opp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void registerActive(UUID a, UUID b) {
        try {
            activeDuels.put(a, b);
            activeDuels.put(b, a);
        } catch (Throwable ignored) {
        }
    }

    public void removeReferencesTo(UUID id) {
        try {
            java.util.Iterator<java.util.Map.Entry<java.util.UUID, java.util.UUID>> it = activeDuels.entrySet()
                    .iterator();
            while (it.hasNext()) {
                java.util.Map.Entry<java.util.UUID, java.util.UUID> en = it.next();
                if (en.getValue() != null && en.getValue().equals(id))
                    it.remove();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sendError(sender, "Only players may use that command.");
            return true;
        }
        Player p = (Player) sender;
        if (args.length == 0) {
            p.sendMessage(ChatColor.YELLOW + "Usage: /duel <player> | /duel queue | /duel accept | /duel deny");
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("queue")) {
            UUID id = p.getUniqueId();
            // throttle rapid toggles/clicks
            try {
                int coolSec = loadCfg().getInt("ui.queue.clickCooldownSeconds", 2);
                long now = System.currentTimeMillis();
                Long last = lastQueueToggle.get(id);
                if (last != null && (now - last) < coolSec * 1000L) {
                    sendError(p, "&cPlease wait before toggling the queue.");
                    return true;
                }
                lastQueueToggle.put(id, now);
            } catch (Throwable ignored) {
            }
            if (queue.contains(id)) {
                queue.remove(id);
                p.sendMessage(ChatColor.YELLOW + "You left the duel queue.");
                stopQueueTimer(id);
            } else {
                // try to match with an existing queued player
                UUID match = null;
                synchronized (queue) {
                    for (UUID u : queue) {
                        if (!u.equals(id)) {
                            Player op = Bukkit.getPlayer(u);
                            if (op != null && op.isOnline()) {
                                match = u;
                                break;
                            }
                        }
                    }
                    if (match != null) {
                        queue.remove(match);
                        queue.remove(id);
                    } else {
                        queue.add(id);
                    }
                }
                if (match != null) {
                    Player other = Bukkit.getPlayer(match);
                    if (other != null && other.isOnline() && !other.isDead()) {
                        stopQueueTimer(match);
                        stopQueueTimer(id);
                        p.sendMessage(ChatColor.GREEN + "Matched with " + other.getName() + "!");
                        other.sendMessage(ChatColor.GREEN + "Matched with " + p.getName() + "!");
                        try {
                            other.sendMessage(translate("&7Match Found, Teleporting..."));
                        } catch (Throwable ignored) {
                        }
                        try {
                            p.sendMessage(translate("&7Match Found, Teleporting..."));
                        } catch (Throwable ignored) {
                        }
                        // play bell for both players to signal match
                        try {
                            other.playSound(other.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
                        } catch (Throwable ex) {
                            try {
                                other.playSound(other.getLocation(), "minecraft:block.note_block.bell", 1.0f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                        }
                        try {
                            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
                        } catch (Throwable ex) {
                            try {
                                p.playSound(p.getLocation(), "minecraft:block.note_block.bell", 1.0f, 1.0f);
                            } catch (Throwable ignored) {
                            }
                        }
                        startDuel(p, other);
                    } else {
                        // fallback: add to queue
                        queue.add(id);
                        p.sendMessage(ChatColor.GREEN + "You joined the duel queue.");
                        startQueueTimer(p);
                        try {
                            broadcastQueuePrompt(p);
                        } catch (Throwable ignored) {
                        }
                    }
                } else {
                    p.sendMessage(ChatColor.GREEN + "You joined the duel queue.");
                    startQueueTimer(p);
                    try {
                        broadcastQueuePrompt(p);
                    } catch (Throwable ignored) {
                    }
                }
            }
            return true;
        }

        if (sub.equals("leave")) {
            UUID id = p.getUniqueId();
            if (queue.contains(id)) {
                leaveQueue(id);
                p.sendMessage(ChatColor.YELLOW + "You left the duel queue.");
                return true;
            }
            UUID opp = getOpponent(id);
            if (opp != null) {
                // forfeit: opponent wins
                cancelDuelTimersForPair(id, opp);
                handleWin(opp, id);
                p.sendMessage(ChatColor.YELLOW + "You forfeited the duel.");
                return true;
            }
            sendError(p, "You are not in the queue or in a duel.");
            return true;
        }

        if (sub.equals("accept")) {
            if (args.length >= 2) {
                String name = args[1];
                Player challenger = Bukkit.getPlayer(name);
                if (challenger == null || !challenger.isOnline()) {
                    sendError(p, "&cThis user is not online");
                    return true;
                }
                UUID targetId = p.getUniqueId();
                UUID expected = pending.get(targetId);
                if (expected == null || !expected.equals(challenger.getUniqueId())) {
                    sendError(p, "No pending duel request from " + challenger.getName());
                    return true;
                }
                // finalize accept
                pending.remove(targetId);
                BukkitRunnable t = timeouts.remove(targetId);
                if (t != null)
                    t.cancel();
                challenger.sendMessage(ChatColor.GREEN + p.getName() + " accepted your duel request!");
                p.sendMessage(ChatColor.GREEN + "You accepted the duel with " + challenger.getName() + ".");
                try {
                    try {
                        challenger.playSound(challenger.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f,
                                1.0f);
                    } catch (Throwable ex) {
                        try {
                            challenger.playSound(challenger.getLocation(), "minecraft:entity.player.levelup", 1.0f,
                                    1.0f);
                        } catch (Throwable ignored) {
                        }
                    }
                    try {
                        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                    } catch (Throwable ex) {
                        try {
                            p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1.0f, 1.0f);
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
                try {
                    p.closeInventory();
                } catch (Throwable ignored) {
                }
                try {
                    challenger.closeInventory();
                } catch (Throwable ignored) {
                }
                startDuel(challenger, p);
                return true;
            }
            return acceptChallenge(p);
        }

        if (sub.equals("deny")) {
            if (args.length >= 2) {
                String name = args[1];
                Player challenger = Bukkit.getPlayer(name);
                if (challenger == null || !challenger.isOnline()) {
                    sendError(p, "&cThis user is not online");
                    return true;
                }
                UUID targetId = p.getUniqueId();
                UUID expected = pending.get(targetId);
                if (expected == null || !expected.equals(challenger.getUniqueId())) {
                    sendError(p, "No pending duel request from " + challenger.getName());
                    return true;
                }
                pending.remove(targetId);
                BukkitRunnable t = timeouts.remove(targetId);
                if (t != null)
                    t.cancel();
                if (challenger != null && challenger.isOnline())
                    challenger.sendMessage(ChatColor.YELLOW + p.getName() + " denied your duel request.");
                p.sendMessage(ChatColor.YELLOW + "You denied the duel request.");
                try {
                    p.closeInventory();
                } catch (Throwable ignored) {
                }
                return true;
            }
            return denyChallenge(p);
        }

        // treat as player name -> send challenge
        Player target = Bukkit.getPlayer(sub);
        if (target == null || !target.isOnline()) {
            sendError(p, "&cThis user is not online");
            return true;
        }
        if (target.getUniqueId().equals(p.getUniqueId())) {
            sendError(p, "You cannot duel yourself.");
            return true;
        }

        UUID tid = target.getUniqueId();
        // block sending a duel request to a player who is currently in combat
        try {
            if (plugin.isInCombat(tid)) {
                String text = translate("&cThat player is currently in combat.");
                try {
                    p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(text));
                } catch (Throwable ignored) {
                }
                try {
                    p.sendMessage(net.md_5.bungee.api.ChatColor.RED + text);
                } catch (Throwable ignored) {
                }
                try {
                    p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (pending.containsKey(tid)) {
            sendError(p, "That player already has a pending duel request.");
            return true;
        }

        // If the target has ignored the requester, block and notify requester
        try {
            if (com.emporium.survival.manager.IgnoreManager.isIgnored(tid, p.getUniqueId())) {
                p.sendMessage(translate("&7You are ignored by this player"));
                return true;
            }
        } catch (Throwable ignored) {
        }
        // Put into preconfirm so requester can confirm via GUI
        preconfirm.put(p.getUniqueId(), tid);
        openConfirmationGui(p, target);

        return true;
    }

    public boolean acceptChallenge(Player p) {
        UUID clickerId = p.getUniqueId();
        // If this player is a requester confirming before the request is sent
        if (preconfirm.containsKey(clickerId)) {
            UUID tid = preconfirm.remove(clickerId);
            // if the target has ignored the requester, block and notify requester
            try {
                if (com.emporium.survival.manager.IgnoreManager.isIgnored(tid, clickerId)) {
                    try {
                        p.sendMessage(translate("&7You are ignored by this player"));
                    } catch (Throwable ignored) {
                    }
                    return true;
                }
            } catch (Throwable ignored) {
            }
            // create pending request for the target
            pending.put(tid, clickerId);
            Player requester = p;
            Player target = Bukkit.getPlayer(tid);
            requester.sendMessage(
                    ChatColor.GREEN + "Duel request sent to " + (target != null ? target.getName() : "player"));
            if (target != null && target.isOnline()) {
                // send clickable chat to target instead of opening GUI
                try {
                    // Build message: &7{SENDER} has requested you to a duel match. &a[Accept]
                    // &4[Refuse]
                    TextComponent prefix = new TextComponent(
                            requester.getName() + " has requested you to a duel match.");
                    prefix.setColor(ChatColor.GRAY);
                    TextComponent sep = new TextComponent(" ");
                    TextComponent acceptComp = new TextComponent("[Accept]");
                    acceptComp.setColor(ChatColor.GREEN);
                    acceptComp.setClickEvent(
                            new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel accept " + requester.getName()));
                    acceptComp.setHoverEvent(
                            new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("Accept duel").create()));
                    TextComponent refuseComp = new TextComponent("[Refuse]");
                    refuseComp.setColor(ChatColor.DARK_RED);
                    refuseComp.setClickEvent(
                            new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel deny " + requester.getName()));
                    refuseComp.setHoverEvent(
                            new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("Decline duel").create()));
                    target.spigot().sendMessage(prefix, sep, acceptComp, sep, refuseComp);
                    try {
                        target.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                                new TextComponent(translate("&7You have a duel request from &a{SENDER}")
                                        .replace("{SENDER}", requester.getName())));
                    } catch (Throwable ignored) {
                    }
                    try {
                        try {
                            target.playSound(target.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
                        } catch (Throwable t) {
                            target.playSound(target.getLocation(), "minecraft:block.note_block.bell", 1.0f, 1.0f);
                        }
                        // repeat shortly after to ensure client receives it
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            try {
                                target.playSound(target.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f,
                                        1.0f);
                            } catch (Throwable ex) {
                                try {
                                    target.playSound(target.getLocation(), "minecraft:block.note_block.bell", 1.0f,
                                            1.0f);
                                } catch (Throwable ignored) {
                                }
                            }
                        }, 2L);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }
            }
            // schedule timeout
            BukkitRunnable task = new BukkitRunnable() {
                @Override
                public void run() {
                    try {
                        if (pending.remove(tid) != null) {
                            timeouts.remove(tid);
                            Player ch = Bukkit.getPlayer(requester.getUniqueId());
                            if (ch != null && ch.isOnline())
                                ch.sendMessage(ChatColor.RED + "Your duel request to "
                                        + (target != null ? target.getName() : "player") + " has expired.");
                            Player tnow = Bukkit.getPlayer(tid);
                            if (tnow != null && tnow.isOnline())
                                tnow.sendMessage(
                                        ChatColor.RED + "Duel request from " + requester.getName() + " has expired.");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            timeouts.put(tid, task);
            task.runTaskLater(plugin, 20L * 30);
            try {
                p.closeInventory();
            } catch (Throwable ignored) {
            }
            return true;
        }

        // Otherwise, this player is the target accepting an incoming request
        UUID targetId = clickerId;
        if (!pending.containsKey(targetId)) {
            sendError(p, "You have no pending duel requests.");
            return true;
        }
        UUID fromId = pending.remove(targetId);
        BukkitRunnable t = timeouts.remove(targetId);
        if (t != null)
            t.cancel();
        Player challenger = Bukkit.getPlayer(fromId);
        if (challenger == null || !challenger.isOnline()) {
            sendError(p, "Challenger is no longer online.");
            return true;
        }
        challenger.sendMessage(ChatColor.GREEN + p.getName() + " accepted your duel request!");
        p.sendMessage(ChatColor.GREEN + "You accepted the duel with " + challenger.getName() + ".");
        try {
            challenger.playSound(challenger.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        } catch (Throwable ex) {
            try {
                challenger.playSound(challenger.getLocation(), "minecraft:entity.player.levelup", 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
        }
        try {
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        } catch (Throwable ex) {
            try {
                p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1.0f, 1.0f);
            } catch (Throwable ignored) {
            }
        }
        try {
            p.closeInventory();
        } catch (Throwable ignored) {
        }
        try {
            challenger.closeInventory();
        } catch (Throwable ignored) {
        }
        startDuel(challenger, p);
        return true;
    }

    private void startDuel(Player a, Player b) {
        try {
            // stop queue timers if either was in queue
            try {
                stopQueueTimer(a.getUniqueId());
            } catch (Throwable ignored) {
            }
            try {
                stopQueueTimer(b.getUniqueId());
            } catch (Throwable ignored) {
            }
            // register active duel mapping (both directions)
            try {
                activeDuels.put(a.getUniqueId(), b.getUniqueId());
            } catch (Throwable ignored) {
            }
            try {
                activeDuels.put(b.getUniqueId(), a.getUniqueId());
            } catch (Throwable ignored) {
            }
            FileConfiguration cfg = loadCfg();
            int min = Math.max(0, cfg.getInt("teleport.min", 5000));
            int max = Math.max(min, cfg.getInt("teleport.max", 10000));
            int minDist = Math.max(0, cfg.getInt("teleport.minDistance", 10));
            String worldName = cfg.getString("teleport.world", "");
            org.bukkit.World world = null;
            if (worldName != null && !worldName.isEmpty())
                world = Bukkit.getWorld(worldName);
            if (world == null)
                world = a.getWorld();

            java.util.Random rnd = new java.util.Random();
            org.bukkit.Location locA = null;
            org.bukkit.Location locB = null;
            int attempts = 0;
            double half = Math.max(0.1, minDist / 2.0);
            // build allowed biome set from config (defaults if empty)
            List<String> allowedNames = cfg.getStringList("teleport.allowedBiomes");
            if (allowedNames == null || allowedNames.isEmpty())
                allowedNames = List.of("PLAINS", "SUNFLOWER_PLAINS", "MUSHROOM_FIELDS", "SAVANNA", "DESERT",
                        "BADLANDS");
            final Set<org.bukkit.block.Biome> allowedBiomes = new HashSet<>();
            for (String n : allowedNames) {
                if (n == null)
                    continue;
                try {
                    allowedBiomes.add(org.bukkit.block.Biome.valueOf(n.toUpperCase()));
                } catch (Throwable ignored) {
                }
            }

            // pick a single center point in an allowed biome, then place A and B on the
            // same Z offset left/right
            while (attempts++ < 200) {
                double centerAngle = rnd.nextDouble() * Math.PI * 2.0;
                double centerDist = min + rnd.nextDouble() * (max - min);
                double cx = Math.cos(centerAngle) * centerDist;
                double cz = Math.sin(centerAngle) * centerDist;
                org.bukkit.Location center = new org.bukkit.Location(world, cx, 0, cz);
                try {
                    center.setY(world.getHighestBlockAt(center).getY() + 1);
                } catch (Throwable ignored) {
                    center.setY(64);
                }

                // check biome whitelist
                try {
                    org.bukkit.block.Biome biome = center.getBlock().getBiome();
                    if (!allowedBiomes.isEmpty() && !allowedBiomes.contains(biome))
                        continue;
                } catch (Throwable ignored) {
                }

                // place A and B at same Z (cx +/- half)
                locA = center.clone().add(-half, 0, 0);
                locB = center.clone().add(half, 0, 0);
                try {
                    locA.setY(world.getHighestBlockAt(locA).getY() + 1);
                } catch (Throwable ignored) {
                    locA.setY(64);
                }
                try {
                    locB.setY(world.getHighestBlockAt(locB).getY() + 1);
                } catch (Throwable ignored) {
                    locB.setY(64);
                }
                try {
                    locA = findSafeLocation(world, locA, 20, 10);
                } catch (Throwable ignored) {
                }
                try {
                    locB = findSafeLocation(world, locB, 20, 10);
                } catch (Throwable ignored) {
                }

                if (locA.distance(locB) >= minDist)
                    break;
            }
            if (locA == null || locB == null) {
                // fallback: teleport to current locations
                locA = a.getLocation();
                locB = b.getLocation();
            }

            // set yaw/pitch so they face each other
            try {
                if (locA != null && locB != null) {
                    double dx = locB.getX() - locA.getX();
                    double dy = locB.getY() - locA.getY();
                    double dz = locB.getZ() - locA.getZ();
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    float yawA = (float) Math.toDegrees(Math.atan2(-dx, dz));
                    float pitchA = (float) -Math.toDegrees(Math.atan2(dy, dist));
                    float yawB = (float) Math.toDegrees(Math.atan2(-(-dx), -dz));
                    float pitchB = (float) -Math.toDegrees(Math.atan2(-dy, dist));
                    locA.setYaw(yawA);
                    locA.setPitch(pitchA);
                    locB.setYaw(yawB);
                    locB.setPitch(pitchB);
                }
            } catch (Throwable ignored) {
            }

            try {
                if (locA != null)
                    a.teleport(locA);
            } catch (Throwable ignored) {
            }
            try {
                if (locB != null)
                    b.teleport(locB);
            } catch (Throwable ignored) {
            }

            // apply a slow falling effect: teleport them slightly higher then give
            // SLOW_FALLING
            try {
                int fallHeight = Math.max(0, loadCfg().getInt("teleport.fallHeight", 10));
                if (fallHeight > 0) {
                    try {
                        if (locA != null) {
                            org.bukkit.Location upA = locA.clone().add(0, fallHeight, 0);
                            try {
                                upA.setY(a.getWorld().getHighestBlockAt(upA).getY() + 1);
                            } catch (Throwable ignored) {
                            }
                            try {
                                a.teleport(upA);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        if (locB != null) {
                            org.bukkit.Location upB = locB.clone().add(0, fallHeight, 0);
                            try {
                                upB.setY(b.getWorld().getHighestBlockAt(upB).getY() + 1);
                            } catch (Throwable ignored) {
                            }
                            try {
                                b.teleport(upB);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
                // apply slow falling potion so they descend gently
                try {
                    int slowSec = Math.max(1, loadCfg().getInt("ui.countdown.seconds", 5) + 10);
                    int slowTicks = slowSec * 20;
                    try {
                        a.addPotionEffect(new org.bukkit.potion.PotionEffect(
                                org.bukkit.potion.PotionEffectType.SLOW_FALLING, slowTicks, 0));
                    } catch (Throwable ignored) {
                    }
                    try {
                        b.addPotionEffect(new org.bukkit.potion.PotionEffect(
                                org.bukkit.potion.PotionEffectType.SLOW_FALLING, slowTicks, 0));
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }
            } catch (Throwable ignored) {
            }

            // freeze players during countdown so they cannot move position (they may look
            // around)
            try {
                if (locA != null)
                    frozen.add(a.getUniqueId());
            } catch (Throwable ignored) {
            }
            try {
                if (locB != null)
                    frozen.add(b.getUniqueId());
            } catch (Throwable ignored) {
            }

            FileConfiguration cfgUi = loadCfg();
            String title = translate(cfgUi.getString("ui.title", "&4ᴄᴀѕᴜᴀʟ ᴅᴜᴇʟ"));
            String subtitle = translate(cfgUi.getString("ui.subtitle", "&fFight players and steal their loot"));
            String actionTpl = cfgUi.getString("ui.actionbar",
                    "&7Your opponent &a{GAMERTAG}&7 has a &a{CHANCE}&7 winrate. Good luck!");
            String soundName = cfgUi.getString("ui.playsound", "minecraft:entity.elder_guardian.curse");

            // compute random chance for each (sum to 100)
            double raw = Math.max(0.0, Math.min(100.0, 20.0 + rnd.nextDouble() * 60.0));
            double chanceA = Math.round(raw * 100.0) / 100.0;
            double chanceB = Math.round((100.0 - raw) * 100.0) / 100.0;

            String actionA = translate(actionTpl).replace("{GAMERTAG}", b.getName()).replace("{CHANCE}",
                    String.format("%.2f%%", chanceB));
            String actionB = translate(actionTpl).replace("{GAMERTAG}", a.getName()).replace("{CHANCE}",
                    String.format("%.2f%%", chanceA));

            // countdown titles + persistent actionbar while countdown runs
            int countdown = Math.max(1, cfgUi.getInt("ui.countdown.seconds", 5));
            String countdownFmt = cfgUi.getString("ui.countdown.format", "&4{N} ѕᴇᴄᴏɴᴅѕ until 1");
            String goodluckTitle = cfgUi.getString("ui.countdown.goodluck", "&4ɢᴏᴏᴅʟᴜᴄᴋ");
            final int cd = countdown;
            final String cfmt = countdownFmt;
            final String gTitle = goodluckTitle;
            final String actA = actionA;
            final String actB = actionB;
            final String subFinal = subtitle;

            new BukkitRunnable() {
                int tick = 0;

                @Override
                public void run() {
                    try {
                        int remaining = cd - tick;
                        if (remaining > 0) {
                            String tA = translate(cfmt).replace("{N}", String.valueOf(remaining));
                            String tB = tA;
                            try {
                                a.sendTitle(tA, subFinal, 0, 20, 0);
                            } catch (Throwable ignored) {
                            }
                            try {
                                b.sendTitle(tB, subFinal, 0, 20, 0);
                            } catch (Throwable ignored) {
                            }
                            try {
                                a.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(translate(actA)));
                            } catch (Throwable ignored) {
                            }
                            try {
                                b.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(translate(actB)));
                            } catch (Throwable ignored) {
                            }
                            // play tripwire click per countdown tick
                            try {
                                a.playSound(a.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f);
                            } catch (Throwable ex) {
                                try {
                                    a.playSound(a.getLocation(), "minecraft:block.tripwire.click_on", 1.0f, 1.0f);
                                } catch (Throwable ignored) {
                                }
                            }
                            try {
                                b.playSound(b.getLocation(), org.bukkit.Sound.BLOCK_TRIPWIRE_CLICK_ON, 1.0f, 1.0f);
                            } catch (Throwable ex) {
                                try {
                                    b.playSound(b.getLocation(), "minecraft:block.tripwire.click_on", 1.0f, 1.0f);
                                } catch (Throwable ignored) {
                                }
                            }
                        } else {
                            String good = translate(gTitle);
                            try {
                                a.sendTitle(good, subFinal, 5, 40, 5);
                            } catch (Throwable ignored) {
                            }
                            try {
                                b.sendTitle(good, subFinal, 5, 40, 5);
                            } catch (Throwable ignored) {
                            }
                            // one last actionbar
                            try {
                                a.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(translate(actA)));
                            } catch (Throwable ignored) {
                            }
                            try {
                                b.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(translate(actB)));
                            } catch (Throwable ignored) {
                            }
                            try {
                                frozen.remove(a.getUniqueId());
                            } catch (Throwable ignored) {
                            }
                            try {
                                frozen.remove(b.getUniqueId());
                            } catch (Throwable ignored) {
                            }
                            // play elder guardian ambient when GOODLUCK shows
                            try {
                                a.playSound(a.getLocation(), org.bukkit.Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 1.0f,
                                        1.0f);
                            } catch (Throwable ex) {
                                try {
                                    a.playSound(a.getLocation(), "minecraft:entity.elder_guardian.ambient", 1.0f, 1.0f);
                                } catch (Throwable ignored) {
                                }
                            }
                            try {
                                b.playSound(b.getLocation(), org.bukkit.Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 1.0f,
                                        1.0f);
                            } catch (Throwable ex) {
                                try {
                                    b.playSound(b.getLocation(), "minecraft:entity.elder_guardian.ambient", 1.0f, 1.0f);
                                } catch (Throwable ignored) {
                                }
                            }
                            this.cancel();
                        }
                    } catch (Throwable ignored) {
                    }
                    tick++;
                }
            }.runTaskTimer(plugin, 0L, 20L);

            // schedule a silent match timeout (default 3 minutes)
            try {
                int matchSeconds = Math.max(60, loadCfg().getInt("ui.matchTimeoutSeconds", 180));
                UUID aId = a.getUniqueId();
                UUID bId = b.getUniqueId();
                BukkitRunnable timeout = new BukkitRunnable() {
                    @Override
                    public void run() {
                        try {
                            // if duel still active, end it silently as a draw/timeout
                            UUID oppA = activeDuels.get(aId);
                            UUID oppB = activeDuels.get(bId);
                            if (oppA != null && oppA.equals(bId) && oppB != null && oppB.equals(aId)) {
                                // cleanup
                                try {
                                    frozen.remove(aId);
                                } catch (Throwable ignored) {
                                }
                                try {
                                    frozen.remove(bId);
                                } catch (Throwable ignored) {
                                }
                                try {
                                    activeDuels.remove(aId);
                                } catch (Throwable ignored) {
                                }
                                try {
                                    activeDuels.remove(bId);
                                } catch (Throwable ignored) {
                                }
                                // cancel stored timers
                                try {
                                    cancelDuelTimersForPair(aId, bId);
                                } catch (Throwable ignored) {
                                }
                                // notify both players
                                Player pa = Bukkit.getPlayer(aId);
                                Player pb = Bukkit.getPlayer(bId);
                                if (pa != null && pa.isOnline()) {
                                    pa.sendMessage(ChatColor.YELLOW + "Duel ended: time expired.");
                                }
                                if (pb != null && pb.isOnline()) {
                                    pb.sendMessage(ChatColor.YELLOW + "Duel ended: time expired.");
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                };
                registerDuelTimer(aId, bId, timeout);
                timeout.runTaskLater(plugin, matchSeconds * 20L);
            } catch (Throwable ignored) {
            }

            // (sound handled by countdown runnable; no extra sound here)
        } catch (Throwable ignored) {
        }
    }

    public boolean denyChallenge(Player p) {
        UUID clickerId = p.getUniqueId();
        // If denying while in preconfirm (requester cancels their own confirmation)
        if (preconfirm.containsKey(clickerId)) {
            preconfirm.remove(clickerId);
            p.sendMessage(ChatColor.YELLOW + "You cancelled the duel request.");
            try {
                p.closeInventory();
            } catch (Throwable ignored) {
            }
            return true;
        }

        UUID targetId = clickerId;
        if (!pending.containsKey(targetId)) {
            sendError(p, "You have no pending duel requests.");
            return true;
        }
        UUID fromId = pending.remove(targetId);
        BukkitRunnable t = timeouts.remove(targetId);
        if (t != null)
            t.cancel();
        Player challenger = Bukkit.getPlayer(fromId);
        if (challenger != null && challenger.isOnline())
            challenger.sendMessage(ChatColor.YELLOW + p.getName() + " denied your duel request.");
        p.sendMessage(ChatColor.YELLOW + "You denied the duel request.");
        try {
            p.closeInventory();
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String cur = args[0].toLowerCase();
            List<String> out = new ArrayList<>();
            out.add("leave");
            out.add("queue");
            out.add("accept");
            out.add("deny");
            try {
                for (Player p : Bukkit.getOnlinePlayers())
                    out.add(p.getName());
            } catch (Throwable ignored) {
            }
            List<String> res = new ArrayList<>();
            for (String s : out)
                if (s.toLowerCase().startsWith(cur))
                    res.add(s);
            return res;
        }
        return Collections.emptyList();
    }
}
