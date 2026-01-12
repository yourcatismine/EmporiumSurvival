package com.emporium.survival.commands.settings;

import com.emporium.survival.EmporiumSurvival;
import com.emporium.survival.manager.UserSettings;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class SettingsCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;

    private final File dataFile;
    private YamlConfiguration data;
    private File settingsFile;
    private YamlConfiguration settingsCfg;

    public SettingsCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        // persist player settings into a .db file so they survive restarts
        this.dataFile = new File(plugin.getDataFolder(), "settings.db");
        this.settingsFile = new File(plugin.getDataFolder(), "settings/config.yml");
        ensureSettingsLoaded();
        loadData();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        if (data != null && data.isConfigurationSection("players")) {
            for (String key : data.getConfigurationSection("players").getKeys(false)) {
                if (data.getBoolean("players." + key + ".hidden", false)) {
                    try {
                        UserSettings.setHideChat(UUID.fromString(key), true);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                try {
                    if (data.getBoolean("players." + key + ".private_messages", false)) {
                        UserSettings.setPrivateMessagesDisabled(UUID.fromString(key), true);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // load persisted tpa/tpahere toggles into TpaCommand if available
        try {
            Object exec = plugin.getCommand("tpa") != null ? plugin.getCommand("tpa").getExecutor() : null;
            if (exec instanceof com.emporium.survival.commands.survival.TpaCommand) {
                com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
                for (String key : data.getConfigurationSection("players").getKeys(false)) {
                    try {
                        UUID id = UUID.fromString(key);
                        boolean tpaDisabled = data.getBoolean("players." + key + ".tpa", false);
                        boolean tpahereDisabled = data.getBoolean("players." + key + ".tpahere", false);
                        boolean tpaconfirmHidden = data.getBoolean("players." + key + ".tpaconfirm", false);
                        tc.setTpaDisabled(id, tpaDisabled);
                        tc.setTpahereDisabled(id, tpahereDisabled);
                        tc.setTpaconfirmHidden(id, tpaconfirmHidden);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureSettingsLoaded() {
        try {
            // Ensure folder exists
            File sfolder = new File(plugin.getDataFolder(), "settings");
            if (!sfolder.exists())
                sfolder.mkdirs();
            // Copy default resource if missing
            if (!settingsFile.exists()) {
                try {
                    plugin.saveResource("settings/config.yml", false);
                } catch (Throwable ignored) {
                }
            }
            if (!settingsFile.exists()) {
                // Try loading directly from bundled resource stream
                settingsCfg = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                        plugin.getResource("settings/config.yml"), java.nio.charset.StandardCharsets.UTF_8));
                return;
            }
            settingsCfg = YamlConfiguration.loadConfiguration(settingsFile);
        } catch (Throwable t) {
            settingsCfg = null;
        }
    }

    private String getSettingString(String path, String def) {
        if (settingsCfg != null && settingsCfg.contains(path))
            return settingsCfg.getString(path, def);
        return plugin.getConfig().getString(path, def);
    }

    private int getSettingInt(String path, int def) {
        if (settingsCfg != null && settingsCfg.contains(path))
            return settingsCfg.getInt(path, def);
        return plugin.getConfig().getInt(path, def);
    }

    private boolean getSettingBoolean(String path, boolean def) {
        if (settingsCfg != null && settingsCfg.contains(path))
            return settingsCfg.getBoolean(path, def);
        return plugin.getConfig().getBoolean(path, def);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;
        String title = ChatColor.translateAlternateColorCodes('&',
                getSettingString("settings.gui.title", "&fSettings"));
        Inventory inv = Bukkit.createInventory(null, 27, title);

        int signSlot = getSettingInt("settings.gui.sign-slot", 0);

        Material signMat = Material.matchMaterial(getSettingString("settings.gui.sign-item", "OAK_SIGN"));

        // Slot: Sign item only
        ItemStack sign = createNamedItem(signMat, getSettingString("settings.gui.sign-name", "&fsettings/[config.yml]"),
                buildSignLore(p, signSlot));
        inv.setItem(Math.max(0, Math.min(26, signSlot)), sign);

        // Add TPA and TPAHERE toggle items if configured
        try {
            // tpa
            int tpaSlot = getSettingInt("settings.tpa.slot", 18);
            Material tpaMat = Material.matchMaterial(getSettingString("settings.tpa.item", "ENDER_PEARL"));
            String tpaName = getSettingString("settings.tpa.name", "&aTPA Requests");
            String tpaLoreTpl = getSettingString("settings.tpa.lore", "Currently: {status}");
            boolean tpaDisabled = false;
            Object exec = plugin.getCommand("tpa") != null ? plugin.getCommand("tpa").getExecutor() : null;
            if (exec instanceof com.emporium.survival.commands.survival.TpaCommand) {
                com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
                tpaDisabled = tc.isTpaDisabled(p.getUniqueId());
            }
            String statusRaw = tpaDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                    : getSettingString("settings.gui.status-on", "&aON");

            // FIX: Don't strip color here. Keep the colors from config.
            String displayStatus = ChatColor.translateAlternateColorCodes('&', statusRaw);

            String tpaLore = tpaLoreTpl.replace("{status}", displayStatus).replace("{slot}", String.valueOf(tpaSlot));
            inv.setItem(Math.max(0, Math.min(26, tpaSlot)), createNamedItem(
                    tpaMat != null ? tpaMat : Material.ENDER_PEARL, tpaName, Collections.singletonList(tpaLore)));

            // tpahere
            int hereSlot = getSettingInt("settings.tpahere.slot", 19);
            Material hereMat = Material.matchMaterial(getSettingString("settings.tpahere.item", "ENDER_EYE"));
            String hereName = getSettingString("settings.tpahere.name", "&aTPAHERE Requests");
            String hereLoreTpl = getSettingString("settings.tpahere.lore", "Currently: {status}");
            boolean hereDisabled = false;
            if (exec instanceof com.emporium.survival.commands.survival.TpaCommand) {
                com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
                hereDisabled = tc.isTpahereDisabled(p.getUniqueId());
            }
            String hereStatusRaw = hereDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                    : getSettingString("settings.gui.status-on", "&aON");

            // FIX: Don't strip color here.
            String hereDisplay = ChatColor.translateAlternateColorCodes('&', hereStatusRaw);

            String hereLore = hereLoreTpl.replace("{status}", hereDisplay).replace("{slot}", String.valueOf(hereSlot));
            inv.setItem(Math.max(0, Math.min(26, hereSlot)), createNamedItem(
                    hereMat != null ? hereMat : Material.ENDER_EYE, hereName, Collections.singletonList(hereLore)));

            // tpaconfirm (hide local confirm GUI)
            int tpaconfirmSlot = getSettingInt("settings.tpaconfirm.slot", 11);
            Material tpaconfirmMat = Material.matchMaterial(getSettingString("settings.tpaconfirm.item", "COMPASS"));
            String tpaconfirmName = getSettingString("settings.tpaconfirm.name", "&aHide TPA Confirm");
            String tpaconfirmLoreTpl = getSettingString("settings.tpaconfirm.lore", "Currently: {status}");
            boolean tpaconfirmHidden = false;
            if (exec instanceof com.emporium.survival.commands.survival.TpaCommand) {
                com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
                tpaconfirmHidden = tc.isTpaconfirmHidden(p.getUniqueId());
            }
            String tpaconfirmStatusRaw = tpaconfirmHidden ? getSettingString("settings.gui.status-off", "&cOFF")
                    : getSettingString("settings.gui.status-on", "&aON");
            String tpaconfirmDisplay = ChatColor.translateAlternateColorCodes('&', tpaconfirmStatusRaw);
            String tpaconfirmLore = tpaconfirmLoreTpl.replace("{status}", tpaconfirmDisplay).replace("{slot}",
                    String.valueOf(tpaconfirmSlot));
            inv.setItem(Math.max(0, Math.min(26, tpaconfirmSlot)),
                    createNamedItem(tpaconfirmMat != null ? tpaconfirmMat : Material.COMPASS, tpaconfirmName,
                            Collections.singletonList(tpaconfirmLore)));
            // private messages toggle
            try {
                int pmSlot = getSettingInt("settings.private_messages.slot", 1);
                Material pmMat = Material.matchMaterial(getSettingString("settings.private_messages.item", "OAK_SIGN"));
                String pmName = getSettingString("settings.private_messages.name", "&aPrivate Messages");
                String pmLoreTpl = getSettingString("settings.private_messages.lore", "Currently: {status}");
                boolean pmDisabled = UserSettings.isPrivateMessagesDisabled(p.getUniqueId());
                String pmStatusRaw = pmDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                        : getSettingString("settings.gui.status-on", "&aON");
                String pmDisplay = ChatColor.translateAlternateColorCodes('&', pmStatusRaw);
                String pmLore = pmLoreTpl.replace("{status}", pmDisplay).replace("{slot}", String.valueOf(pmSlot));
                inv.setItem(Math.max(0, Math.min(26, pmSlot)), createNamedItem(
                        pmMat != null ? pmMat : Material.OAK_SIGN, pmName, Collections.singletonList(pmLore)));
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }

        p.openInventory(inv);
        return true;
    }

    private List<String> buildSignLore(Player p, int signSlot) {
        String cfg = getSettingString("settings.gui.sign-lore", "");
        List<String> lore = new ArrayList<>();
        boolean hidden = UserSettings.isHideChat(p.getUniqueId());
        String statusOn = getSettingString("settings.gui.status-on", "&aON");
        String statusOff = getSettingString("settings.gui.status-off", "&cOFF");
        String statusRaw = hidden ? statusOff : statusOn;
        String displayStatus = ChatColor.translateAlternateColorCodes('&', statusRaw);
        if (cfg != null && !cfg.isEmpty()) {
            if (cfg.contains("{status}")) {
                int idx = cfg.indexOf("{status}");
                String before = cfg.substring(0, idx);
                String after = cfg.substring(idx + "{status}".length());
                String out = "&7" + before + displayStatus + after;
                out = out.replace("{slot}", String.valueOf(signSlot));
                lore.add(ChatColor.translateAlternateColorCodes('&', out));
                return lore;
            } else {
                String out = cfg.replace("{slot}", String.valueOf(signSlot)).replace("{status}", displayStatus);
                lore.add(ChatColor.translateAlternateColorCodes('&', out));
                return lore;
            }
        }
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&7Click slot " + signSlot + " to toggle Hide Chat — Status: " + (hidden ? statusOff : statusOn)));
        return lore;
    }

    private ItemStack createNamedItem(Material mat, String name, List<String> lore) {
        ItemStack item;
        try {
            item = new ItemStack(mat);
        } catch (Throwable t) {
            item = new ItemStack(Material.OAK_SIGN);
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (lore != null) {
                List<String> pretty = new ArrayList<>();
                for (String s : lore) {
                    // FIX: REMOVED stripColor().
                    // FIX: ADDED "&f" to the front.
                    // This forces the text to be White/Normal by default, preventing purple
                    // italics.
                    // If your config has "&cOFF", the &c will override the &f automatically.
                    pretty.add(ChatColor.translateAlternateColorCodes('&', "&f" + s));
                }
                meta.setLore(pretty);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent evt) {
        if (evt.getView() == null)
            return;
        String title = ChatColor.translateAlternateColorCodes('&',
                getSettingString("settings.gui.title", "&fSettings"));
        if (!title.equals(evt.getView().getTitle()))
            return;
        evt.setCancelled(true);
        if (!(evt.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) evt.getWhoClicked();
        int slot = evt.getRawSlot();
        int signSlotCfg = getSettingInt("settings.gui.sign-slot", 0);
        if (slot != signSlotCfg)
            return;

        toggleForPlayer(p);

        // Refresh the inventory visuals
        plugin.getSchedulerAdapter().runTask(() -> {
            if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                Inventory inv = p.getOpenInventory().getTopInventory();
                int signSlot = Math.max(0, Math.min(26, signSlotCfg));
                Material signMatLocal = Material.matchMaterial(getSettingString("settings.gui.sign-item", "OAK_SIGN"));
                inv.setItem(signSlot,
                        createNamedItem(signMatLocal,
                                getSettingString("settings.gui.sign-name", "&fsettings/[config.yml]"),
                                buildSignLore(p, signSlot)));
            }
        });
    }

    // helper to save arbitrary boolean under players.<uuid>.<key>
    private void saveToggleEntry(UUID id, String key, boolean enabled) {
        if (data == null)
            loadData();
        if (enabled)
            data.set("players." + id.toString() + "." + key, true);
        else
            data.set("players." + id.toString() + "." + key, null);
        saveFile();
    }

    @EventHandler
    public void onInventoryClickToggle(InventoryClickEvent evt) {
        // No-op handler placeholder (signature must accept only the event)
    }

    @EventHandler
    public void onInventoryClickFull(InventoryClickEvent evt) {
        if (evt.getView() == null)
            return;
        String title = ChatColor.translateAlternateColorCodes('&',
                getSettingString("settings.gui.title", "&fSettings"));
        if (!title.equals(evt.getView().getTitle()))
            return;
        evt.setCancelled(true);
        if (!(evt.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) evt.getWhoClicked();
        int slot = evt.getRawSlot();

        int signSlotCfg = getSettingInt("settings.gui.sign-slot", 0);
        if (slot == signSlotCfg)
            return;

        int tpaSlot = getSettingInt("settings.tpa.slot", 18);
        int hereSlot = getSettingInt("settings.tpahere.slot", 19);
        int tpaconfirmSlot = getSettingInt("settings.tpaconfirm.slot", 11);
        Object exec = plugin.getCommand("tpa") != null ? plugin.getCommand("tpa").getExecutor() : null;
        if (slot == tpaSlot) {
            if (!(exec instanceof com.emporium.survival.commands.survival.TpaCommand))
                return;
            com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
            UUID id = p.getUniqueId();
            boolean cur = tc.isTpaDisabled(id);
            tc.setTpaDisabled(id, !cur);
            saveToggleEntry(id, "tpa", !cur);
            // notify according to config if set
            String msg = !cur ? getSettingString("settings.tpa.notify-enabled", "")
                    : getSettingString("settings.tpa.notify-disabled", "");
            if (msg != null && !msg.isEmpty()) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
                try {
                    p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(
                                    ChatColor.translateAlternateColorCodes('&', msg)));
                } catch (Throwable ignored) {
                }
            }
            boolean newDisabled = !cur;
            try {
                playSoundFromConfig(p, newDisabled ? getSettingString("settings.tpa.sound-off", "")
                        : getSettingString("settings.tpa.sound-on", ""));
            } catch (Throwable ignored) {
            }
            // refresh GUI
            plugin.getSchedulerAdapter().runTask(() -> {
                if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                    Inventory inv = p.getOpenInventory().getTopInventory();
                    Material tpaMat = Material.matchMaterial(getSettingString("settings.tpa.item", "ENDER_PEARL"));
                    String tpaName = getSettingString("settings.tpa.name", "&aTPA Requests");
                    String tpaLoreTpl = getSettingString("settings.tpa.lore", "Currently: {status}");
                    boolean currentDisabled = tc.isTpaDisabled(id);
                    String status = currentDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                            : getSettingString("settings.gui.status-on", "&aON");

                    // FIX: Don't strip color here
                    String display = ChatColor.translateAlternateColorCodes('&', status);

                    String lore = tpaLoreTpl.replace("{status}", display).replace("{slot}", String.valueOf(tpaSlot));
                    inv.setItem(tpaSlot, createNamedItem(tpaMat != null ? tpaMat : Material.ENDER_PEARL, tpaName,
                            Collections.singletonList(lore)));
                }
            });
            return;
        }
        if (slot == tpaconfirmSlot) {
            if (!(exec instanceof com.emporium.survival.commands.survival.TpaCommand))
                return;
            com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
            UUID id = p.getUniqueId();
            boolean cur = tc.isTpaconfirmHidden(id);
            tc.setTpaconfirmHidden(id, !cur);
            saveToggleEntry(id, "tpaconfirm", !cur);
            String msg = !cur ? getSettingString("settings.tpaconfirm.notify-enabled", "")
                    : getSettingString("settings.tpaconfirm.notify-disabled", "");
            if (msg != null && !msg.isEmpty()) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
                try {
                    p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(
                                    ChatColor.translateAlternateColorCodes('&', msg)));
                } catch (Throwable ignored) {
                }
            }
            boolean newDisabled = !cur;
            try {
                playSoundFromConfig(p, newDisabled ? getSettingString("settings.tpaconfirm.sound-off", "")
                        : getSettingString("settings.tpaconfirm.sound-on", ""));
            } catch (Throwable ignored) {
            }
            plugin.getSchedulerAdapter().runTask(() -> {
                if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                    Inventory inv = p.getOpenInventory().getTopInventory();
                    Material mat = Material.matchMaterial(getSettingString("settings.tpaconfirm.item", "COMPASS"));
                    String name = getSettingString("settings.tpaconfirm.name", "&aHide TPA Confirm");
                    String loreTpl = getSettingString("settings.tpaconfirm.lore", "Currently: {status}");
                    boolean currentHidden = tc.isTpaconfirmHidden(id);
                    String status = currentHidden ? getSettingString("settings.gui.status-off", "&cOFF")
                            : getSettingString("settings.gui.status-on", "&aON");
                    String display = ChatColor.translateAlternateColorCodes('&', status);
                    String lore = loreTpl.replace("{status}", display).replace("{slot}",
                            String.valueOf(tpaconfirmSlot));
                    inv.setItem(tpaconfirmSlot, createNamedItem(mat != null ? mat : Material.COMPASS, name,
                            Collections.singletonList(lore)));
                }
            });
            return;
        }
        if (slot == hereSlot) {
            if (!(exec instanceof com.emporium.survival.commands.survival.TpaCommand))
                return;
            com.emporium.survival.commands.survival.TpaCommand tc = (com.emporium.survival.commands.survival.TpaCommand) exec;
            UUID id = p.getUniqueId();
            boolean cur = tc.isTpahereDisabled(id);
            tc.setTpahereDisabled(id, !cur);
            saveToggleEntry(id, "tpahere", !cur);
            String msg = !cur ? getSettingString("settings.tpahere.notify-enabled", "")
                    : getSettingString("settings.tpahere.notify-disabled", "");
            if (msg != null && !msg.isEmpty()) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
                try {
                    p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                            new net.md_5.bungee.api.chat.TextComponent(
                                    ChatColor.translateAlternateColorCodes('&', msg)));
                } catch (Throwable ignored) {
                }
            }
            boolean newDisabled = !cur;
            try {
                playSoundFromConfig(p, newDisabled ? getSettingString("settings.tpahere.sound-off", "")
                        : getSettingString("settings.tpahere.sound-on", ""));
            } catch (Throwable ignored) {
            }
            plugin.getSchedulerAdapter().runTask(() -> {
                if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                    Inventory inv = p.getOpenInventory().getTopInventory();
                    Material hereMat = Material.matchMaterial(getSettingString("settings.tpahere.item", "ENDER_EYE"));
                    String hereName = getSettingString("settings.tpahere.name", "&aTPAHERE Requests");
                    String hereLoreTpl = getSettingString("settings.tpahere.lore", "Currently: {status}");
                    boolean currentDisabled = tc.isTpahereDisabled(id);
                    String status = currentDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                            : getSettingString("settings.gui.status-on", "&aON");

                    // FIX: Don't strip color here
                    String display = ChatColor.translateAlternateColorCodes('&', status);

                    String lore = hereLoreTpl.replace("{status}", display).replace("{slot}", String.valueOf(hereSlot));
                    inv.setItem(hereSlot, createNamedItem(hereMat != null ? hereMat : Material.ENDER_EYE, hereName,
                            Collections.singletonList(lore)));
                }
            });
            return;
        }
        int pmSlot = getSettingInt("settings.private_messages.slot", 1);
        if (slot == pmSlot) {
            UUID id = p.getUniqueId();
            boolean cur = UserSettings.isPrivateMessagesDisabled(id);
            UserSettings.setPrivateMessagesDisabled(id, !cur);
            saveToggleEntry(id, "private_messages", !cur);
            // No chat/actionbar notification when toggling private messages (silent toggle)
            boolean newDisabled = !cur;
            try {
                playSoundFromConfig(p, newDisabled ? getSettingString("settings.private_messages.sound-off", "")
                        : getSettingString("settings.private_messages.sound-on", ""));
            } catch (Throwable ignored) {
            }
            plugin.getSchedulerAdapter().runTask(() -> {
                if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                    Inventory inv = p.getOpenInventory().getTopInventory();
                    Material pmMat = Material
                            .matchMaterial(getSettingString("settings.private_messages.item", "OAK_SIGN"));
                    String pmName = getSettingString("settings.private_messages.name", "&aPrivate Messages");
                    String pmLoreTpl = getSettingString("settings.private_messages.lore", "Currently: {status}");
                    boolean currentDisabled = UserSettings.isPrivateMessagesDisabled(id);
                    String status = currentDisabled ? getSettingString("settings.gui.status-off", "&cOFF")
                            : getSettingString("settings.gui.status-on", "&aON");
                    String display = ChatColor.translateAlternateColorCodes('&', status);
                    String lore = pmLoreTpl.replace("{status}", display).replace("{slot}", String.valueOf(pmSlot));
                    inv.setItem(pmSlot, createNamedItem(pmMat != null ? pmMat : Material.OAK_SIGN, pmName,
                            Collections.singletonList(lore)));
                }
            });
            return;
        }
    }

    private void toggleForPlayer(Player p) {
        UUID id = p.getUniqueId();
        if (UserSettings.isHideChat(id)) {
            // Turning OFF hide chat (Making chat visible)
            UserSettings.setHideChat(id, false);
            saveEntry(id, false);
            // Silent: do not send chat notification message, only play sound
            playSoundFromConfig(p, getSettingString("settings.hidechat.sound-off", ""));
        } else {
            // Turning ON hide chat (Hiding chat)
            UserSettings.setHideChat(id, true);
            saveEntry(id, true);
            // Silent: do not send chat notification message, only play sound
            playSoundFromConfig(p, getSettingString("settings.hidechat.sound-on", ""));
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent evt) {
        // Remove recipients who have hidechat enabled
        evt.getRecipients().removeIf(recipient -> UserSettings.isHideChat(recipient.getUniqueId()));
    }

    private void saveEntry(UUID id, boolean hidden) {
        if (data == null)
            loadData();
        if (hidden) {
            data.set("players." + id.toString() + ".hidden", true);
        } else {
            data.set("players." + id.toString(), null);
        }
        saveFile();
    }

    private void loadData() {
        try {
            if (!plugin.getDataFolder().exists())
                plugin.getDataFolder().mkdirs();
            if (!dataFile.exists())
                dataFile.createNewFile();
            data = YamlConfiguration.loadConfiguration(dataFile);
        } catch (Throwable t) {
            data = new YamlConfiguration();
        }
    }

    private void saveFile() {
        try {
            if (data == null)
                data = new YamlConfiguration();
            data.save(dataFile);
        } catch (Throwable ignored) {
        }
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty())
            return;
        try {
            String enumName = soundCfg.contains(":") ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {
        }
    }
}