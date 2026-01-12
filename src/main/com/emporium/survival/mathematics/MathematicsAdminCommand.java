package com.emporium.survival.mathematics;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class MathematicsAdminCommand implements CommandExecutor, TabCompleter, Listener {
    private final JavaPlugin plugin;
    private final String mainTitle;
    private final String fillerName;
    private final String typeItemNameFmt;
    private final String typeItemLoreFmt;
    private final String saveAllName;
    private final String saveAllLore;
    private final String noPermissionMsg;

    private final String rewardsTitlePrefix;
    private final String backName;
    private final String backLore;
    private final boolean backNonObtainable;

    private final String msgSavedRewards;
    private final String msgFailedSave;
    private final String msgOnlyInGame;
    private final Set<UUID> suppressNextCloseSave = Collections.synchronizedSet(new HashSet<>());

    public MathematicsAdminCommand(JavaPlugin plugin) {
        this.plugin = plugin;
        File cfgFile = new File(plugin.getDataFolder(), "mathemathics/config.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
        this.mainTitle = colorize(cfg.getString("admin_gui.title", "&aMathematics Admin"));
        this.fillerName = colorize(cfg.getString("admin_gui.filler_name", " "));
        this.typeItemNameFmt = cfg.getString("admin_gui.type_item_name", "&a{type}");
        this.typeItemLoreFmt = cfg.getString("admin_gui.type_item_lore", "&7Click to edit rewards for {type}");
        this.saveAllName = colorize(cfg.getString("admin_gui.save_all_name", "&aSave All Rewards"));
        this.saveAllLore = colorize(cfg.getString("admin_gui.save_all_lore", "&7Saves rewards for all question types"));
        this.noPermissionMsg = colorize(cfg.getString("admin_gui.no_permission", "&cYou do not have permission"));

        this.rewardsTitlePrefix = cfg.getString("rewards_gui.title_prefix", "&aRewards - &e{type}");
        this.backName = colorize(cfg.getString("rewards_gui.back_name", "&cBack to Types"));
        this.backLore = colorize(cfg.getString("rewards_gui.back_lore", "&7Click to go back (saves rewards)"));
        this.backNonObtainable = cfg.getBoolean("rewards_gui.non_obtainable", true);

        this.msgSavedRewards = colorize(cfg.getString("messages.saved_rewards", "&aSaved rewards for {type}"));
        this.msgFailedSave = colorize(cfg.getString("messages.failed_save", "&cFailed to save rewards: {error}"));
        this.msgOnlyInGame = cfg.getString("messages.only_in_game", "This command can only be used in-game.");
    }

    private static final Pattern HEX_PATTERN = Pattern.compile("#([A-Fa-f0-9]{6})");

    private static String colorize(String input) {
        if (input == null)
            return "";
        String out = ChatColor.translateAlternateColorCodes('&', input);
        Matcher m = HEX_PATTERN.matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String hex = "#" + m.group(1);
            String repl = net.md_5.bungee.api.ChatColor.of(hex).toString();
            m.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // InventoryHolder used to reliably identify rewards GUIs
    public static class RewardsHolder implements org.bukkit.inventory.InventoryHolder {
        private final String type;

        public RewardsHolder(String type) {
            this.type = type;
        }

        public String getType() {
            return type;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        Player p = (Player) sender;
        if (args.length == 0 || !args[0].equalsIgnoreCase("admin")) {
            p.sendMessage(ChatColor.RED + "Usage: /mathematics admin");
            return true;
        }
        if (!p.hasPermission("emporium.admin.mathematics")) {
            p.sendMessage(ChatColor.RED + "You do not have permission");
            return true;
        }
        openMainGui(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Collections.singletonList("admin");
        }
        return Collections.emptyList();
    }

    private void openMainGui(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, mainTitle);
        // Fill with gray panes
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        fm.setDisplayName(fillerName);
        filler.setItemMeta(fm);
        for (int i = 0; i < inv.getSize(); i++)
            inv.setItem(i, filler);

        // Get question types from mathematics config
        File cfgFile = new File(plugin.getDataFolder(), "mathemathics/config.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
        List<String> types = cfg.getStringList("question_types");
        if (types.isEmpty())
            types = Arrays.asList("multiply", "add", "subtract", "divide");

        int[] slots = { 10, 12, 14, 16 };
        for (int i = 0; i < Math.min(slots.length, types.size()); i++) {
            String t = types.get(i);
            ItemStack glass = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
            ItemMeta m = glass.getItemMeta();
            String name = ChatColor.translateAlternateColorCodes('&',
                    typeItemNameFmt.replace("{type}", t.substring(0, 1).toUpperCase() + t.substring(1)));
            m.setDisplayName(name);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.translateAlternateColorCodes('&', typeItemLoreFmt.replace("{type}", t)));
            m.setLore(lore);
            glass.setItemMeta(m);
            inv.setItem(slots[i], glass);
        }

        // Save button in slot 26
        ItemStack save = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        ItemMeta sm = save.getItemMeta();
        sm.setDisplayName(saveAllName);
        sm.setLore(Collections.singletonList(saveAllLore));
        save.setItemMeta(sm);
        inv.setItem(26, save);

        plugin.getServer().getPlayer(p.getUniqueId()).openInventory(inv);
    }

    private void openRewardsEditor(Player p, String type) {
        String title = ChatColor.translateAlternateColorCodes('&', rewardsTitlePrefix.replace("{type}", type));
        RewardsHolder holder = new RewardsHolder(type);
        Inventory inv = Bukkit.createInventory(holder, 54, title);

        // Back (red) glass in bottom-right (slot 53)
        ItemStack back = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta bm = back.getItemMeta();
        bm.setDisplayName(backName);
        bm.setLore(Collections.singletonList(backLore));
        back.setItemMeta(bm);
        inv.setItem(53, back);

        // Load existing rewards file, populate inventory (excluding back slot)
        File rewardsDir = new File(plugin.getDataFolder(), "mathemathics/rewards");
        if (!rewardsDir.exists())
            rewardsDir.mkdirs();
        File f = new File(rewardsDir, type + ".yml");
        if (f.exists()) {
            YamlConfiguration yc = YamlConfiguration.loadConfiguration(f);
            List<?> items = yc.getList("items");
            if (items != null) {
                for (int i = 0; i < Math.min(items.size(), inv.getSize()); i++) {
                    if (i == 53)
                        continue;
                    Object o = items.get(i);
                    if (o instanceof ItemStack)
                        inv.setItem(i, (ItemStack) o);
                }
            }
        }

        p.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) e.getWhoClicked();
        // Use InventoryHolder to detect our custom GUIs reliably
        Inventory topInv = e.getView().getTopInventory();
        org.bukkit.inventory.InventoryHolder holder = topInv.getHolder();
        String strippedMainTitle = ChatColor.stripColor(mainTitle);
        if (holder instanceof RewardsHolder == false
                && ChatColor.stripColor(e.getView().getTitle()).equals(strippedMainTitle)) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot == 26) {
                // Save all: open each rewards editor and save immediately
                // Save current inventories state (for now just notify)
                p.sendMessage(ChatColor.GREEN + "Use each reward editor to save individual rewards.");
                return;
            }
            int[] slots = { 10, 12, 14, 16 };
            File cfgFile = new File(plugin.getDataFolder(), "mathemathics/config.yml");
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
            List<String> types = cfg.getStringList("question_types");
            if (types.isEmpty())
                types = Arrays.asList("multiply", "add", "subtract", "divide");
            for (int i = 0; i < slots.length; i++) {
                if (slot == slots[i] && i < types.size()) {
                    openRewardsEditor(p, types.get(i));
                    return;
                }
            }
        } else if (holder instanceof RewardsHolder) {
            RewardsHolder rh = (RewardsHolder) holder;
            int slot = e.getRawSlot();
            String type = rh.getType();
            // Back button at bottom-right for 54-slot inventory
            if (slot == 53) {
                // Always cancel interactions that would remove or move the back item
                e.setCancelled(true);
                // Ensure cursor is cleared so client does not get the item
                try {
                    e.setCursor(null);
                } catch (Throwable ignored) {
                }
                // Mark to suppress the auto-save that will occur on inventory close
                suppressNextCloseSave.add(p.getUniqueId());
                // Save inventory contents (exclude back slot)
                Inventory inv = e.getView().getTopInventory();
                List<ItemStack> items = new ArrayList<>();
                for (int i = 0; i < inv.getSize(); i++) {
                    if (i == 53) {
                        items.add(null);
                        continue;
                    }
                    items.add(inv.getItem(i));
                }
                File rewardsDir = new File(plugin.getDataFolder(), "mathemathics/rewards");
                if (!rewardsDir.exists())
                    rewardsDir.mkdirs();
                File f = new File(rewardsDir, type + ".yml");
                YamlConfiguration yc = new YamlConfiguration();
                yc.set("items", items);
                try {
                    yc.save(f);
                    p.sendMessage(msgSavedRewards.replace("{type}", type));
                } catch (IOException ex) {
                    p.sendMessage(msgFailedSave.replace("{error}", ex.getMessage()));
                }
                // Re-open main GUI to return (schedule on main thread)
                ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter().runTask(() -> openMainGui(p));
                return;
            }
            // Also block any action that would move/pick the back slot via hotbar swap or
            // move actions
            InventoryAction act = e.getAction();
            if (act == InventoryAction.HOTBAR_SWAP || act == InventoryAction.HOTBAR_MOVE_AND_READD
                    || act == InventoryAction.MOVE_TO_OTHER_INVENTORY
                    || act == InventoryAction.PICKUP_ALL || act == InventoryAction.PICKUP_HALF
                    || act == InventoryAction.PICKUP_ONE
                    || act == InventoryAction.PLACE_ALL || act == InventoryAction.PLACE_ONE
                    || act == InventoryAction.PLACE_SOME) {
                if (e.getRawSlot() == 53 || e.getHotbarButton() == 53) {
                    e.setCancelled(true);
                    return;
                }
            }
            // Prevent non-admins from taking items; admins can edit
            if (!p.hasPermission("emporium.admin.mathematics")) {
                e.setCancelled(true);
                try {
                    e.setCursor(null);
                } catch (Throwable ignored) {
                }
            }
            // Additionally, prevent taking the back glass
            if (slot == 53) {
                e.setCancelled(true);
                try {
                    e.setCursor(null);
                } catch (Throwable ignored) {
                }
            }
        } else {
            // not our GUI — ignore
        }
    }

    @EventHandler
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) e.getWhoClicked();
        String strippedViewTitle = ChatColor.stripColor(e.getView().getTitle());
        String strippedMainTitle = ChatColor.stripColor(mainTitle);
        // Prevent dragging into admin GUIs for non-admins
        if (strippedViewTitle.equals(strippedMainTitle) || strippedViewTitle.startsWith("Rewards - ")) {
            if (!p.hasPermission("emporium.admin.mathematics")) {
                e.setCancelled(true);
                return;
            }
            // Also prevent dragging into the back slot (53)
            for (Integer slot : e.getRawSlots()) {
                if (slot == 53) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onInventoryCreative(InventoryCreativeEvent e) {
        if (!(e.getWhoClicked() instanceof Player))
            return;
        Player p = (Player) e.getWhoClicked();
        String strippedViewTitle = ChatColor.stripColor(e.getView().getTitle());
        if (strippedViewTitle.startsWith("Rewards - ")
                || strippedViewTitle.equalsIgnoreCase(ChatColor.stripColor(mainTitle))) {
            // Prevent creative-mode set/clear on protected slots
            if (e.getRawSlot() == 53) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        // ensure no items leak to players; remove items on close for non-admins
        if (!(e.getPlayer() instanceof Player))
            return;
        Player p = (Player) e.getPlayer();
        String title = e.getView().getTitle();
        if (title.equals(mainTitle) || title
                .startsWith(ChatColor.translateAlternateColorCodes('&', rewardsTitlePrefix.replace("{type}", "")))) {
            // If player closes a rewards editor, auto-save if they have permission
            if (title.startsWith(ChatColor.translateAlternateColorCodes('&', rewardsTitlePrefix.replace("{type}", "")))
                    && p.hasPermission("emporium.admin.mathematics")) {
                // Skip saving if the player triggered a back-click save (to avoid double save)
                if (suppressNextCloseSave.remove(p.getUniqueId())) {
                    // already saved via click; do not save again
                } else {
                    String stripped = ChatColor.stripColor(title);
                    String type = stripped.replace("Rewards - ", "");
                    Inventory inv = e.getView().getTopInventory();
                    List<ItemStack> items = new ArrayList<>();
                    for (int i = 0; i < inv.getSize(); i++) {
                        if (i == 53) {
                            items.add(null);
                            continue;
                        }
                        items.add(inv.getItem(i));
                    }
                    File rewardsDir = new File(plugin.getDataFolder(), "mathemathics/rewards");
                    if (!rewardsDir.exists())
                        rewardsDir.mkdirs();
                    File f = new File(rewardsDir, type + ".yml");
                    YamlConfiguration yc = new YamlConfiguration();
                    yc.set("items", items);
                    try {
                        yc.save(f);
                        p.sendMessage(msgSavedRewards.replace("{type}", type));
                    } catch (IOException ex) {
                        p.sendMessage(msgFailedSave.replace("{error}", ex.getMessage()));
                    }
                }
            }
            // If the player is not an admin, clear inventory to prevent item leaks
            if (!p.hasPermission("emporium.admin.mathematics")) {
                Inventory top = e.getView().getTopInventory();
                top.clear();
            }
        }
    }
}
