package com.spawners.smartspawner;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

public class SmartSpawnerPlugin implements Listener, CommandExecutor, TabCompleter {

    public static class SmartSpawnerHolder implements InventoryHolder {
        private final String locationKey;
        private final int page;

        public SmartSpawnerHolder(String locationKey, int page) {
            this.locationKey = locationKey;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public String getLocationKey() {
            return locationKey;
        }

        public int getPage() {
            return page;
        }
    }

    public static class SellConfirmationHolder implements InventoryHolder {
        private final String locationKey;
        private final int page;
        private final Map<Material, Integer> lootToSell;
        private final double totalPrice;

        public SellConfirmationHolder(String locationKey, int page, Map<Material, Integer> lootToSell,
                double totalPrice) {
            this.locationKey = locationKey;
            this.page = page;
            this.lootToSell = lootToSell;
            this.totalPrice = totalPrice;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public String getLocationKey() {
            return locationKey;
        }

        public int getPage() {
            return page;
        }

        public Map<Material, Integer> getLootToSell() {
            return lootToSell;
        }

        public double getTotalPrice() {
            return totalPrice;
        }
    }

    private final Map<String, Long> spawnerData = new HashMap<>(); // Kept if used elsewhere, otherwise candidate for
                                                                   // removal

    // Optimized Cache: WorldUUID -> PackedBlockPos -> Boolean (Is Smart Spawner)
    private final java.util.Map<java.util.UUID, java.util.Set<Long>> smartSpawnerCache = new java.util.concurrent.ConcurrentHashMap<>();

    private final JavaPlugin plugin;
    private final NamespacedKey spawnerKey;
    private final NamespacedKey spawnerTypeKey;
    private final NamespacedKey stackKey;
    private final NamespacedKey timerKey;
    private YamlConfiguration guiConfig;
    private final Map<EntityType, YamlConfiguration> entityConfigCache = new EnumMap<>(EntityType.class);
    private final Map<Material, Double> sellPrices = new HashMap<>();

    // 28800 = 10 pages worth of items
    private static final int MAX_CAPACITY = 28800;
    private static final int SLOTS_PER_PAGE = 45;

    public SmartSpawnerPlugin(JavaPlugin plugin) {
        this.plugin = plugin;
        this.spawnerKey = new NamespacedKey(plugin, "smart_spawner");
        this.spawnerTypeKey = new NamespacedKey(plugin, "smart_spawner_type");
        this.stackKey = new NamespacedKey(plugin, "smart_spawner_stack");
        this.timerKey = new NamespacedKey(plugin, "smart_spawner_timer");

        loadMainConfig();
        loadSellPrices();

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (plugin.getCommand("spawner") != null) {
            plugin.getCommand("spawner").setExecutor(this);
            plugin.getCommand("spawner").setTabCompleter(this);
        }
    }

    private void loadMainConfig() {
        File file = new File(plugin.getDataFolder(), "spawners/config.yml");
        if (file.exists()) {
            this.guiConfig = YamlConfiguration.loadConfiguration(file);
        } else {
            YamlConfiguration tmp = new YamlConfiguration();
            try {
                InputStream in = plugin.getResource("spawners/config.yml");
                if (in != null)
                    tmp = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
            }
            this.guiConfig = tmp;
        }
    }

    private String getMessage(String key) {
        String msg = guiConfig.getString("messages." + key);
        if (msg == null)
            return "";
        return ChatColor.translateAlternateColorCodes('&', msg);
    }

    private void loadSellPrices() {
        sellPrices.clear();
        try {
            File f = new File(plugin.getDataFolder(), "economy/sell/sell.yml");
            if (!f.exists()) {
                try {
                    plugin.saveResource("economy/sell/sell.yml", false);
                } catch (Throwable ignored) {
                }
            }
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            if (cfg.contains("TYPE")) {
                org.bukkit.configuration.ConfigurationSection typeSection = cfg.getConfigurationSection("TYPE");
                if (typeSection != null) {
                    for (String category : typeSection.getKeys(false)) {
                        org.bukkit.configuration.ConfigurationSection catSection = typeSection
                                .getConfigurationSection(category);
                        if (catSection != null) {
                            for (String key : catSection.getKeys(false)) {
                                try {
                                    String matName = key;
                                    Material m = Material.valueOf(matName);
                                    double price = catSection.getDouble(key, 0.0);
                                    if (price > 0.0)
                                        sellPrices.put(m, price);
                                } catch (IllegalArgumentException ignored) {
                                }
                            }
                        }
                    }
                }
            } else if (cfg.contains("prices")) {
                try {
                    List<?> list = cfg.getMapList("prices");
                    for (Object o : list) {
                        if (!(o instanceof Map))
                            continue;
                        Map<?, ?> entry = (Map<?, ?>) o;
                        Object itemObj = entry.get("item");
                        Object worthObj = entry.get("worth");
                        if (itemObj == null || worthObj == null)
                            continue;
                        String itemName = itemObj.toString().toUpperCase();
                        try {
                            Material m = Material.valueOf(itemName);
                            double price = Double.parseDouble(worthObj.toString());
                            if (price > 0.0)
                                sellPrices.put(m, price);
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load economy/sell/sell.yml: " + t.getMessage());
        }
    }

    private boolean isSellable(Material m) {
        return sellPrices.containsKey(m);
    }

    private double getSellPrice(Material m) {
        return sellPrices.getOrDefault(m, 0.0);
    }

    // Reload spawner configuration
    public void reload() {
        loadMainConfig();
        loadSellPrices();
        plugin.getLogger().info("Spawner config reloaded!");
    }

    // --- [COMMANDS] ---
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("spawner"))
            return false;
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /spawner give <player> <spawner> <amount>");
            return true;
        }

        if (args[0].equalsIgnoreCase("give")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + "Usage: /spawner give <player> <spawner> <amount>");
                return true;
            }

            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            EntityType type;
            try {
                type = EntityType.valueOf(args[2].toUpperCase(Locale.ROOT).replace(" ", "_"));
            } catch (Exception e) {
                sender.sendMessage(ChatColor.RED + "Invalid entity type.");
                return true;
            }

            int amount;
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(ChatColor.RED + "Invalid amount.");
                return true;
            }

