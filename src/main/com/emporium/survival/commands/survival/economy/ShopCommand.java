package com.emporium.survival.commands.survival.economy;

import com.emporium.survival.EmporiumSurvival;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.*;

public class ShopCommand implements CommandExecutor, Listener {

    private final EmporiumSurvival plugin;
    private final Map<String, FileConfiguration> categoryConfigs = new HashMap<>();
    private FileConfiguration mainConfig;

    private final Map<Integer, String> mainMenuSlots = new HashMap<>();
    private final Map<UUID, BuyingSession> buyingSessions = new HashMap<>();

    public ShopCommand(EmporiumSurvival plugin) {
        this.plugin = plugin;
        loadConfigs();
    }

    public void reload() {
        loadConfigs();
    }

    private void loadConfigs() {
        File mainFile = new File(plugin.getDataFolder(), "economy/shop/config.yml");
        if (!mainFile.exists())
            plugin.saveResource("economy/shop/config.yml", false);
        mainConfig = YamlConfiguration.loadConfiguration(mainFile);

        File categoryFolder = new File(plugin.getDataFolder(), "economy/shop/categories");
        if (!categoryFolder.exists()) {
            categoryFolder.mkdirs();
        }

        categoryConfigs.clear();
        mainMenuSlots.clear();

        File[] files = categoryFolder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File file : files) {
                categoryConfigs.put(file.getName(), YamlConfiguration.loadConfiguration(file));
            }
        }

        if (mainConfig.contains("categories")) {
            for (String key : mainConfig.getConfigurationSection("categories").getKeys(false)) {
                int slot = mainConfig.getInt("categories." + key + ".slot");
                String fileName = mainConfig.getString("categories." + key + ".file");
                mainMenuSlots.put(slot, fileName);
            }
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (sender.hasPermission("emporium.admin")) {
                loadConfigs();
                sender.sendMessage(ChatColor.GREEN + "Shop configuration reloaded.");
                return true;
            }
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use the shop.");
            return true;
        }

        openMainMenu(player);
        return true;
    }

    // --- GUIS ---

    private void openMainMenu(Player player) {
        buyingSessions.remove(player.getUniqueId());
        String title = color(mainConfig.getString("gui-title", "&8ѕʜᴏᴘ"));
        Inventory gui = Bukkit.createInventory(null, 27, title);

        if (mainConfig.contains("categories")) {
            ConfigurationSection cats = mainConfig.getConfigurationSection("categories");
            for (String key : cats.getKeys(false)) {
                int slot = cats.getInt(key + ".slot");
                ItemStack item = createConfigItem(cats.getConfigurationSection(key));
                gui.setItem(slot, item);
            }
        }
        player.openInventory(gui);
    }

    private void openCategory(Player player, String fileName) {
        buyingSessions.remove(player.getUniqueId());
        FileConfiguration config = categoryConfigs.get(fileName);
        if (config == null) {
            player.sendMessage(ChatColor.RED + "Category file not found: " + fileName);
            return;
        }

        String title = color(config.getString("gui-title", "&8ѕʜᴏᴘ"));
        Inventory gui = Bukkit.createInventory(null, 27, title);

        if (config.contains("items")) {
            ConfigurationSection items = config.getConfigurationSection("items");
            for (String key : items.getKeys(false)) {
                int slot = items.getInt(key + ".slot");

                String matName = items.getString(key + ".material", "STONE");
                Material mat = Material.getMaterial(matName.toUpperCase());
                if (mat == null)
                    mat = Material.STONE;
                double price = items.getDouble(key + ".price", 0.0);
                int amount = items.getInt(key + ".amount", 1);

                ItemStack item = new ItemStack(mat, amount);
                ItemMeta meta = item.getItemMeta();

                List<String> lore = new ArrayList<>();
                String priceStr = String.format("%,.0f", price);
                lore.add(color("&fBuy price: &a$" + priceStr));
                meta.setLore(lore);

                item.setItemMeta(meta);
                gui.setItem(slot, item);
            }
        }

        ItemStack back = createGuiItem(Material.RED_STAINED_GLASS_PANE, "&cʙᴀᴄᴋ", "&fClick to return");
        gui.setItem(18, back);

        player.openInventory(gui);
    }

    private void openBuyingMenu(Player player, BuyingSession session) {
        // Pre-Check
        int space = getSpaceFor(player.getInventory(), session.baseItem);
        if (space <= 0) {
            sendInventoryFull(player);
            return;
        }

        String rawName = formatName(session.baseItem).toUpperCase();
        String fancyName = toSmallCaps(rawName);
        String title = color("&8ʙᴜʏɪɴɢ " + fancyName);
        if (title.length() > 32)
            title = title.substring(0, 32);

        Inventory gui = Bukkit.createInventory(null, 27, title);

        int maxStack = session.baseItem.getMaxStackSize();

        // Display Item
        ItemStack displayItem = session.baseItem.clone();
        displayItem.setAmount(Math.min(session.quantity, maxStack));
        ItemMeta meta = displayItem.getItemMeta();

        double total = session.unitPrice * session.quantity;
        String totalStr = String.format("%,.0f", total);

        List<String> lore = new ArrayList<>();
        lore.add(color("&fBuy price: &a$" + totalStr));

        meta.setLore(lore);
        displayItem.setItemMeta(meta);
        gui.setItem(13, displayItem);

        // Buttons
        gui.setItem(21, createGuiItem(Material.RED_STAINED_GLASS_PANE, "&4ᴄᴀɴᴄᴇʟ", "&fClick to cancel"));
        gui.setItem(23, createGuiItem(Material.LIME_STAINED_GLASS_PANE, "&aᴄᴏɴꜰɪʀᴍ", "&fClick to buy"));

        // Increments
        List<Integer> values = session.incrementValues;
        int[] addSlots = { 15, 16, 17 };
        int[] remSlots = { 11, 10, 9 };

        for (int i = 0; i < values.size(); i++) {
            if (i >= addSlots.length)
                break;
            int val = values.get(i);

            // Add Button
            if (session.quantity < maxStack) {
                gui.setItem(addSlots[i], createGuiItem(Material.LIME_STAINED_GLASS_PANE, "&aAdd " + val, ""));
            }

            // Remove Button Logic (FIXED)
            // 1. Can we remove 'val' and still have at least 1 left? (e.g. 11 - 10 = 1)
            boolean canRemoveNormal = (session.quantity - val >= 1);

            // 2. Are we maxed out and want to reset to 1? (e.g. 64 - 64, reset)
            // CRITICAL FIX: Added 'maxStack > 1' to prevent this triggering for Shulker
            // Boxes (Stack Size 1)
            boolean canRemoveReset = (session.quantity == maxStack && val == maxStack && maxStack > 1);

            if (canRemoveNormal || canRemoveReset) {
                gui.setItem(remSlots[i], createGuiItem(Material.RED_STAINED_GLASS_PANE, "&cRemove " + val, ""));
            }
        }

        player.openInventory(gui);
    }

    // --- EVENTS ---

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        String title = event.getView().getTitle();
        if (title.equals(color(mainConfig.getString("gui-title", "&8ѕʜᴏᴘ"))) ||
                title.startsWith(color("&8ѕʜᴏᴘ - ")) ||
                title.startsWith(color("&8ʙᴜʏɪɴɢ"))) {

            int topSize = event.getView().getTopInventory().getSize();
            for (int slot : event.getRawSlots()) {
                if (slot < topSize) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        Player player = (Player) event.getWhoClicked();
        Inventory clickedInv = event.getClickedInventory();
        Inventory topInv = event.getView().getTopInventory();

        if (clickedInv == null)
            return;

        boolean isShop = title.equals(color(mainConfig.getString("gui-title", "&8ѕʜᴏᴘ"))) ||
                title.startsWith(color("&8ѕʜᴏᴘ - ")) ||
                title.startsWith(color("&8ʙᴜʏɪɴɢ"));

        if (!isShop)
            return;

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        if (!clickedInv.equals(topInv)) {
            if (event.isShiftClick()) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);

        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR)
            return;

        if (event.getCurrentItem().getType() != Material.BLACK_STAINED_GLASS_PANE) {
            playSound(player, Sound.BLOCK_TRIPWIRE_CLICK_ON);
        }

        int slot = event.getSlot();

        // --- SHOP BUTTON LOGIC ---

        if (title.equals(color(mainConfig.getString("gui-title", "&8ѕʜᴏᴘ")))) {
            if (mainMenuSlots.containsKey(slot)) {
                openCategory(player, mainMenuSlots.get(slot));
            }
            return;
        }

        if (title.startsWith(color("&8ѕʜᴏᴘ - "))) {
            if (slot == 18 && event.getCurrentItem().getType() == Material.RED_STAINED_GLASS_PANE) {
                openMainMenu(player);
                return;
            }

            BuyingSession session = findSessionFromClick(player, title, slot);
            if (session != null) {
                if (getSpaceFor(player.getInventory(), session.baseItem) <= 0) {
                    sendInventoryFull(player);
                    return;
                }
                buyingSessions.put(player.getUniqueId(), session);
                openBuyingMenu(player, session);
            }
            return;
        }

        if (buyingSessions.containsKey(player.getUniqueId()) && title.startsWith(color("&8ʙᴜʏɪɴɢ"))) {
            BuyingSession session = buyingSessions.get(player.getUniqueId());
            int maxStack = session.baseItem.getMaxStackSize();

            if (slot == 21) {
                openCategory(player, session.categoryFileName);
                return;
            }

            if (slot == 23) {
                processPurchase(player, session);
                return;
            }

            List<Integer> values = session.incrementValues;
            int[] addSlots = { 15, 16, 17 };
            int[] remSlots = { 11, 10, 9 };

            for (int i = 0; i < addSlots.length; i++) {
                if (slot == addSlots[i] && i < values.size()) {
                    int val = values.get(i);
                    if (session.quantity < maxStack) {
                        session.quantity = Math.min(session.quantity + val, maxStack);
                        openBuyingMenu(player, session);
                    }
                    return;
                }
            }

            for (int i = 0; i < remSlots.length; i++) {
                if (slot == remSlots[i] && i < values.size()) {
                    int val = values.get(i);
                    // Remove Normal
                    if (session.quantity - val >= 1) {
                        session.quantity -= val;
                        openBuyingMenu(player, session);
                    }
                    // Remove Reset (Max -> 1)
                    else if (session.quantity == maxStack && val == maxStack && maxStack > 1) {
                        session.quantity = 1; // Reset to 1
                        openBuyingMenu(player, session);
                    }
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
    }

    // --- LOGIC ---

    private void processPurchase(Player player, BuyingSession session) {
        int spaceAvailable = getSpaceFor(player.getInventory(), session.baseItem);

        if (spaceAvailable <= 0) {
            sendInventoryFull(player);
            return;
        }

        int buyAmount = Math.min(session.quantity, spaceAvailable);

        Economy econ = plugin.getServer().getServicesManager().getRegistration(Economy.class).getProvider();
        double totalCost = session.unitPrice * buyAmount;

        if (!econ.has(player, totalCost)) {
            player.sendMessage(ChatColor.RED + "You do not have enough money!");
            playSound(player, Sound.ENTITY_VILLAGER_NO);
            return;
        }

        econ.withdrawPlayer(player, totalCost);

        ItemStack toGive = session.baseItem.clone();
        toGive.setAmount(buyAmount);

        player.getInventory().addItem(toGive);

        playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP);

        // Track spending
        com.emporium.survival.manager.PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (pd != null) {
            pd.addShopSpent(totalCost);
            plugin.getPlayerDataManager().savePlayer(player.getUniqueId());
        }
    }

    private void sendInventoryFull(Player player) {
        String msg = color("&cYour inventory is full!");
        player.sendMessage(msg);
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(msg));
        playSound(player, Sound.ENTITY_VILLAGER_NO);
    }

    private int getSpaceFor(Inventory inv, ItemStack item) {
        int space = 0;
        int maxStack = item.getMaxStackSize();

        for (ItemStack i : inv.getStorageContents()) {
            if (i == null || i.getType() == Material.AIR) {
                space += maxStack;
            } else if (i.isSimilar(item)) {
                space += (maxStack - i.getAmount());
            }
        }
        return space;
    }

    private BuyingSession findSessionFromClick(Player player, String guiTitle, int clickedSlot) {
        for (Map.Entry<String, FileConfiguration> entry : categoryConfigs.entrySet()) {
            String cfgTitle = color(entry.getValue().getString("gui-title"));
            if (guiTitle.equals(cfgTitle)) {
                ConfigurationSection items = entry.getValue().getConfigurationSection("items");
                if (items == null)
                    return null;

                for (String key : items.getKeys(false)) {
                    int slot = items.getInt(key + ".slot");
                    if (slot == clickedSlot) {
                        String matName = items.getString(key + ".material", "STONE");
                        Material mat = Material.getMaterial(matName.toUpperCase());
                        if (mat == null)
                            mat = Material.STONE;

                        ItemStack base = new ItemStack(mat);
                        double price = items.getDouble(key + ".price");
                        List<Integer> values = items.getIntegerList(key + ".values");
                        if (values.isEmpty())
                            values = Arrays.asList(1, 10, 64);

                        return new BuyingSession(base, price, entry.getKey(), values);
                    }
                }
            }
        }
        return null;
    }

    private ItemStack createConfigItem(ConfigurationSection section) {
        String matName = section.getString("material", "STONE");
        Material mat = Material.getMaterial(matName.toUpperCase());
        if (mat == null)
            mat = Material.STONE;
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        if (section.contains("name"))
            meta.setDisplayName(color(section.getString("name")));
        if (section.contains("lore")) {
            List<String> lore = new ArrayList<>();
            for (String s : section.getStringList("lore"))
                lore.add(color(s));
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createGuiItem(Material mat, String name, String loreLine) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        if (!loreLine.isEmpty())
            meta.setLore(Collections.singletonList(color(loreLine)));
        item.setItemMeta(meta);
        return item;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void playSound(Player p, Sound s) {
        try {
            p.playSound(p.getLocation(), s, 1f, 1f);
        } catch (Exception ignored) {
        }
    }

    private String formatName(ItemStack item) {
        return item.getType().name().toLowerCase().replace("_", " ");
    }

    private String toSmallCaps(String input) {
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            switch (c) {
                case 'A' -> sb.append("ᴀ");
                case 'B' -> sb.append("ʙ");
                case 'C' -> sb.append("ᴄ");
                case 'D' -> sb.append("ᴅ");
                case 'E' -> sb.append("ᴇ");
                case 'F' -> sb.append("ꜰ");
                case 'G' -> sb.append("ɢ");
                case 'H' -> sb.append("ʜ");
                case 'I' -> sb.append("ɪ");
                case 'J' -> sb.append("ᴊ");
                case 'K' -> sb.append("ᴋ");
                case 'L' -> sb.append("ʟ");
                case 'M' -> sb.append("ᴍ");
                case 'N' -> sb.append("ɴ");
                case 'O' -> sb.append("ᴏ");
                case 'P' -> sb.append("ᴘ");
                case 'Q' -> sb.append("ǫ");
                case 'R' -> sb.append("ʀ");
                case 'S' -> sb.append("ѕ");
                case 'T' -> sb.append("ᴛ");
                case 'U' -> sb.append("ᴜ");
                case 'V' -> sb.append("ᴠ");
                case 'W' -> sb.append("ᴡ");
                case 'X' -> sb.append("x");
                case 'Y' -> sb.append("ʏ");
                case 'Z' -> sb.append("ᴢ");
                case ' ' -> sb.append(" ");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static class BuyingSession {
        ItemStack baseItem;
        double unitPrice;
        int quantity;
        String categoryFileName;
        List<Integer> incrementValues;

        public BuyingSession(ItemStack baseItem, double unitPrice, String categoryFileName,
                List<Integer> incrementValues) {
            this.baseItem = baseItem;
            this.unitPrice = unitPrice;
            this.categoryFileName = categoryFileName;
            this.incrementValues = incrementValues;
            this.quantity = 1;
        }
    }
}