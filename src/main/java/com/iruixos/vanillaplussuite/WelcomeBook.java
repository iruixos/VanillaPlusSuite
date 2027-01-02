package com.iruixos.vanillaplussuite;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.Chunk;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.loot.Lootable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.bukkit.entity.Entity;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A self-contained, config-driven, click-to-navigate handbook. No offline inventory edits. */
final class WelcomeBook implements Listener {
    private static final String FOLDER = "welcomebook/";
    private static final String MAIN_FILE = "config-welcomebook.yml";
    private static final Pattern FILE_ID = Pattern.compile("[a-z0-9]+");
    private static final Pattern CHAPTER_FILE = Pattern.compile("config-welcomebook-([a-z0-9]+)\\.yml");
    private static final Pattern INLINE = Pattern.compile("\\[([^]\\n]+)]\\(([^)\\n]+)\\)|\\*\\*([^*\\n]+)\\*\\*|~~([^~\\n]+)~~|\\*([^*\\n]+)\\*|`([^`\\n]+)`");
    private static final int MAX_BOOK_PAGES = 95;
    private static final int CHAPTER_BODY_CHARS = 170;
    private final VanillaPlusSuite plugin;
    private final NamespacedKey identity;
    private final NamespacedKey droppedAt;
    private final NamespacedKey bookRevision;
    private final NamespacedKey glowOwned;
    private String revision;
    private boolean deliveryUsable;
    private final Set<UUID> droppedBooks = new HashSet<>();
    private final LinkedHashSet<Chunk> queuedChunks = new LinkedHashSet<>();
    private final File directory;
    private final File deliveryFile;
    private final Set<UUID> delivered = new HashSet<>();
    private final Set<UUID> eligible = new HashSet<>();
    private boolean scanned;
    private ItemStack template;
    private BukkitTask cleanupTask;
    private WelcomeBookLight welcomeBookLight;
    private BukkitTask refreshTask;
    private long refreshReplacements;

