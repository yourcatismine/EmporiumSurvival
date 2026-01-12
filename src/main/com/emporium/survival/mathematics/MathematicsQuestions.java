package com.emporium.survival.mathematics;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class MathematicsQuestions implements Listener {
    private final JavaPlugin plugin;
    private FileConfiguration cfg;
    private final Random random = new Random();

    private volatile String currentQuestion;
    private volatile String currentType;
    private volatile int currentAnswer;
    private volatile boolean active = false;
    private final Set<UUID> answeredPlayers = new HashSet<>();
    private BukkitRunnable countdownTask;
    private int countdownRemaining = 0;

    public MathematicsQuestions(JavaPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    private void loadConfig() {
        File data = plugin.getDataFolder();
        File folder = new File(data, "mathemathics");
        if (!folder.exists())
            folder.mkdirs();
        File file = new File(folder, "config.yml");
        if (!file.exists()) {
            plugin.saveResource("mathemathics/config.yml", false);
        }
        cfg = YamlConfiguration.loadConfiguration(file);
    }

    private void startScheduler() {
        long minutes = cfg.getLong("interval_minutes", 10);
        long ticks = Math.max(1, minutes * 60 * 20);
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    startEvent();
                } catch (Exception ignored) {
                }
            }
        }.runTaskTimer(plugin, 20L, ticks);
    }

    private void startEvent() {
        if (active)
            return;
        answeredPlayers.clear();
        active = true;
        generateQuestion();
        countdownRemaining = cfg.getInt("countdown_seconds", 30);
        showInitialTitles();
        // Broadcast the question to chat so players can see it there as well
        try {
            String chatTpl = cfg.getString("chat_message", "&6Math Question: &a{question} &7(Answer in chat)");
            String chat = colorize(chatTpl.replace("{question}", currentQuestion));
            Bukkit.broadcastMessage(chat);
        } catch (Throwable ignored) {
        }

        countdownTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (countdownRemaining <= 0) {
                    // time's up — if nobody answered, reveal the answer
                    if (answeredPlayers.isEmpty()) {
                        showNoAnswer();
                    }
                    endEvent();
                    cancel();
                    return;
                }
                playTickSounds();
                sendActionbarAll(replacePlaceholders(cfg.getString("actionbar", "&fTime Remaining : &a{countdown}"),
                        "{countdown}", String.valueOf(countdownRemaining)));
                countdownRemaining--;
            }
        };
        countdownTask.runTaskTimer(plugin, 0L, 20L);
    }

    private void endEvent() {
        active = false;
        currentQuestion = null;
        currentAnswer = 0;
        if (countdownTask != null)
            countdownTask.cancel();
    }

    private void generateQuestion() {
        List<String> types = cfg.getStringList("question_types");
        String type = types.isEmpty() ? "multiply" : types.get(random.nextInt(types.size()));
        this.currentType = type;
        int min = cfg.getInt("operands.min", 1);
        int max = cfg.getInt("operands.max", 100);
        int a = random.nextInt(Math.max(1, max - min + 1)) + min;
        int b = random.nextInt(Math.max(1, max - min + 1)) + min;
        switch (type.toLowerCase()) {
            case "add":
            case "addition":
                currentQuestion = a + " + " + b;
                currentAnswer = a + b;
                break;
            case "subtract":
            case "subtraction":
                currentQuestion = a + " - " + b;
                currentAnswer = a - b;
                break;
            case "divide":
            case "division":
                // generate integer division: pick divisor and quotient, compute dividend
                int divisor = random.nextInt(Math.max(1, max - min + 1)) + min;
                int quotient = random.nextInt(Math.max(1, max - min + 1)) + min;
                int dividend = divisor * quotient;
                currentQuestion = dividend + " / " + divisor;
                currentAnswer = quotient;
                break;
            default:
                currentQuestion = a + " x " + b;
                currentAnswer = a * b;
                break;
        }
    }

    private void showInitialTitles() {
        String rawTitle = cfg.getString("title", "#E5D0AEᴍᴀᴛʜᴇᴍᴀᴛɪᴄѕ");
        String rawSub = cfg.getString("subtitle", "&a{question}");
        String title = colorize(rawTitle);
        String sub = colorize(rawSub.replace("{question}", currentQuestion));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(title, sub, 10, cfg.getInt("title_ticks", 60), 10);
            playSoundSafe(p, cfg.getString("show_sound", "ENTITY_ELDER_GUARDIAN_CURSE"));
        }
    }

    private static final Pattern HEX_PATTERN = Pattern.compile("#([A-Fa-f0-9]{6})");

    private static String colorize(String input) {
        if (input == null)
            return "";
        // First translate ampersand codes
        String out = ChatColor.translateAlternateColorCodes('&', input);
        // Replace hex codes like #RRGGBB with ChatColor.of(...) sequences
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

    private void playTickSounds() {
        String tick = cfg.getString("tick_sound", "BLOCK_TRIPWIRE_CLICK_ON");
        for (Player p : Bukkit.getOnlinePlayers()) {
            playSoundSafe(p, tick);
        }
    }

    private void sendActionbarAll(String raw) {
        String text = ChatColor.translateAlternateColorCodes('&', raw);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        if (!active)
            return;
        Player p = e.getPlayer();
        if (answeredPlayers.contains(p.getUniqueId()))
            return;
        String msg = e.getMessage().trim();
        try {
            int guess = Integer.parseInt(msg);
            if (guess == currentAnswer) {
                answeredPlayers.add(p.getUniqueId());
                // announceWinner interacts with Bukkit API; schedule on main thread
                ((com.emporium.survival.EmporiumSurvival) plugin).getSchedulerAdapter()
                        .runTask(() -> announceWinner(p, msg));
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void announceWinner(Player p, String response) {
        active = false;
        if (countdownTask != null)
            countdownTask.cancel();
        String title = ChatColor.translateAlternateColorCodes('&', cfg.getString("success.title", "&aᴄᴏɴɢʀᴀᴛᴜʟᴀᴛɪᴏɴѕ"));
        String rawSub = cfg.getString("success.subtitle", "&a{PLAYER} &a{question}&7 = &a{answer}");
        String sub = ChatColor.translateAlternateColorCodes('&',
                rawSub.replace("{PLAYER}", p.getName()).replace("{question}", currentQuestion)
                        .replace("{answer}", String.valueOf(currentAnswer)).replace("{response}", response));
        p.sendTitle(title, sub, 10, cfg.getInt("title_ticks", 60), 10);
        List<String> sounds = cfg.getStringList("success.sounds");
        for (String s : sounds)
            playSoundSafe(p, s);
        // Give configured rewards for this question type if available
        try {
            File rewardsDir = new File(plugin.getDataFolder(), "mathemathics/rewards");
            File f = new File(rewardsDir, (currentType == null ? "default" : currentType) + ".yml");
            if (f.exists()) {
                YamlConfiguration yc = YamlConfiguration.loadConfiguration(f);
                List<?> items = yc.getList("items");
                if (items != null) {
                    // collect non-null ItemStacks
                    List<org.bukkit.inventory.ItemStack> stacks = new java.util.ArrayList<>();
                    for (Object o : items) {
                        if (o instanceof org.bukkit.inventory.ItemStack) {
                            org.bukkit.inventory.ItemStack is = (org.bukkit.inventory.ItemStack) o;
                            if (is != null)
                                stacks.add(is);
                        }
                    }
                    if (!stacks.isEmpty()) {
                        // pick one random item to give
                        org.bukkit.inventory.ItemStack chosen = stacks.get(random.nextInt(stacks.size()));
                        if (chosen != null) {
                            java.util.Map<Integer, org.bukkit.inventory.ItemStack> left = p.getInventory()
                                    .addItem(chosen);
                            if (left != null && !left.isEmpty()) {
                                p.getWorld().dropItemNaturally(p.getLocation(), left.values().iterator().next());
                            }
                        }
                        // notify the player about received reward
                        String recvTpl = cfg.getString("messages.reward_received",
                                "&aYou received rewards for answering {question} = {answer}");
                        String recvMsg = colorize(recvTpl.replace("{question}", currentQuestion)
                                .replace("{answer}", String.valueOf(currentAnswer))
                                .replace("{type}", (currentType == null ? "default" : currentType)));
                        p.sendMessage(recvMsg);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        endEvent();
    }

    private void showNoAnswer() {
        String rawTitle = cfg.getString("no_answer.title", "&cTime's Up!");
        String rawSub = cfg.getString("no_answer.subtitle", "&7The answer was: &a{question} = {answer}");
        String title = colorize(rawTitle);
        String sub = colorize(
                rawSub.replace("{question}", currentQuestion).replace("{answer}", String.valueOf(currentAnswer)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(title, sub, 10, cfg.getInt("title_ticks", 60), 10);
            // play configured no-answer sounds per player
            List<String> sounds = cfg.getStringList("no_answer.sounds");
            for (String s : sounds)
                playSoundSafe(p, s);
        }
    }

    private void playSoundSafe(Player p, String name) {
        if (name == null || name.isEmpty())
            return;
        try {
            Sound sound = Sound.valueOf(name.toUpperCase().replace(':', '_').replace('.', '_'));
            p.playSound(p.getLocation(), sound, 1f, 1f);
        } catch (IllegalArgumentException ex) {
            // ignore invalid sound names
        }
    }

    private String replacePlaceholders(String input, String key, String val) {
        if (input == null)
            return "";
        return input.replace(key, val);
    }
}
