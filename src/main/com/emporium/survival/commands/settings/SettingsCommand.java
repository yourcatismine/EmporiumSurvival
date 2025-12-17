package com.emporium.survival.commands.settings;

import com.emporium.survival.EmporiumSurvival;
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
import java.util.List;
import java.util.Map;
import com.emporium.survival.manager.UserSettings;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SettingsCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    

    private final File dataFile;
    private YamlConfiguration data;
    private File settingsFile;
    private YamlConfiguration settingsCfg;

    public SettingsCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "hidechat.yml");
        this.settingsFile = new File(plugin.getDataFolder(), "settings/config.yml");
        ensureSettingsLoaded();
        loadData();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        if (data != null && data.isConfigurationSection("players")) {
            for (String key : data.getConfigurationSection("players").getKeys(false)) {
                if (data.getBoolean("players." + key + ".hidden", false)) {
                    try { UserSettings.setHideChat(UUID.fromString(key), true); } catch (IllegalArgumentException ignored) {}
                }
            }
        }
    }

    private void ensureSettingsLoaded() {
        try {
            // Ensure folder exists
            File sfolder = new File(plugin.getDataFolder(), "settings");
            if (!sfolder.exists()) sfolder.mkdirs();
            // Copy default resource if missing
            if (!settingsFile.exists()) {
                try {
                    plugin.saveResource("settings/config.yml", false);
                } catch (Throwable ignored) {}
            }
            if (!settingsFile.exists()) {
                // Try loading directly from bundled resource stream
                settingsCfg = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(plugin.getResource("settings/config.yml"), java.nio.charset.StandardCharsets.UTF_8));
                return;
            }
            settingsCfg = YamlConfiguration.loadConfiguration(settingsFile);
        } catch (Throwable t) {
            settingsCfg = null;
        }
    }

    private String getSettingString(String path, String def) {
        if (settingsCfg != null && settingsCfg.contains(path)) return settingsCfg.getString(path, def);
        return plugin.getConfig().getString(path, def);
    }

    private int getSettingInt(String path, int def) {
        if (settingsCfg != null && settingsCfg.contains(path)) return settingsCfg.getInt(path, def);
        return plugin.getConfig().getInt(path, def);
    }

    private boolean getSettingBoolean(String path, boolean def) {
        if (settingsCfg != null && settingsCfg.contains(path)) return settingsCfg.getBoolean(path, def);
        return plugin.getConfig().getBoolean(path, def);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;
        String title = ChatColor.translateAlternateColorCodes('&', getSettingString("settings.gui.title", "&fSettings"));
        Inventory inv = Bukkit.createInventory(null, 27, title);

        int signSlot = getSettingInt("settings.gui.sign-slot", 0);

        Material signMat = Material.matchMaterial(getSettingString("settings.gui.sign-item", "OAK_SIGN"));

        // Slot: Sign item only
        ItemStack sign = createNamedItem(signMat, getSettingString("settings.gui.sign-name", "&fsettings/[config.yml]"), buildSignLore(p, signSlot));
        inv.setItem(Math.max(0, Math.min(26, signSlot)), sign);

        p.openInventory(inv);
        return true;
    }

    private List<String> buildSignLore(Player p, int signSlot) {
        String cfg = getSettingString("settings.gui.sign-lore", "");
        List<String> lore = new ArrayList<>();
        boolean hidden = UserSettings.isHideChat(p.getUniqueId());
        String statusOn = getSettingString("settings.gui.status-on", "&aON");
        String statusOff = getSettingString("settings.gui.status-off", "&cOFF");
        // If player has hide-chat enabled, that means PUBLIC CHAT is OFF for them
        String status = hidden ? statusOff : statusOn;
            if (cfg != null && !cfg.isEmpty()) {
                // If the configured string contains {status} we make sure text before {status} is gray
                if (cfg.contains("{status}")) {
                    int idx = cfg.indexOf("{status}");
                    String before = cfg.substring(0, idx);
                    String after = cfg.substring(idx + "{status}".length());
                    String out = "&7" + before + status + after;
                    out = out.replace("{slot}", String.valueOf(signSlot));
                    lore.add(ChatColor.translateAlternateColorCodes('&', out));
                    return lore;
                } else {
                    String out = cfg.replace("{slot}", String.valueOf(signSlot)).replace("{status}", status);
                    lore.add(ChatColor.translateAlternateColorCodes('&', out));
                    return lore;
                }
        }
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Click slot " + signSlot + " to toggle Hide Chat — Status: " + (hidden ? statusOff : statusOn)));
        return lore;
    }

    // No separate toggle lore — the sign shows the status.

    private ItemStack createNamedItem(Material mat, String name, List<String> lore) {
        ItemStack item;
        try { item = new ItemStack(mat); } catch (Throwable t) { item = new ItemStack(Material.OAK_SIGN); }
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            List<String> pretty = new ArrayList<>();
            if (lore != null) for (String s : lore) pretty.add(ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(pretty);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent evt) {
        if (evt.getView() == null) return;
        String title = ChatColor.translateAlternateColorCodes('&', getSettingString("settings.gui.title", "&fSettings"));
        if (!title.equals(evt.getView().getTitle())) return;
        evt.setCancelled(true);
        if (!(evt.getWhoClicked() instanceof Player)) return;
        Player p = (Player) evt.getWhoClicked();
        int slot = evt.getRawSlot();
        int signSlotCfg = getSettingInt("settings.gui.sign-slot", 0);
        if (slot != signSlotCfg) return;

        toggleForPlayer(p);

        // Refresh the inventory visuals
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory() != null && title.equals(p.getOpenInventory().getTitle())) {
                Inventory inv = p.getOpenInventory().getTopInventory();
                int signSlot = Math.max(0, Math.min(26, signSlotCfg));
                Material signMatLocal = Material.matchMaterial(getSettingString("settings.gui.sign-item", "OAK_SIGN"));
                inv.setItem(signSlot, createNamedItem(signMatLocal, getSettingString("settings.gui.sign-name", "&fsettings/[config.yml]"), buildSignLore(p, signSlot)));
            }
        });
    }

    private void toggleForPlayer(Player p) {
        UUID id = p.getUniqueId();
            if (UserSettings.isHideChat(id)) {
                UserSettings.setHideChat(id, false);
            saveEntry(id, false);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', getSettingString("settings.hidechat.messages.disabled", "&aChat visible.")));
            playSoundFromConfig(p, getSettingString("settings.hidechat.sound-off", "minecraft:block.note_block.bass"));
            // Optional notification
                if (getSettingBoolean("settings.hidechat.notify-toggled", true)) {
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&', getSettingString("settings.hidechat.messages.notify-disabled", "&eHide chat turned off.")));
                }
            } else {
                UserSettings.setHideChat(id, true);
            saveEntry(id, true);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', getSettingString("settings.hidechat.messages.enabled", "&aChat hidden.")));
            playSoundFromConfig(p, getSettingString("settings.hidechat.sound-on", "minecraft:block.note_block.bell"));
                if (getSettingBoolean("settings.hidechat.notify-toggled", true)) {
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&', getSettingString("settings.hidechat.messages.notify-enabled", "&eHide chat turned on.")));
                }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent evt) {
        // Remove recipients who have hidechat enabled
        evt.getRecipients().removeIf(recipient -> UserSettings.isHideChat(recipient.getUniqueId()));
    }

    private void saveEntry(UUID id, boolean hidden) {
        if (data == null) loadData();
        if (hidden) {
            data.set("players." + id.toString() + ".hidden", true);
        } else {
            data.set("players." + id.toString(), null);
        }
        saveFile();
    }

    private void loadData() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            if (!dataFile.exists()) dataFile.createNewFile();
            data = YamlConfiguration.loadConfiguration(dataFile);
        } catch (Throwable t) {
            data = new YamlConfiguration();
        }
    }

    private void saveFile() {
        try {
            if (data == null) data = new YamlConfiguration();
            data.save(dataFile);
        } catch (Throwable ignored) {}
    }

    private void playSoundFromConfig(Player p, String soundCfg) {
        if (p == null || soundCfg == null || soundCfg.isEmpty()) return;
        try {
            String enumName = soundCfg.contains(":" ) ? soundCfg.split(":", 2)[1] : soundCfg;
            enumName = enumName.replace('.', '_').replace('-', '_').toUpperCase();
            Sound sound = Sound.valueOf(enumName);
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException ignored) {}
    }

}