    /** A dedicated menu holder prevents users dragging or stealing its preview book. */
    private static final class BookMenuHolder implements InventoryHolder {
        private Inventory inventory;
        void attach(Inventory inventory) { this.inventory = inventory; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private void openBookMenu(Player player) {
        if (!active()) {
            PluginMessages.send(player, "Welcome Book is not ready.");
            return;
        }
        BookMenuHolder holder = new BookMenuHolder();
        Inventory menu = Bukkit.createInventory(holder, 9, Component.text("Welcome Book", NamedTextColor.DARK_PURPLE));
        holder.attach(menu);
        menu.setItem(4, template.clone());
        player.openInventory(menu);
        PluginMessages.send(player, "Click the Welcome Book to receive a copy.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void bookMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BookMenuHolder)) return;
        // Prevent shift-clicking items into the menu or taking the display item.
        event.setCancelled(true);
        if (event.getRawSlot() != 4 || !(event.isLeftClick() || event.isRightClick())) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission("vanillaplussuite.admin")) return;
        if (!active()) { PluginMessages.send(player, "Welcome Book is not ready."); return; }
        if (give(player)) PluginMessages.send(player, "A fresh Welcome Book has been issued.");
        else PluginMessages.send(player, "Could not deliver the book. Make space in your inventory and try again.");
    }

    @EventHandler(ignoreCancelled = false)
    public void bookMenuDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BookMenuHolder)) return;
        if (event.getRawSlots().stream().anyMatch(slot -> slot < event.getView().getTopInventory().getSize()))
            event.setCancelled(true);
    }

    private void bookHelp(CommandSender sender) {
        PluginMessages.send(sender, "Welcome Book commands:");
        PluginMessages.send(sender, "/vps book help - Show this command list.");
        if (sender instanceof Player && (sender.hasPermission("vanillaplussuite.admin")
                || plugin.getConfig().getBoolean("welcome-book.commands.allow-players", true)))
            PluginMessages.send(sender, "/vps book open - Read the current handbook.");
        if (sender.hasPermission("vanillaplussuite.admin")) {
            PluginMessages.send(sender, "/vps book menu - Open a menu to obtain a book.");
            PluginMessages.send(sender, "/vps book give <player> - Give an online player a copy.");
            PluginMessages.send(sender, "/vps book reload - Reload chapters and refresh issued copies.");
            PluginMessages.send(sender, "/vps book status - Show delivery and eligibility counts.");
            PluginMessages.send(sender, "/vps book lightstatus - Show light sources, pending recovery and scan counters.");
            PluginMessages.send(sender, "/vps book backfill - Queue past players for delivery.");
        }
    }

    private record Page(String chapter, int number, String title, String body, List<String> keywords) {}
    private record Chapter(String id, String title, List<Page> pages, List<String> keywords) {}

    WelcomeBook(VanillaPlusSuite plugin) {
        this.plugin = plugin;
        identity = new NamespacedKey(plugin, "welcome_book");
        droppedAt = new NamespacedKey(plugin, "welcome_book_dropped_at");
        bookRevision = new NamespacedKey(plugin, "book_revision");
        glowOwned = new NamespacedKey(plugin, "book_owned_glow");
        directory = new File(plugin.getDataFolder(), "welcomebook");
        deliveryFile = new File(directory, "deliveries.yml");
    }

    boolean active() { return plugin.getConfig().getBoolean("welcome-book.enabled", true) && template != null; }

    void start() {
        directory.mkdirs();
        installExample(MAIN_FILE);
        loadDeliveryState();
        reload();
        welcomeBookLight = new WelcomeBookLight(plugin, this);
        welcomeBookLight.start();
        if (active() && deliveryUsable && !scanned && plugin.getConfig().getBoolean("welcome-book.existing-players.scan-on-first-startup", true)) {
            scanned = true;
            backfill();
        }
        if (cleanupTask == null) cleanupTask = Bukkit.getScheduler().runTaskTimer(plugin, this::cleanupDroppedBooks, 100L, 100L);
        // Players already logged in when the plugin is enabled are eligible too.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) deliverIfDue(player);
        }, 20L);
    }

    void stop() {
        if (welcomeBookLight != null) welcomeBookLight.stop();
        if (cleanupTask != null) cleanupTask.cancel();
        if (refreshTask != null) refreshTask.cancel();
        refreshTask = null;
        cleanupTask = null;
    }

    boolean reload() {
        if (!plugin.getConfig().getBoolean("welcome-book.enabled", true)) {
            template = null;
            if (welcomeBookLight != null) welcomeBookLight.reload();
            scheduleRefresh(); // Undo owned visual state on previously issued drops.
            return true;
        }
        ItemStack compiled;
        try {
            var candidate = readYaml(new File(directory, MAIN_FILE));
            Set<String> activeChapterIds = validateChapterIds(candidate);
            for (String field : List.of("title", "author", "cover.heading", "cover.message"))
                text(candidate.get(field), "", field);
            if (candidate.contains("cover") && !candidate.isConfigurationSection("cover"))
                throw new IllegalArgumentException("Expected a cover section");
            textList(candidate.get("lore"), "lore");
            // Make all declared chapters available before compiling the new handbook.
            // Never overwrite administrator-authored content or a backed-up chapter.
            for (String id : activeChapterIds) ensureChapterFile(id);
            compiled = compile(candidate, loadChapters(activeChapterIds));
            // Retire only recognized, unlisted chapter files after a successful compile.
            // No deleted chapter content is lost: the backup is a rename, not a rewrite.
            archiveRemovedChapters(activeChapterIds);
        } catch (IllegalArgumentException | IOException error) {
            plugin.getLogger().warning("Welcome Book invalid: " + error.getMessage() + ". Keeping last working copy.");
            // A bad chapter must not keep a newly disabled light feature running.
            if (welcomeBookLight != null) welcomeBookLight.reload();
            return false;
        }
        template = compiled;
        revision = compiled.getPersistentDataContainer().get(bookRevision, PersistentDataType.STRING);
        scheduleRefresh();
        if (welcomeBookLight != null) welcomeBookLight.reload();
        plugin.getLogger().info("Welcome Book compiled successfully (" + ((BookMeta) template.getItemMeta()).getPageCount() + " pages).");
        return true;
    }

    private static YamlConfiguration readYaml(File file) throws IOException {
        var yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (InvalidConfigurationException invalid) {
            throw new IOException("Invalid " + file.getName() + ": " + invalid.getMessage(), invalid);
        }
        return yaml;
    }

    private void installExample(String file) {
        File dest = new File(directory, file);
        if (!dest.exists()) plugin.saveResource(FOLDER + file, false);
    }

    /** The ordered main-file chapter list is authoritative. Reject invalid IDs before editing any files. */
    static Set<String> validateChapterIds(YamlConfiguration main) {
        if (!main.isList("chapters")) throw new IllegalArgumentException("Expected a chapters list in " + MAIN_FILE);
        List<?> ids = main.getList("chapters", List.of());
        if (ids.isEmpty() || ids.size() > 12) throw new IllegalArgumentException("Expected 1-12 chapters");
        Set<String> unique = new LinkedHashSet<>();
        for (Object value : ids) {
            if (!(value instanceof String || value instanceof Integer || value instanceof Long))
                throw new IllegalArgumentException("Each chapter ID must be a lowercase name or number");
            String id = value.toString();
            if (!FILE_ID.matcher(id).matches() || !unique.add(id))
                throw new IllegalArgumentException("Invalid or duplicate chapter ID: " + id + " (use lowercase a-z and 0-9)");
        }
        return unique;
    }

    private void ensureChapterFile(String id) throws IOException {
        String filename = "config-welcomebook-" + id + ".yml";
        File live = new File(directory, filename);
        File backup = new File(directory, filename + "-BACKUP");
        if (live.exists()) {
            if (!live.isFile()) throw new IOException(filename + " exists but is not a file");
            return;
        }
        if (backup.exists()) {
            if (!backup.isFile()) throw new IOException(backup.getName() + " exists but is not a file");
            Files.move(backup.toPath(), live.toPath());
            plugin.getLogger().info("Restored Welcome Book chapter " + id + " from " + backup.getName());
            return;
        }
        // Bundled starter chapters retain their examples. Newly added IDs get an editable stub.
        try (var starter = plugin.getResource(FOLDER + filename)) {
            if (starter != null) {
                Files.copy(starter, live.toPath());
                return;
            }
        }
        YamlConfiguration stub = new YamlConfiguration();
        stub.set("chapter.title", id);
        stub.set("chapter.index", List.of(id));
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("title", "Introduction");
        page.put("content", "# " + id + "\nReplace this placeholder with your chapter content.");
        stub.set("chapter.pages", List.of(page));
        stub.save(live);
        plugin.getLogger().info("Created Welcome Book chapter " + id + " (" + filename + ")");
    }

    private void archiveRemovedChapters(Set<String> active) throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Cannot list Welcome Book directory");
        // Preflight all collisions before renaming anything, preserving existing backups.
        List<File> retired = new ArrayList<>();
        for (File file : files) {
            if (!file.isFile()) continue;
            Matcher matcher = CHAPTER_FILE.matcher(file.getName());
            if (!matcher.matches() || active.contains(matcher.group(1))) continue;
            File backup = new File(directory, file.getName() + "-BACKUP");
            if (backup.exists()) throw new IOException("Cannot archive " + file.getName()
                    + ": " + backup.getName() + " already exists. Resolve the conflict manually; neither file was overwritten");
            retired.add(file);
        }
        for (File file : retired) {
            File backup = new File(directory, file.getName() + "-BACKUP");
            Files.move(file.toPath(), backup.toPath());
            plugin.getLogger().info("Archived removed Welcome Book chapter " + file.getName() + " as " + backup.getName());
        }
    }

    private List<Chapter> loadChapters(Set<String> ids) throws IOException {
        List<Chapter> chapters = new ArrayList<>();
        for (String id : ids) {
            File f = new File(directory, "config-welcomebook-" + id + ".yml");
            if (!f.isFile()) throw new IllegalArgumentException("Missing chapter file: " + f.getName());
            YamlConfiguration yaml = readYaml(f);
            String title = text(yaml.get("chapter.title"), id, id + ".title");
            List<?> raw = yaml.getList("chapter.pages", List.of());
            if (raw.isEmpty()) throw new IllegalArgumentException("Chapter " + id + " has no pages");
            List<Page> pages = new ArrayList<>();
            int page = 0;
            for (Object item : raw) {
                if (!(item instanceof Map<?, ?> data)) throw new IllegalArgumentException("Invalid page in " + id);
                page++;
                String pageTitle = text(data.get("title"), "Page " + page, id + " page " + page + " title");
                String body = text(data.get("content"), "", id + " page " + page + " content");
                List<String> keywords = textList(data.get("index"), id + " page " + page + " index");
                // Chunk long paragraphs at spaces, preventing text overrun; explicit new pages retain titles.
                List<String> chunks = splitContent(body, CHAPTER_BODY_CHARS);
                for (int part = 0; part < chunks.size(); part++) {
                    pages.add(new Page(id, pages.size() + 1, part == 0 ? pageTitle : pageTitle + " (cont.)", chunks.get(part), part == 0 ? keywords : List.of()));
                }
            }
            chapters.add(new Chapter(id, title, pages, textList(yaml.get("chapter.index"), id + ".index")));
        }
        return chapters;
    }

    private static String text(Object value, String fallback, String field) {
        if (value == null) return fallback;
        if (value instanceof String s) return s;
        throw new IllegalArgumentException("Expected text for " + field);
    }

    private static List<String> textList(Object value, String field) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> list) || !list.stream().allMatch(String.class::isInstance))
            throw new IllegalArgumentException("Expected a list of text for " + field);
        return list.stream().map(String.class::cast).toList();
    }

    private static List<String> splitContent(String text, int size) {
        if (text.isBlank()) return List.of("");
        List<String> out = new ArrayList<>();
        String remaining = text.strip();
        while (remaining.length() > size) {
            int cut = remaining.lastIndexOf('\n', size);
            if (cut < size / 2) cut = remaining.lastIndexOf(' ', size);
            if (cut < size / 2) cut = size;
            if (out.size() >= MAX_BOOK_PAGES) throw new IllegalArgumentException("Book exceeds " + MAX_BOOK_PAGES + " pages");
            if (Character.isHighSurrogate(remaining.charAt(cut - 1))) cut--;
            out.add(remaining.substring(0, cut).strip());
            remaining = remaining.substring(cut).stripLeading();
        }
        out.add(remaining);
        return out;
    }

    private record IndexEntry(String term, String chapter, int chapterPage) {}
    private record IndexLine(String label, List<Integer> targets) {}

    /** Keep each physical index line short enough for the narrow vanilla book page. */
    private static List<IndexLine> indexLines(Map<String, SortedSet<Integer>> grouped) {
        List<IndexLine> lines = new ArrayList<>();
        for (Map.Entry<String, SortedSet<Integer>> entry : grouped.entrySet()) {
            String label = entry.getKey();
            List<Integer> segment = new ArrayList<>();
            int width = label.length() + 3; // "Term [" and closing bracket
            for (int target : entry.getValue()) {
                String number = Integer.toString(target);
                int addition = number.length() + (segment.isEmpty() ? 0 : 2);
                if (!segment.isEmpty() && width + addition > 25) {
                    lines.add(new IndexLine(label, List.copyOf(segment)));
                    segment.clear();
                    // Continuation lines display only page numbers, not the repeated term.
                    label = "";
                    width = 2;
                    addition = number.length();
                }
                segment.add(target);
                width += addition;
            }
            if (!segment.isEmpty()) lines.add(new IndexLine(label, List.copyOf(segment)));
        }
        return lines;
    }

    private ItemStack compile(YamlConfiguration configuration, List<Chapter> chapters) {
        List<IndexEntry> entries = new ArrayList<>();
        for (Chapter chapter : chapters) {
            entries.add(new IndexEntry(chapter.title(), chapter.id(), 1));
            for (String keyword : chapter.keywords()) entries.add(new IndexEntry(keyword, chapter.id(), 1));
            for (Page page : chapter.pages()) for (String keyword : page.keywords())
                entries.add(new IndexEntry(keyword, chapter.id(), page.number()));
        }
        // Physical chapter page numbers do not depend on the number of index pages.
        int tocCount = Math.max(1, (chapters.size() + 5) / 6);
        Map<String, Integer> first = new LinkedHashMap<>();
        Map<String, List<Integer>> chapterPages = new HashMap<>();
        int absolute = 2 + tocCount;
        for (Chapter chapter : chapters) {
            first.put(chapter.id(), absolute);
            List<Integer> physical = new ArrayList<>();
            for (Page ignored : chapter.pages()) physical.add(absolute++);
            chapterPages.put(chapter.id(), physical);
        }
        int indexStart = absolute;

        // Case-insensitive grouping, unique destinations, and ascending page numbers.
        Map<String, SortedSet<Integer>> grouped = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (IndexEntry entry : entries) {
            String term = entry.term().trim();
            if (term.isEmpty()) continue;
            List<Integer> targets = chapterPages.get(entry.chapter());
            if (targets == null || targets.isEmpty()) continue;
            int pageIndex = Math.min(Math.max(entry.chapterPage() - 1, 0), targets.size() - 1);
            grouped.computeIfAbsent(term, ignored -> new TreeSet<>()).add(targets.get(pageIndex));
        }
        List<IndexLine> lines = indexLines(grouped);
        int indexCount = Math.max(1, (lines.size() + 5) / 6);
        if (indexStart + indexCount - 1 > MAX_BOOK_PAGES)
            throw new IllegalArgumentException("Book exceeds " + MAX_BOOK_PAGES + " pages");
        List<Component> pages = new ArrayList<>();
        pages.add(Component.text(configuration.getString("cover.heading", "Welcome!"), NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                .append(Component.text("\n\n" + configuration.getString("cover.message", "Welcome to our server!"), NamedTextColor.BLACK))
                .append(Component.text("\n\n"))
                .append(link("Table of Contents", 2))
                .append(Component.text("\n"))
                .append(link("Index", indexStart)));
        for (int t = 0; t < tocCount; t++) {
            Component toc = Component.text("Contents", NamedTextColor.DARK_BLUE, TextDecoration.BOLD).append(Component.newline());
            for (int i = t * 6; i < Math.min((t + 1) * 6, chapters.size()); i++) {
                Chapter chapter = chapters.get(i);
                toc = toc.append(Component.newline()).append(link((i + 1) + ". " + chapter.title(), first.get(chapter.id())));
            }
            toc = toc.append(Component.text("\n\n")).append(link("Index", indexStart));
            pages.add(toc);
        }
        for (int ci = 0; ci < chapters.size(); ci++) {
            Chapter chapter = chapters.get(ci);
            for (int pi = 0; pi < chapter.pages().size(); pi++) {
                Page page = chapter.pages().get(pi);
                Component content = Component.text(page.title(), NamedTextColor.DARK_BLUE, TextDecoration.BOLD)
                        .append(Component.text("\n"))
                        .append(markdown(page.body(), first, chapterPages));
                content = content.append(Component.text("\n\n"));
                content = content.append(link("Contents", 2));
                content = content.append(Component.text("\n"));
                if (ci > 0) content = content.append(link("< Ch", first.get(chapters.get(ci - 1).id()))).append(Component.text(" "));
                if (ci < chapters.size() - 1) content = content.append(link("Ch >", first.get(chapters.get(ci + 1).id())));
                pages.add(content);
            }
        }
        for (int i = 0; i < indexCount; i++) {
            Component index = Component.text("Index", NamedTextColor.DARK_BLUE, TextDecoration.BOLD).append(Component.newline());
            for (int j = i * 6; j < Math.min((i + 1) * 6, lines.size()); j++) {
                IndexLine line = lines.get(j);
                index = index.append(Component.newline());
                if (!line.label().isEmpty()) index = index.append(Component.text(line.label() + " ", NamedTextColor.BLACK));
                index = index.append(Component.text("[", NamedTextColor.BLACK));
                for (int k = 0; k < line.targets().size(); k++) {
                    if (k > 0) index = index.append(Component.text(", ", NamedTextColor.BLACK));
                    int target = line.targets().get(k);
                    index = index.append(link(Integer.toString(target), target));
                }
                index = index.append(Component.text("]", NamedTextColor.BLACK));
            }
            index = index.append(Component.text("\n\n")).append(link("Contents", 2));
            pages.add(index);
        }
        ItemStack item = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) item.getItemMeta();
        meta.title(Component.text(configuration.getString("title", "The Server Handbook")));
        meta.author(Component.text(configuration.getString("author", "iruixos")));
        meta.pages(pages);
        meta.setRarity(ItemRarity.EPIC);
        meta.lore(configuration.getStringList("lore").stream().map(s -> Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        meta.getPersistentDataContainer().set(identity, PersistentDataType.BYTE, (byte) 1);
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var serializer = net.kyori.adventure.text.serializer.gson.GsonComponentSerializer.gson();
            List<Component> rendered = new ArrayList<>();
            rendered.add(meta.title());
            rendered.add(meta.author());
            rendered.addAll(meta.pages());
            rendered.add(Component.empty()); // Separate the page and lore sequences.
            if (meta.lore() != null) rendered.addAll(meta.lore());
            for (Component component : rendered) {
                digest.update(serializer.serialize(component).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            byte[] hash = digest.digest();
            meta.getPersistentDataContainer().set(bookRevision, PersistentDataType.STRING, HexFormat.of().formatHex(hash));
            item.setItemMeta(meta);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        return item;
    }

    private static Component link(String caption, int page) {
        return Component.text(caption, NamedTextColor.DARK_BLUE, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.changePage(page));
    }

    private Component markdown(String input, Map<String, Integer> chapters, Map<String, List<Integer>> pageMap) {
        Component rendered = Component.empty();
        for (String line : input.split("\\n", -1)) {
            String content = line;
            if (content.startsWith("# ")) content = content.substring(2);
            else if (content.startsWith("## ")) content = content.substring(3);
            else if (content.startsWith("- ")) content = "• " + content.substring(2);
            Matcher match = INLINE.matcher(content);
            int last = 0;
            Component lineComponent = Component.empty();
            while (match.find()) {
                lineComponent = lineComponent.append(Component.text(content.substring(last, match.start()), NamedTextColor.BLACK));
                if (match.group(1) != null) {
                    String url = match.group(2);
                    Integer target = null;
                    if (url.startsWith("chapter:")) target = chapters.get(url.substring(8));
                    else if (url.startsWith("page:")) {
                        String[] parts = url.substring(5).split("/");
                        if (parts.length == 2 && pageMap.containsKey(parts[0])) {
                            try { target = pageMap.get(parts[0]).get(Integer.parseInt(parts[1]) - 1); }
                            catch (IndexOutOfBoundsException | NumberFormatException ignored) { }
                        }
                    }
                    if (target != null) lineComponent = lineComponent.append(link(match.group(1), target));
                    else if (url.startsWith("https://")) lineComponent = lineComponent.append(Component.text(match.group(1), NamedTextColor.DARK_BLUE, TextDecoration.UNDERLINED).clickEvent(ClickEvent.openUrl(url)));
                    else lineComponent = lineComponent.append(Component.text(match.group(1), NamedTextColor.BLACK));
                } else if (match.group(3) != null) lineComponent = lineComponent.append(Component.text(match.group(3), NamedTextColor.BLACK, TextDecoration.BOLD));
                else if (match.group(4) != null) lineComponent = lineComponent.append(Component.text(match.group(4), NamedTextColor.BLACK, TextDecoration.STRIKETHROUGH));
                else if (match.group(5) != null) lineComponent = lineComponent.append(Component.text(match.group(5), NamedTextColor.BLACK, TextDecoration.ITALIC));
                else if (match.group(6) != null) lineComponent = lineComponent.append(Component.text(match.group(6), NamedTextColor.DARK_GRAY));
                last = match.end();
            }
            lineComponent = lineComponent.append(Component.text(content.substring(last), NamedTextColor.BLACK));
            rendered = rendered.append(lineComponent).append(Component.newline());
        }
        return rendered;
    }

    /** Updates only PDC-identified official books; foreign/custom books remain untouched. */
    private ItemStack refreshed(ItemStack original) {
        if (template == null) return original;
        if (Objects.equals(revision, original.getPersistentDataContainer().get(bookRevision, PersistentDataType.STRING))) return original;
        ItemStack replacement = template.clone();
        replacement.setAmount(original.getAmount());
        return replacement;
    }

    private int refreshInventory(Inventory inventory) {
        return refreshInventory(inventory, 0);
    }

    private int refreshInventory(Inventory inventory, int depth) {
        if (inventory == null || template == null) return 0;
        int changed = 0;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack old = inventory.getItem(slot);
            if (old == null) continue;
            if (isOfficial(old)) {
                ItemStack updated = refreshed(old);
                if (updated != old) { inventory.setItem(slot, updated); changed++; }
            } else if (depth < 8 && org.bukkit.Tag.ITEMS_SHULKER_BOXES.isTagged(old.getType())
                    && old.getItemMeta() instanceof BlockStateMeta blockMeta && blockMeta.hasBlockState()
                    && blockMeta.getBlockState() instanceof org.bukkit.block.ShulkerBox shulker && !shulker.hasLootTable()) {
                // Nested shulker content is restored to the inventory item without changing its outer metadata.
                if (refreshInventory(shulker.getInventory(), depth + 1) > 0) {
                    blockMeta.setBlockState(shulker);
                    old.setItemMeta(blockMeta);
                    inventory.setItem(slot, old);
                    changed++;
                }
            }
        }
        return changed;
    }

    private int refreshPlayer(Player player) {
        int changed = refreshInventory(player.getInventory());
        changed += refreshInventory(player.getEnderChest());
        Inventory top = player.getOpenInventory().getTopInventory();
        // Leave other plugins' menus and workstation previews under their owners' control.
        InventoryHolder holder = top.getHolder(false);
        if ((holder instanceof Container || holder instanceof org.bukkit.block.DoubleChest
                || holder instanceof org.bukkit.block.Lectern || holder instanceof org.bukkit.block.Shelf
                || holder instanceof org.bukkit.entity.ChestBoat || holder instanceof org.bukkit.entity.minecart.StorageMinecart)
                && !(holder instanceof Lootable loot && loot.hasLootTable())) changed += refreshInventory(top);
        if (changed > 0) player.updateInventory();
        return changed;
    }

    private int refreshChunk(Chunk chunk) {
        if (!chunk.isLoaded()) return 0;
        int changed = 0;
        if (active()) {
            for (BlockState state : chunk.getTileEntities(false)) {
                // Reading a slot generates unopened structure loot. A double chest's other half can also
                // be in an unloaded chunk, so inspect only this block's inventory.
                if (state instanceof Lootable loot && loot.hasLootTable()) continue;
                if (state instanceof org.bukkit.block.Chest chest) changed += refreshInventory(chest.getBlockInventory());
                else if (state instanceof Container container) changed += refreshInventory(container.getInventory());
                else if (state instanceof org.bukkit.block.Lectern lectern) changed += refreshInventory(lectern.getInventory());
                else if (state instanceof org.bukkit.block.Shelf shelf) changed += refreshInventory(shelf.getInventory());
            }
        }
        if (chunk.isEntitiesLoaded()) for (Entity entity : chunk.getEntities()) changed += refreshEntity(entity);
        return changed;
    }

    private int refreshEntity(Entity entity) {
        if (entity instanceof Item drop && isOfficial(drop)) {
            reconcileDrop(drop);
            if (!active()) return 0;
            ItemStack old = drop.getItemStack(), updated = refreshed(old);
            if (updated != old) { drop.setItemStack(updated); return 1; }
        } else if (active() && entity instanceof ItemFrame frame && isOfficial(frame.getItem())) {
            ItemStack old = frame.getItem(), updated = refreshed(old);
            if (updated != old) { frame.setItem(updated,false); return 1; }
        } else if (active() && entity instanceof org.bukkit.entity.ItemDisplay display && isOfficial(display.getItemStack())) {
            ItemStack old = display.getItemStack(), updated = refreshed(old);
            if (updated != old) { display.setItemStack(updated); return 1; }
        }
        return 0;
    }

    private void scheduleRefresh() {
        queuedChunks.clear();
        refreshReplacements = 0;
        if (active()) for (Player player : Bukkit.getOnlinePlayers()) refreshReplacements += refreshPlayer(player);
        for (var world : Bukkit.getWorlds()) Collections.addAll(queuedChunks, world.getLoadedChunks());
        startRefresh();
    }

    private void startRefresh() {
        if (refreshTask != null || queuedChunks.isEmpty()) return;
        refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (int i=0; i<6 && !queuedChunks.isEmpty(); i++)
                refreshReplacements += refreshChunk(queuedChunks.removeFirst());
            if (queuedChunks.isEmpty()) { refreshTask.cancel(); refreshTask=null; }
        }, 1L, 1L);
    }

    @EventHandler public void chunkLoaded(ChunkLoadEvent event) {
        if (active()) { queuedChunks.add(event.getChunk()); startRefresh(); }
    }

    @EventHandler public void chunkUnloaded(ChunkUnloadEvent event) { queuedChunks.remove(event.getChunk()); }
    @EventHandler public void entitiesLoaded(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) refreshEntity(entity);
    }
    @EventHandler public void entitiesUnloaded(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) droppedBooks.remove(entity.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true) public void inventoryOpened(InventoryOpenEvent event) {
        if (!active()) return;
        // Refresh storage lazily when opened, including inventories in chunks that were unloaded on reload.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!active()) return;
            if (event.getPlayer() instanceof Player player && player.isOnline()) refreshPlayer(player);
        });
    }

    record DeliveryState(boolean scanned, Set<UUID> delivered, Set<UUID> eligible) {
        static DeliveryState read(YamlConfiguration yaml) {
            if (!(yaml.get("initial-scan-complete") instanceof Boolean scanned))
                throw new IllegalArgumentException("Invalid initial-scan-complete");
            var delivered = players(yaml, "delivered");
            var eligible = players(yaml, "eligible");
            eligible.removeAll(delivered);
            return new DeliveryState(scanned, Set.copyOf(delivered), Set.copyOf(eligible));
        }

        private static Set<UUID> players(YamlConfiguration yaml, String key) {
            if (!yaml.isList(key)) throw new IllegalArgumentException("Expected a list for " + key);
            Set<UUID> players = new HashSet<>();
            for (String value : textList(yaml.get(key), key)) {
                UUID id = UUID.fromString(value);
                if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Invalid UUID in " + key);
                players.add(id);
            }
            return players;
        }
    }

    private void loadDeliveryState() {
        try {
            if (!Files.notExists(deliveryFile.toPath())) {
                var candidate = DeliveryState.read(readYaml(deliveryFile));
                scanned = candidate.scanned();
                delivered.clear();
                delivered.addAll(candidate.delivered());
                eligible.clear();
                eligible.addAll(candidate.eligible());
            }
            deliveryUsable = true;
        } catch (IOException | IllegalArgumentException invalid) {
            deliveryUsable = false;
            plugin.getLogger().severe("Welcome Book automatic delivery suspended. Check " + deliveryFile + ": " + invalid);
        }
    }

    private void persistDeliveryState() {
        if (!deliveryUsable) return;
        directory.mkdirs();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("initial-scan-complete", scanned);
        yaml.set("delivered", delivered.stream().map(UUID::toString).sorted().toList());
        yaml.set("eligible", eligible.stream().map(UUID::toString).sorted().toList());
        java.nio.file.Path temp = null;
        try {
            temp = Files.createTempFile(directory.toPath(), "deliveries-", ".tmp");
            yaml.save(temp.toFile());
            Files.move(temp, deliveryFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            deliveryUsable = false;
            plugin.getLogger().severe("Automatic delivery suspended: unable to save Welcome Book history: " + error);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
        }
    }

    int backfill() {
        if (!deliveryUsable) return 0;
        int total = 0;
        for (OfflinePlayer player : Bukkit.getOfflinePlayers()) {
            if (!player.hasPlayedBefore()) continue;
            if (!delivered.contains(player.getUniqueId()) && eligible.add(player.getUniqueId())) total++;
        }
        persistDeliveryState();
        return total;
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        if (!active()) return;
        UUID id = event.getPlayer().getUniqueId();
        if (deliveryUsable && shouldQueueNew(event.getPlayer().hasPlayedBefore(),
                plugin.getConfig().getBoolean("welcome-book.first-join.give-book", true), delivered.contains(id))
                && eligible.add(id)) persistDeliveryState();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!event.getPlayer().isOnline()) return;
            if (active()) refreshPlayer(event.getPlayer());
            deliverIfDue(event.getPlayer());
        }, 20L);
    }

    static boolean shouldQueueNew(boolean playedBefore, boolean giveFirstJoin, boolean alreadyDelivered) {
        return !playedBefore && giveFirstJoin && !alreadyDelivered;
    }

    private void deliverIfDue(Player player) {
        if (!deliveryUsable || !active() || !player.isOnline() || !eligible.contains(player.getUniqueId()) || delivered.contains(player.getUniqueId())) return;
        if (give(player)) {
            eligible.remove(player.getUniqueId());
            delivered.add(player.getUniqueId());
            persistDeliveryState();
            if (plugin.getConfig().getBoolean("welcome-book.first-join.open-automatically", false))
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (player.isOnline() && active()) player.openBook(template.clone()); }, 5L);
        }
    }

    private boolean give(Player player) {
        if (template == null || player.isDead()) return false;
        ItemStack copy = template.clone();
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(copy);
        if (!leftovers.isEmpty()) {
            if (!plugin.getConfig().getBoolean("welcome-book.first-join.drop-if-inventory-full", true)) return false;
            for (ItemStack remainder : leftovers.values()) {
                Item drop = player.getWorld().dropItemNaturally(player.getLocation(), remainder);
                if (!drop.isValid() || !isOfficial(drop)) return false;
            }
        }
        return true;
    }

    boolean isOfficial(ItemStack stack) {
        return stack != null && stack.getType() == Material.WRITTEN_BOOK
                && stack.getPersistentDataContainer().has(identity, PersistentDataType.BYTE);
    }

    private boolean isOfficial(Item item) { return isOfficial(item.getItemStack()); }

    @EventHandler(ignoreCancelled = true) public void spawn(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (!active() || !isOfficial(item)) return;
        refreshEntity(item);
    }

    private void reconcileDrop(Item item) {
        var data = item.getPersistentDataContainer();
        Byte owned = data.get(glowOwned, PersistentDataType.BYTE);
        boolean timestamped = data.has(droppedAt);
        boolean wasOurGlow = owned == null ? timestamped && item.isGlowing() : owned == 1;
        if (!active()) {
            if (wasOurGlow) item.setGlowing(false);
            data.remove(glowOwned);
            data.remove(droppedAt);
            droppedBooks.remove(item.getUniqueId());
            return;
        }
        if (!timestamped) data.set(droppedAt, PersistentDataType.LONG, System.currentTimeMillis());
        droppedBooks.add(item.getUniqueId());
        if (plugin.getConfig().getBoolean("welcome-book.dropped-book.glowing-outline", true)) {
            if (!item.isGlowing()) { item.setGlowing(true); wasOurGlow = true; }
        } else if (wasOurGlow) { item.setGlowing(false); wasOurGlow = false; }
        data.set(glowOwned, PersistentDataType.BYTE, (byte)(wasOurGlow ? 1 : 0));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (!active() || !(event.getEntity() instanceof Item item) || !isOfficial(item)) return;
        if (!plugin.getConfig().getBoolean("welcome-book.dropped-book.damage-protection.enabled", true)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true) public void despawn(ItemDespawnEvent event) {
        if (!active() || !isOfficial(event.getEntity())) return;
        long lifetime = lifetimeMillis();
        if (lifetime == 0L || System.currentTimeMillis() - dropTime(event.getEntity()) < lifetime) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true) public void merge(ItemMergeEvent event) {
        if (active() && (isOfficial(event.getEntity()) || isOfficial(event.getTarget()))) event.setCancelled(true);
    }

    private long dropTime(Item item) {
        Long value = item.getPersistentDataContainer().get(droppedAt, PersistentDataType.LONG);
        return value != null ? value : System.currentTimeMillis();
    }

    private long lifetimeMillis() {
        // Zero means indefinite persistence; a positive value is a real-time limit in seconds.
        // Negative values are treated as zero to avoid accidentally expiring books.
        long seconds = Math.max(0L, plugin.getConfig().getLong(
                "welcome-book.dropped-book.extended-despawn.lifetime-seconds", 0L));
        return java.util.concurrent.TimeUnit.SECONDS.toMillis(seconds);
    }

    private void cleanupDroppedBooks() {
        if (!active()) { droppedBooks.clear(); return; }
        long lifetime = lifetimeMillis(), now = System.currentTimeMillis();
        droppedBooks.removeIf(id -> {
            if (!(Bukkit.getEntity(id) instanceof Item item) || !item.isValid() || !isOfficial(item)) return true;
            if (lifetime > 0 && now - dropTime(item) >= lifetime) { item.remove(); return true; }
            return false;
        });
    }

    void command(CommandSender sender, String[] args) {
        boolean admin = sender.hasPermission("vanillaplussuite.admin");
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "help";
        if (action.equals("help")) {
            bookHelp(sender);
            return;
        }
        if (action.equals("open")) {
            if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book open"); return; }
            if (!(sender instanceof Player p)) { PluginMessages.send(sender, "Only players can open the handbook."); return; }
            if (!admin && !plugin.getConfig().getBoolean("welcome-book.commands.allow-players", true)) {
                PluginMessages.send(sender, "No permission to open the handbook."); return;
            }
            if (!active()) { PluginMessages.send(sender, "Welcome Book is disabled or invalid."); return; }
            p.openBook(template.clone());
            return;
        }
        if (!admin) { PluginMessages.send(sender, "Only admins can use book management commands. Use /vps book help."); return; }
        switch (action) {
            case "menu" -> {
                if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book menu"); return; }
                if (!(sender instanceof Player player)) { PluginMessages.send(sender, "Only players can open the book menu."); return; }
                openBookMenu(player);
            }
            case "reload" -> {
                if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book reload"); return; }
                PluginMessages.send(sender, reload() ? "Welcome Book configuration reloaded; issued copies are being refreshed." : "Book configuration invalid; check console. Existing book kept.");
            }
            case "lightstatus" -> {
                if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book lightstatus"); return; }
                PluginMessages.send(sender, welcomeBookLight.status());
            }
            case "status" -> {
                if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book status"); return; }
                PluginMessages.send(sender, "Welcome Book: " + (active() ? "ready" : "disabled") + ". Automatic delivery: "
                        + (deliveryUsable ? "ready" : "suspended, check deliveries.yml") + ". Recorded deliveries: "
                        + delivered.size() + ". Pending players: " + eligible.size() + ".");
            }
            case "backfill" -> {
                if (args.length != 2) { PluginMessages.send(sender, "Usage: /vps book backfill"); return; }
                if (!deliveryUsable) {
                    PluginMessages.send(sender, "Automatic delivery is suspended. Check deliveries.yml and restart.");
                    return;
                }
                PluginMessages.send(sender, "Added " + backfill() + " eligible player records. Books delivered on next join.");
            }
            case "give" -> {
                if (args.length != 3) { PluginMessages.send(sender, "Usage: /vps book give <online-player>"); return; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null || sender instanceof Player viewer && !viewer.canSee(target)) {
                    PluginMessages.send(sender, "Player must be online."); return;
                }
                if (!active()) { PluginMessages.send(sender, "Welcome Book is not ready."); return; }
                if (give(target)) PluginMessages.send(sender, "Gave a Welcome Book to " + target.getName() + ".");
                else PluginMessages.send(sender, "Inventory full; configure drop-if-inventory-full or free space.");
            }
            default -> bookHelp(sender);
        }
    }

    List<String> tab(CommandSender sender, String[] args) {
        boolean admin = sender.hasPermission("vanillaplussuite.admin");
        if (args.length == 2) {
            List<String> options = new ArrayList<>();
            options.add("help");
            if (sender instanceof Player && (admin || plugin.getConfig().getBoolean("welcome-book.commands.allow-players", true))) options.add("open");
            if (admin) {
                options.addAll(List.of("give", "reload", "status", "lightstatus", "backfill"));
                if (sender instanceof Player) options.add("menu");
            }
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return options.stream().filter(option -> option.startsWith(prefix)).sorted().toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("give") && admin)
            return Bukkit.getOnlinePlayers().stream()
                    .filter(target -> !(sender instanceof Player viewer) || viewer.canSee(target))
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .sorted(String.CASE_INSENSITIVE_ORDER).toList();
        return List.of();
    }
}