            target.getInventory().addItem(createSpawnerItem(type, amount));

            String prettyName = formatName(type);
            String msg = getMessage("command-give")
                    .replace("{amount}", String.valueOf(amount))
                    .replace("{type}", prettyName)
                    .replace("{target}", target.getName());

            sender.sendMessage(msg);

            if (sender instanceof Player) {
                ((Player) sender).spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(msg));
                ((Player) sender).playSound(((Player) sender).getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
            }

            return true;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();
        if (!command.getName().equalsIgnoreCase("spawner"))
            return suggestions;

        if (args.length == 1) {
            suggestions.add("give");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers())
                suggestions.add(p.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            // REMOVED ENDER_DRAGON
            String[] types = { "ZOMBIE", "SKELETON", "BLAZE", "IRON_GOLEM", "ZOMBIFIED_PIGLIN", "PIG", "COW", "CREEPER",
                    "SPIDER" };
            for (String t : types) {
                if (t.toLowerCase().startsWith(args[2].toLowerCase()))
                    suggestions.add(t);
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
            suggestions.add("1");
            suggestions.add("64");
        }
        return suggestions;
    }

    // --- [PREVENT PHYSICAL SPAWNS] ---
    // --- [PREVENT PHYSICAL SPAWNS] ---
    @EventHandler
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        if (event.getSpawner() == null)
            return;

        // 1. Fast Cache Check
        Block block = event.getSpawner().getBlock();
        long key = getPackedBlockKey(block);
        java.util.UUID worldId = block.getWorld().getUID();

        java.util.Set<Long> worldCache = smartSpawnerCache.get(worldId);
        if (worldCache != null && worldCache.contains(key)) {
            event.setCancelled(true);
            return;
        }

        // 2. Slow PDC Check (Lazy Load)
        if (event.getSpawner().getPersistentDataContainer().has(spawnerKey, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            // Add to cache for next time
            smartSpawnerCache.computeIfAbsent(worldId, k -> java.util.Collections.synchronizedSet(new HashSet<>()))
                    .add(key);
        }
    }

    // --- [BLOCK PLACE] ---
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.SPAWNER)
            return;
        ItemStack item = event.getItemInHand();
        if (item == null || !item.hasItemMeta())
            return;
        ItemMeta meta = item.getItemMeta();

        if (!meta.getPersistentDataContainer().has(spawnerKey, PersistentDataType.BYTE))
            return;

        Block placed = event.getBlockPlaced();
        if (placed.getState() instanceof CreatureSpawner) {
            CreatureSpawner cs = (CreatureSpawner) placed.getState();
            cs.getPersistentDataContainer().set(spawnerKey, PersistentDataType.BYTE, (byte) 1);
            if (meta.getPersistentDataContainer().has(spawnerTypeKey, PersistentDataType.STRING)) {
                String typeName = meta.getPersistentDataContainer().get(spawnerTypeKey, PersistentDataType.STRING);
                try {
                    EntityType type = EntityType.valueOf(typeName);
                    cs.setSpawnedType(type);
                } catch (IllegalArgumentException ignored) {
                }
            }
            cs.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, 1);
            cs.getPersistentDataContainer().set(timerKey, PersistentDataType.LONG, System.currentTimeMillis());

            cs.update();

            // Add to cache
            smartSpawnerCache
                    .computeIfAbsent(placed.getWorld().getUID(),
                            k -> java.util.Collections.synchronizedSet(new HashSet<>()))
                    .add(getPackedBlockKey(placed));

            placed.getWorld().playSound(placed.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 1.0f, 1.0f);
            placed.getWorld().spawnParticle(Particle.ENCHANT, placed.getLocation().add(0.5, 0.5, 0.5), 30, 0.4,
                    0.4, 0.4);
        }
    }

    // --- [BLOCK BREAK] ---
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.SPAWNER)
            return;
        if (!(block.getState() instanceof CreatureSpawner))
            return;

        CreatureSpawner cs = (CreatureSpawner) block.getState();
        if (!cs.getPersistentDataContainer().has(spawnerKey, PersistentDataType.BYTE))
            return;

        Player player = event.getPlayer();

        // Check silk touch requirement
        if (guiConfig.getBoolean("silk-touch-required.enabled", true)) {
            ItemStack tool = player.getInventory().getItemInMainHand();
            boolean hasSilkTouch = false;

            if (tool != null && tool.hasItemMeta()) {
                ItemMeta meta = tool.getItemMeta();
                if (meta != null && meta.hasEnchant(org.bukkit.enchantments.Enchantment.SILK_TOUCH)) {
                    hasSilkTouch = true;
                }
            }

            if (!hasSilkTouch) {
                event.setCancelled(true);
                String message = guiConfig.getString("silk-touch-required.message",
                        "&cYou cannot break spawners without a silk touch!");
                message = ChatColor.translateAlternateColorCodes('&', message);

                // Send to chat
                player.sendMessage(message);

                // Send to actionbar
                player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(message));

                // Play sound
                try {
                    String soundName = guiConfig.getString("silk-touch-required.sound", "ENTITY_VILLAGER_NO");
                    Sound sound = Sound.valueOf(soundName);
                    player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
                } catch (IllegalArgumentException e) {
                    // Fallback to villager no if sound name is invalid
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                }

                return;
            }
        }

        EntityType type = cs.getSpawnedType();
        int currentStack = cs.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);

        event.setDropItems(false);
        event.setExpToDrop(0);

        ItemStack itemToGive;
        boolean breakingAll = player.isSneaking();
        int amountToGive = breakingAll ? currentStack : 1;

        itemToGive = createSpawnerItem(type, amountToGive);

        if (!hasSpace(player, itemToGive)) {
            event.setCancelled(true);
            player.sendMessage(getMessage("inventory-full"));
            return;
        }

        if (breakingAll) {
            player.getInventory().addItem(itemToGive);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);

            // Remove from cache if totally broken
            java.util.Set<Long> worldCache = smartSpawnerCache.get(block.getWorld().getUID());
            if (worldCache != null) {
                worldCache.remove(getPackedBlockKey(block));
            }

            return;
        } else {
            int newStack = currentStack - 1;

            if (newStack > 0) {
                event.setCancelled(true);
                cs.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, newStack);
                cs.update();

                player.getInventory().addItem(itemToGive);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
                block.getWorld().spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5), 20, 0.2, 0.2,
                        0.2, block.getBlockData());
            } else {
                player.getInventory().addItem(itemToGive);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);

                // Remove from cache
                java.util.Set<Long> worldCache = smartSpawnerCache.get(block.getWorld().getUID());
                if (worldCache != null) {
                    worldCache.remove(getPackedBlockKey(block));
                }
            }
        }
    }

    // Helper: Pack X, Y, Z into a long for efficient caching
    private long getPackedBlockKey(Block block) {
        return ((long) (block.getX() & 0x3FFFFFF) << 38) | ((long) (block.getY() & 0xFFF) << 26)
                | (block.getZ() & 0x3FFFFFF);
    }

    private boolean hasSpace(Player player, ItemStack item) {
        int freeSpace = 0;
        for (ItemStack i : player.getInventory().getStorageContents()) {
            if (i == null || i.getType() == Material.AIR) {
                freeSpace += item.getMaxStackSize();
            } else if (i.isSimilar(item)) {
                freeSpace += (item.getMaxStackSize() - i.getAmount());
            }
        }
        return freeSpace >= item.getAmount();
    }

    // --- [INTERACT] ---
    @EventHandler
    public void onSpawnerClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK)
            return;
        if (event.getHand() != EquipmentSlot.HAND)
            return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.SPAWNER)
            return;

        if (block.getState() instanceof CreatureSpawner) {
            CreatureSpawner cs = (CreatureSpawner) block.getState();
            if (!cs.getPersistentDataContainer().has(spawnerKey, PersistentDataType.BYTE))
                return;

            event.setCancelled(true);

            ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
            if (isSmartSpawnerItem(hand)) {
                EntityType handType = getSpawnerType(hand);
                EntityType blockType = cs.getSpawnedType();

                if (handType != null && handType == blockType) {
                    handleStacking(event.getPlayer(), cs, hand);
                    return;
                }
            }

            openSmartSpawnerMenu(event.getPlayer(), block, 0);
        }
    }

    private void handleStacking(Player player, CreatureSpawner cs, ItemStack hand) {
        int currentStack = cs.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);
        int amountToAdd = 0;

        if (player.isSneaking()) {
            amountToAdd = hand.getAmount();
            player.getInventory().setItemInMainHand(null);
        } else {
            amountToAdd = 1;
            hand.setAmount(hand.getAmount() - 1);
        }

        int newStack = currentStack + amountToAdd;
        cs.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, newStack);

        cs.update();

        player.playSound(cs.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.5f);
    }

    // --- [MENU OPEN LOGIC] ---
    private void openSmartSpawnerMenu(Player player, Block block, int page) {
        String locKey = serializeLoc(block);
        CreatureSpawner cs = (CreatureSpawner) block.getState();
        EntityType spawned = cs.getSpawnedType();
        int stackCount = cs.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);

        YamlConfiguration entCfg = loadEntityConfig(spawned);

        int secondsPerGen = 5;
        double avgItemsPerGen = 1.0;
        String guiTitle = ChatColor.DARK_GRAY + "" + stackCount + " " + (spawned != null ? spawned.name() : "SPAWNER");
        List<Material> lootMaterials = new ArrayList<>();

        if (entCfg != null) {
            String customTitle = entCfg.getString("GUI-TITLE");
            if (customTitle != null)
                guiTitle = ChatColor.translateAlternateColorCodes('&',
                        customTitle.replace("{total}", String.valueOf(stackCount)));

            secondsPerGen = entCfg.getInt("LOOT-TIMER", 5);
            List<Integer> amounts = entCfg.getIntegerList("LOOT-AMOUNT");
            if (amounts != null && !amounts.isEmpty()) {
                if (amounts.size() >= 2)
                    avgItemsPerGen = (amounts.get(0) + amounts.get(1)) / 2.0;
                else
                    avgItemsPerGen = amounts.get(0);
            }

            List<String> matNames = entCfg.getStringList("LOOT-ITEMS");
            if (matNames != null && !matNames.isEmpty()) {
                for (String name : matNames) {
                    Material m = Material.matchMaterial(name);
                    if (m != null)
                        lootMaterials.add(m);
                }
            } else {
                String single = entCfg.getString("LOOT-ITEM");
                if (single != null) {
                    Material m = Material.matchMaterial(single);
                    if (m != null)
                        lootMaterials.add(m);
                }
            }
        }

        if (lootMaterials.isEmpty())
            lootMaterials.add(getLootMaterial(spawned));

        long lastCheck = cs.getPersistentDataContainer().getOrDefault(timerKey, PersistentDataType.LONG,
                System.currentTimeMillis());
        long now = System.currentTimeMillis();
        long diff = now - lastCheck;
        long millisPerGen = secondsPerGen * 1000L;

        double intervals = (double) diff / (double) millisPerGen;
        int totalItemsGenerated = (int) (intervals * avgItemsPerGen * stackCount);
        if (totalItemsGenerated > MAX_CAPACITY)
            totalItemsGenerated = MAX_CAPACITY;

        Inventory inv = Bukkit.createInventory(new SmartSpawnerHolder(locKey, page), 54, guiTitle);

        int maxItemsPerPage = SLOTS_PER_PAGE * 64;
        int itemsToSkip = page * maxItemsPerPage;

        int itemsForThisPage = Math.max(0, Math.min(maxItemsPerPage, totalItemsGenerated - itemsToSkip));

        if (itemsForThisPage > 0) {
            int typesCount = lootMaterials.size();
            int amountPerType = itemsForThisPage / typesCount;
            int remainder = itemsForThisPage % typesCount;

            Deque<ItemStack> itemsToFill = new ArrayDeque<>();

            for (int i = 0; i < typesCount; i++) {
                int amountForThisType = amountPerType + (i < remainder ? 1 : 0);
                if (amountForThisType > 0) {
                    ItemStack stack = new ItemStack(lootMaterials.get(i));
                    while (amountForThisType > 0) {
                        int s = Math.min(amountForThisType, 64);
                        ItemStack clone = stack.clone();
                        clone.setAmount(s);
                        itemsToFill.add(clone);
                        amountForThisType -= s;
                    }
                }
            }
            for (int i = 0; i < 45; i++) {
                if (itemsToFill.isEmpty())
                    break;
                inv.setItem(i, itemsToFill.poll());
            }
        }

        ConfigurationSection slots = guiConfig.getConfigurationSection("slots");
        if (slots != null) {
            for (String slotKey : slots.getKeys(false)) {
                try {
                    int slotIndex = Integer.parseInt(slotKey);

                    if (slotIndex == 45 && page == 0)
                        continue;
                    if (slotIndex == 53) {
                        if (totalItemsGenerated <= (itemsToSkip + maxItemsPerPage))
                            continue;
                    }

                    String matName = slots.getString(slotKey + ".material", "STONE");
                    Material mat = Material.matchMaterial(matName);
                    if (mat == null)
                        mat = Material.STONE;

                    String name = slots.getString(slotKey + ".name", "Button");
                    List<String> lore = slots.getStringList(slotKey + ".lore");

                    name = name.replace("{total}", String.valueOf(stackCount));
                    if (entCfg != null) {
                        String t = entCfg.getString("GUI-TITLE");
                        if (t != null)
                            name = name.replace("{entity-config-GUI-TITLE}", t.replace("{total}", "").trim());
                    }

                    int percent = (int) (((double) totalItemsGenerated / (double) MAX_CAPACITY) * 100);
                    if (percent > 100)
                        percent = 100;

                    String joinedDropNames = lootMaterials.stream().map(this::toReadable)
                            .collect(Collectors.joining(", "));

                    List<String> finalLore = new ArrayList<>();
                    for (String line : lore) {
                        line = line.replace("{total-drops}", String.valueOf(totalItemsGenerated))
                                .replace("{drop-name}", joinedDropNames)
                                .replace("{percent}", percent + "%");
                        finalLore.add(line);
                    }
                    inv.setItem(slotIndex, createGuiItem(mat, name, finalLore.toArray(new String[0])));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        player.openInventory(inv);
    }

    // --- [PROTECTION + NAVIGATION] ---
    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SmartSpawnerHolder))
            return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player))
            return;
        Player player = (Player) event.getWhoClicked();
        Inventory clickedInv = event.getClickedInventory();
        Inventory topInv = event.getView().getTopInventory();
        int rawSlot = event.getRawSlot();

        SmartSpawnerHolder holder = (SmartSpawnerHolder) topInv.getHolder();
        String locKey = holder.getLocationKey();
        int currentPage = holder.getPage();

        if (clickedInv == topInv && rawSlot >= 45) {
            ConfigurationSection slots = guiConfig.getConfigurationSection("slots");
            if (slots != null && slots.contains(String.valueOf(rawSlot))) {
                ItemStack clicked = event.getCurrentItem();
                if (clicked != null) {
                    // PREV
                    if (rawSlot == 45 && currentPage > 0) {
                        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
                        saveSpawnerState(topInv, locKey, currentPage);
                        openSmartSpawnerMenu(player, getBlockFromKey(locKey), currentPage - 1);
                        return;
                    }
                    // NEXT
                    if (rawSlot == 53) {
                        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
                        saveSpawnerState(topInv, locKey, currentPage);
                        openSmartSpawnerMenu(player, getBlockFromKey(locKey), currentPage + 1);
                        return;
                    }

                    if (clicked.getType() != Material.DISPENSER && clicked.getType() != Material.PAPER
                            && clicked.getType() != Material.GOLD_INGOT) {
                        player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
                    }

                    if (clicked.getType() == Material.DISPENSER) {
                        handleDropLoot(player, topInv, locKey, currentPage);
                    } else if (clicked.getType() == Material.GOLD_INGOT) {
                        openSellConfirmationGUI(player, topInv, locKey, currentPage);
                    }
                }
            }
            return;
        }

        if (clickedInv == topInv && rawSlot < 45) {
            if (event.getAction() == InventoryAction.PICKUP_ALL ||
                    event.getAction() == InventoryAction.PICKUP_HALF ||
                    event.getAction() == InventoryAction.PICKUP_ONE ||
                    event.getAction() == InventoryAction.PICKUP_SOME ||
                    event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                if (event.getCursor() == null || event.getCursor().getType() == Material.AIR) {
                    event.setCancelled(false);
                }
            }
            return;
        }

        if (clickedInv != topInv) {
            if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                event.setCancelled(true);
            } else {
                event.setCancelled(false);
            }
        }
    }

    @EventHandler
    public void onSellConfirmClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SellConfirmationHolder))
            return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player))
            return;
        Player player = (Player) event.getWhoClicked();
        Inventory clickedInv = event.getClickedInventory();
        Inventory topInv = event.getView().getTopInventory();
        int rawSlot = event.getRawSlot();

        if (clickedInv != topInv)
            return;

        SellConfirmationHolder holder = (SellConfirmationHolder) topInv.getHolder();
        String locKey = holder.getLocationKey();
        int page = holder.getPage();

        // Slot 11: Cancel
        if (rawSlot == 11) {
            player.closeInventory();
            // Reopen spawner GUI
            Block block = getBlockFromKey(locKey);
            if (block != null) {
                openSmartSpawnerMenu(player, block, page);
            }
            return;
        }

        // Slot 15: Confirm
        if (rawSlot == 15) {
            Map<Material, Integer> lootToSell = holder.getLootToSell();
            double totalPrice = holder.getTotalPrice();

            // Get the spawner inventory
            Block block = getBlockFromKey(locKey);
            if (block == null) {
                player.sendMessage(ChatColor.RED + "Error: Spawner not found.");
                player.closeInventory();
                return;
            }

            // Get economy provider
            net.milkbowl.vault.economy.Economy econ = plugin.getServer().getServicesManager()
                    .getRegistration(net.milkbowl.vault.economy.Economy.class).getProvider();
            if (econ == null) {
                player.sendMessage(ChatColor.RED + "Economy system not available.");
                player.closeInventory();
                return;
            }

            // Give money to player
            net.milkbowl.vault.economy.EconomyResponse resp = econ.depositPlayer(player, totalPrice);
            if (!resp.transactionSuccess()) {
                player.sendMessage(ChatColor.RED + "Transaction failed: " + resp.errorMessage);
                player.closeInventory();
                return;
            }

            // Record sold items into per-player history (save to
            // plugin/economy/sell/{uuid}-history.db)
            try {
                File histDir = new File(plugin.getDataFolder(), "economy/sell/history");
                if (!histDir.exists())
                    histDir.mkdirs();
                File hf = new File(histDir, player.getUniqueId().toString() + "-history.db");
                YamlConfiguration hcfg = YamlConfiguration.loadConfiguration(hf);
                List<?> existing = hcfg.getMapList("history");
                List<Map<String, Object>> hist = new ArrayList<>();
                if (existing != null) {
                    for (Object o : existing) {
                        if (!(o instanceof Map))
                            continue;
                        Map<?, ?> m = (Map<?, ?>) o;
                        Map<String, Object> copy = new HashMap<>();
                        for (Map.Entry<?, ?> e : m.entrySet()) {
                            if (e.getKey() != null)
                                copy.put(e.getKey().toString(), e.getValue());
                        }
                        hist.add(copy);
                    }
                }
                // Add new entries from lootToSell
                for (Map.Entry<Material, Integer> entry : lootToSell.entrySet()) {
                    Material mat = entry.getKey();
                    int count = entry.getValue();
                    if (isSellable(mat)) {
                        double price = getSellPrice(mat);
                        Map<String, Object> newEntry = new HashMap<>();
                        newEntry.put("item", mat.name());
                        newEntry.put("amount", count);
                        newEntry.put("total", price * count);
                        newEntry.put("when", System.currentTimeMillis());
                        hist.add(newEntry);
                    }
                }
                hcfg.set("history", hist);
                hcfg.save(hf);
            } catch (Throwable ignored) {
            }

            // Clear the spawner loot by resetting timer
            if (block.getState() instanceof CreatureSpawner) {
                CreatureSpawner cs = (CreatureSpawner) block.getState();
                cs.getPersistentDataContainer().set(timerKey, PersistentDataType.LONG, System.currentTimeMillis());
                cs.update();
            }

            // Close GUI
            player.closeInventory();

            // Success message
            String formattedMoney = String.format("%.2f", totalPrice);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7You sold items for &a$" + formattedMoney));
            net.md_5.bungee.api.ChatMessageType actionBarType = net.md_5.bungee.api.ChatMessageType.ACTION_BAR;
            player.spigot().sendMessage(actionBarType,
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(
                            ChatColor.translateAlternateColorCodes('&', "&a+$" + formattedMoney)));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 2.0f);
            return;
        }
    }

    @EventHandler
    public void onInventoryClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof SmartSpawnerHolder) {
            SmartSpawnerHolder holder = (SmartSpawnerHolder) event.getInventory().getHolder();
            String locKey = holder.getLocationKey();
            saveSpawnerState(event.getInventory(), locKey, holder.getPage());
        }
    }

    // --- [SAVE LOGIC] ---
    private void saveSpawnerState(Inventory inv, String locKey, int page) {
        if (locKey == null)
            return;

        Block b = getBlockFromKey(locKey);
        if (b == null)
            return;
        CreatureSpawner cs = (CreatureSpawner) b.getState();

        double avgItems = 1.0;
        int seconds = 5;
        int stackCount = cs.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);
        YamlConfiguration cfg = loadEntityConfig(cs.getSpawnedType());
        if (cfg != null) {
            seconds = cfg.getInt("LOOT-TIMER", 5);
            List<Integer> am = cfg.getIntegerList("LOOT-AMOUNT");
            if (am != null && !am.isEmpty())
                avgItems = (am.size() >= 2) ? (am.get(0) + am.get(1)) / 2.0 : am.get(0);
        }

        long now = System.currentTimeMillis();
        long oldTime = cs.getPersistentDataContainer().getOrDefault(timerKey, PersistentDataType.LONG, now);
        long millisPerCycle = seconds * 1000L;
        long totalElapsed = now - oldTime;
        double intervals = (double) totalElapsed / (double) millisPerCycle;
        int totalExpectedItems = (int) (intervals * avgItems * stackCount);
        if (totalExpectedItems > MAX_CAPACITY)
            totalExpectedItems = MAX_CAPACITY;

        int actualItemsOnPage = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() != Material.AIR)
                actualItemsOnPage += item.getAmount();
        }

        int maxItemsPerPage = SLOTS_PER_PAGE * 64;
        int itemsSkipped = page * maxItemsPerPage;
        int expectedOnPage = Math.max(0, Math.min(maxItemsPerPage, totalExpectedItems - itemsSkipped));

        int itemsTaken = expectedOnPage - actualItemsOnPage;
        if (itemsTaken <= 0)
            return;

        double itemsPerCycle = avgItems * stackCount;
        if (itemsPerCycle <= 0)
            itemsPerCycle = 1;

        long timeConsumed = (long) ((itemsTaken / itemsPerCycle) * millisPerCycle);
        long newTime = oldTime + timeConsumed;
        cs.getPersistentDataContainer().set(timerKey, PersistentDataType.LONG, newTime);
        cs.update();
    }

    private Block getBlockFromKey(String locKey) {
        try {
            String[] parts = locKey.split(",");
            if (parts.length == 4) {
                return Bukkit.getWorld(parts[0]).getBlockAt(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                        Integer.parseInt(parts[3]));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void handleDropLoot(Player player, Inventory inv, String locKey, int page) {
        boolean collected = false;
        int totalItemsCollected = 0;

        for (int i = 0; i < 45; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() != Material.AIR) {
                int amount = item.getAmount();

                org.bukkit.entity.Item dropped = player.getWorld().dropItem(player.getEyeLocation(), item);
                dropped.setVelocity(player.getLocation().getDirection().multiply(0.5));

                inv.setItem(i, null);
                collected = true;
                totalItemsCollected += amount;
            }
        }

        if (collected) {
            player.playSound(player.getLocation(), Sound.ENTITY_EGG_THROW, 1f, 1f);

            int xpPerItem = 1;
            try {
                Block b = getBlockFromKey(locKey);
                if (b != null && b.getType() == Material.SPAWNER) {
                    CreatureSpawner cs = (CreatureSpawner) b.getState();
                    YamlConfiguration cfg = loadEntityConfig(cs.getSpawnedType());
                    if (cfg != null)
                        xpPerItem = cfg.getInt("XP-PER-ITEM", 1);

                    saveSpawnerState(inv, locKey, page);
                }
            } catch (Exception ignored) {
            }

            int finalXp = totalItemsCollected * xpPerItem;
            if (finalXp > 0)
                player.giveExp(finalXp);
        }
    }

    private void openSellConfirmationGUI(Player player, Inventory spawnerInv, String locKey, int page) {
        Block block = getBlockFromKey(locKey);
        if (block == null || !(block.getState() instanceof CreatureSpawner)) {
            player.sendMessage(ChatColor.RED + "Error: Spawner not found.");
            player.closeInventory();
            return;
        }

        CreatureSpawner cs = (CreatureSpawner) block.getState();
        EntityType spawned = cs.getSpawnedType();
        int stackCount = cs.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);

        // 1. Calculate Total Items Generated (Logic matches openSmartSpawnerMenu)
        YamlConfiguration entCfg = loadEntityConfig(spawned);
        int secondsPerGen = 5;
        double avgItemsPerGen = 1.0;

        List<Material> lootMaterials = new ArrayList<>();

        if (entCfg != null) {
            secondsPerGen = entCfg.getInt("LOOT-TIMER", 5);
            List<Integer> amounts = entCfg.getIntegerList("LOOT-AMOUNT");
            if (amounts != null && !amounts.isEmpty()) {
                if (amounts.size() >= 2)
                    avgItemsPerGen = (amounts.get(0) + amounts.get(1)) / 2.0;
                else
                    avgItemsPerGen = amounts.get(0);
            }

            List<String> matNames = entCfg.getStringList("LOOT-ITEMS");
            if (matNames != null && !matNames.isEmpty()) {
                for (String name : matNames) {
                    Material m = Material.matchMaterial(name);
                    if (m != null)
                        lootMaterials.add(m);
                }
            } else {
                String single = entCfg.getString("LOOT-ITEM");
                if (single != null) {
                    Material m = Material.matchMaterial(single);
                    if (m != null)
                        lootMaterials.add(m);
                }
            }
        }

        if (lootMaterials.isEmpty())
            lootMaterials.add(getLootMaterial(spawned));

        long lastCheck = cs.getPersistentDataContainer().getOrDefault(timerKey, PersistentDataType.LONG,
                System.currentTimeMillis());
        long now = System.currentTimeMillis();
        long diff = now - lastCheck;
        long millisPerGen = secondsPerGen * 1000L;
        if (millisPerGen <= 0)
            millisPerGen = 5000L;

        double intervals = (double) diff / (double) millisPerGen;
        int totalItemsGenerated = (int) (intervals * avgItemsPerGen * stackCount);
        if (totalItemsGenerated > MAX_CAPACITY)
            totalItemsGenerated = MAX_CAPACITY;

        // 2. Calculate Price based on Total Items
        Map<Material, Integer> lootToSell = new HashMap<>();
        double totalPrice = 0.0;
        int totalLoot = totalItemsGenerated;
        String lootName = "";
        Material primaryLoot = null;

        if (totalItemsGenerated > 0) {
            int typesCount = lootMaterials.size();
            int amountPerType = totalItemsGenerated / typesCount;
            int remainder = totalItemsGenerated % typesCount;

            for (int i = 0; i < typesCount; i++) {
                int amount = amountPerType + (i < remainder ? 1 : 0);
                if (amount > 0) {
                    Material mat = lootMaterials.get(i);
                    lootToSell.put(mat, lootToSell.getOrDefault(mat, 0) + amount);

                    if (isSellable(mat)) {
                        totalPrice += getSellPrice(mat) * amount;
                    }

                    if (primaryLoot == null) {
                        primaryLoot = mat;
                        lootName = toReadable(mat);
                    }
                }
            }
        }

        // If no loot, show message
        if (totalLoot == 0) {
            // Action Bar only
            String actionBarMsg = ChatColor.translateAlternateColorCodes('&', "&cSpawner has no loot.");
            net.md_5.bungee.api.ChatMessageType actionBarType = net.md_5.bungee.api.ChatMessageType.ACTION_BAR;
            player.spigot().sendMessage(actionBarType,
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(actionBarMsg));

            // Sound: Villager No
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        // If no sellable items, show message like sell command
        if (totalPrice == 0.0) {
            // Chat
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cThis item is not available for sale."));

            // Action Bar
            String actionBarMsg = ChatColor.translateAlternateColorCodes('&', "&cThis item is not available for sale.");
            net.md_5.bungee.api.ChatMessageType actionBarType = net.md_5.bungee.api.ChatMessageType.ACTION_BAR;
            player.spigot().sendMessage(actionBarType,
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(actionBarMsg));

            // Sound: Villager No
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        // Create small chest GUI (27 slots)
        String title = ChatColor.translateAlternateColorCodes('&', "&8ᴄᴏɴꜰɪʀᴍ ѕᴇʟʟ");
        Inventory confirmGUI = Bukkit.createInventory(
                new SellConfirmationHolder(locKey, page, lootToSell, totalPrice),
                27,
                title);

        // Slot 11: Red glass - Cancel
        ItemStack cancel = createGuiItem(Material.RED_STAINED_GLASS_PANE,
                "&4ᴄᴏɴꜰɪʀᴍ",
                "&fClick to cancel");
        confirmGUI.setItem(11, cancel);

        // Slot 13: Entity head - Loot preview
        String formattedPrice = String.format("%.2f", totalPrice);
        ItemStack lootItem;
        if (primaryLoot != null) {
            lootItem = new ItemStack(primaryLoot);
            ItemMeta meta = lootItem.getItemMeta();
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&aʟᴏᴏᴛ"));
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.translateAlternateColorCodes('&', "&a" + totalLoot + " &f" + lootName));
            meta.setLore(lore);
            lootItem.setItemMeta(meta);
        } else {
            lootItem = createGuiItem(Material.PLAYER_HEAD,
                    "&aʟᴏᴏᴛ",
                    "&a" + totalLoot + " &fItems");
        }
        confirmGUI.setItem(13, lootItem);

        // Slot 15: Green glass - Confirm
        ItemStack confirm = createGuiItem(Material.GREEN_STAINED_GLASS_PANE,
                "&aᴄᴏɴꜰɪʀᴍ",
                "&fClick to sell all items",
                "&7($" + formattedPrice + ")");
        confirmGUI.setItem(15, confirm);

        player.openInventory(confirmGUI);
        player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 1f, 1f);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SmartSpawnerHolder ||
                event.getInventory().getHolder() instanceof SellConfirmationHolder ||
                (event.getView().getTopInventory().getSize() == 54
                        && event.getView().getTitle().toLowerCase().contains("spawner"))) {
            for (int slot : event.getRawSlots()) {
                if (slot < 54) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    private ItemStack createSpawnerItem(EntityType type, int amount) {
        ItemStack spawnerItem = new ItemStack(Material.SPAWNER, amount);
        ItemMeta im = spawnerItem.getItemMeta();

        String displayName = ChatColor.GREEN + formatName(type) + " Spawner";
        List<String> lore = new ArrayList<>();

        YamlConfiguration entCfg = loadEntityConfig(type);
        if (entCfg != null) {
            String cfgName = entCfg.getString("ITEM-NAME");
            if (cfgName != null)
                displayName = ChatColor.translateAlternateColorCodes('&', cfgName);

            List<String> cfgLore = entCfg.getStringList("ITEM-LORE");
            if (cfgLore != null) {
                for (String line : cfgLore) {
                    lore.add(ChatColor.translateAlternateColorCodes('&', line));
                }
            }
        }

        im.setDisplayName(displayName);
        im.setLore(lore);
        im.addEnchant(Enchantment.UNBREAKING, 1, true);

        im.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        try {
            im.addItemFlags(ItemFlag.valueOf("HIDE_DESTROYS"));
        } catch (Exception ignored) {
        }
        try {
            im.addItemFlags(ItemFlag.valueOf("HIDE_PLACED_ON"));
        } catch (Exception ignored) {
        }
        try {
            im.addItemFlags(ItemFlag.valueOf("HIDE_ADDITIONAL_TOOLTIP"));
        } catch (Exception ignored) {
        }
        try {
            im.addItemFlags(ItemFlag.valueOf("HIDE_DYE"));
        } catch (Exception ignored) {
        }

        im.getPersistentDataContainer().set(spawnerKey, PersistentDataType.BYTE, (byte) 1);
        im.getPersistentDataContainer().set(spawnerTypeKey, PersistentDataType.STRING, type.name());

        spawnerItem.setItemMeta(im);
        return spawnerItem;
    }

    private boolean isSmartSpawnerItem(ItemStack item) {
        if (item == null || item.getType() != Material.SPAWNER)
            return false;
        if (!item.hasItemMeta())
            return false;
        return item.getItemMeta().getPersistentDataContainer().has(spawnerKey, PersistentDataType.BYTE);
    }

    private EntityType getSpawnerType(ItemStack item) {
        if (!item.hasItemMeta())
            return null;
        String typeName = item.getItemMeta().getPersistentDataContainer().get(spawnerTypeKey,
                PersistentDataType.STRING);
        if (typeName == null)
            return null;
        try {
            return EntityType.valueOf(typeName);
        } catch (Exception e) {
            return null;
        }
    }

    private YamlConfiguration loadEntityConfig(EntityType type) {
        if (type == null)
            return null;
        // Return cached copy if available to avoid repeated file IO and parsing on the
        // main thread
        YamlConfiguration cached = entityConfigCache.get(type);
        if (cached != null)
            return cached;

        String typeKey = type.name().toLowerCase();
        String path = "spawners/spawner/" + typeKey + ".yml";
        File file = new File(plugin.getDataFolder(), path);
        YamlConfiguration cfg = null;
        if (file.exists()) {
            try {
                cfg = YamlConfiguration.loadConfiguration(file);
            } catch (Throwable ignored) {
            }
        } else {
            try (InputStream in = plugin.getResource(path)) {
                if (in != null)
                    cfg = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
            }
        }

        // Cache the result (may be null) to avoid repeated attempts
        entityConfigCache.put(type, cfg);
        return cfg;
    }

    // Force reload of entity config cache (useful for runtime config updates)
    public void reloadEntityConfigs() {
        entityConfigCache.clear();
        // reload guiConfig as well in case top-level GUI changed
        loadMainConfig();
    }

    private String replaceEntityPlaceholders(String text, EntityType type) {
        if (!text.contains("{entity-config-GUI-TITLE}"))
            return text;
        String replacement = (type != null) ? type.name() : "UNKNOWN";
        YamlConfiguration entCfg = loadEntityConfig(type);
        if (entCfg != null) {
            String customTitle = entCfg.getString("GUI-TITLE");
            if (customTitle != null)
                replacement = customTitle.replace("{total}", "").trim();
        }
        return text.replace("{entity-config-GUI-TITLE}", replacement);
    }

    private ItemStack createGuiItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> l = new ArrayList<>();
        for (String s : lore)
            l.add(ChatColor.translateAlternateColorCodes('&', s));
        meta.setLore(l);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
        try {
            meta.addItemFlags(ItemFlag.valueOf("HIDE_ADDITIONAL_TOOLTIP"));
        } catch (Exception ignored) {
        }

        item.setItemMeta(meta);
        return item;
    }

    private String serializeLoc(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    private String toReadable(Material m) {
        if (m == null)
            return "Drops";
        String s = m.name().toLowerCase().replace("_", " ");
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    private String formatName(EntityType type) {
        if (type == null)
            return "Unknown";
        String name = type.name().toLowerCase().replace("_", " ");
        String[] words = name.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.length() > 0) {
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(" ");
            }
        }
        return sb.toString().trim();
    }

    private Material getLootMaterial(EntityType type) {
        if (type == null)
            return Material.ROTTEN_FLESH;
        switch (type) {
            case BLAZE:
                return Material.BLAZE_ROD;
            case SKELETON:
                return Material.BONE;
            case IRON_GOLEM:
                return Material.IRON_INGOT;
            case ZOMBIFIED_PIGLIN:
                return Material.GOLD_NUGGET;
            case PIG:
                return Material.PORKCHOP;
            case COW:
                return Material.BEEF;
            case ZOMBIE:
                return Material.ROTTEN_FLESH;
            case SPIDER:
                return Material.STRING;
            case CREEPER:
                return Material.GUNPOWDER;
            default:
                return Material.ROTTEN_FLESH;
        }
    }

    private String guessDropName(EntityType type) {
        if (type == null)
            return "Drops";
        switch (type) {
            case BLAZE:
                return "Blaze Rods";
            case SKELETON:
                return "Bones";
            case IRON_GOLEM:
                return "Iron Ingots";
            case ZOMBIFIED_PIGLIN:
                return "Gold Nuggets";
            case PIG:
                return "Porkchop";
            case COW:
                return "Beef";
            case ZOMBIE:
                return "Rotten Flesh";
            case SPIDER:
                return "String";
            case CREEPER:
                return "Gunpowder";
            default:
                return "Drops";
        }
    }
}