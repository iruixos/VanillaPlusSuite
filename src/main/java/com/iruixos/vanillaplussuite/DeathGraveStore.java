package com.iruixos.vanillaplussuite;

import static java.nio.file.StandardCopyOption.*;
import static java.nio.file.StandardOpenOption.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

final class DeathGraveStore {
    private final Path directory;
    DeathGraveStore(Path directory) {
        this.directory = directory;
    }

    void load(Consumer<DeathGrave> add, Consumer<String> problem) throws IOException {
        Files.createDirectories(directory);
        try (var files = Files.newDirectoryStream(directory, "*.yml")) {
            for (Path file : files) {
                try {
                    var y = new YamlConfiguration();
                    y.load(file.toFile());
                    DeathGrave grave = read(y);
                    if (!path(grave.id()).equals(file)) throw new IOException("Filename and death ID differ");
                    add.accept(grave);
                } catch (Exception failure) {
                    problem.accept("Could not read " + file + ": " + failure);
                }
            }
        }
    }

    void save(DeathGrave g) throws IOException {
        var y = new YamlConfiguration();
        y.set("version", 1);
        y.set("id", g.id().toString());
        y.set("owner", g.owner().toString());
        y.set("name", g.name());
        y.set("created", g.created());
        y.set("expires", g.expires());
        y.set("date", g.date());
        y.set("cause", g.cause());
        y.set("message", g.message());
        y.set("released", g.released());
        var s = g.site();
        if (s != null) {
            y.set("site.world", s.world().toString());
            y.set("site.x", s.x());
            y.set("site.y", s.y());
            y.set("site.z", s.z());
            y.set("site.boxes", s.boxes());
        }
        writeItems(y, "loot", g.items());
        if (g.delivery() != null) {
            y.set("delivery.player", g.delivery().player().toString());
            y.set("delivery.receipt", g.delivery().receipt().toString());
            writeItems(y, "delivery.remaining", g.delivery().remaining());
        }
        Files.createDirectories(directory);
        Path tmp = Files.createTempFile(directory, ".grave-", ".tmp");
        try {
            try (var channel = FileChannel.open(tmp, WRITE)) {
                var bytes = ByteBuffer.wrap(y.saveToString().getBytes(StandardCharsets.UTF_8));
                while (bytes.hasRemaining()) channel.write(bytes);
                channel.force(true);
            }
            Files.move(tmp, path(g.id()), ATOMIC_MOVE, REPLACE_EXISTING);
            syncDirectory();
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    void delete(UUID id) throws IOException {
        Files.deleteIfExists(path(id));
        syncDirectory();
    }
    private Path path(UUID id) {
        return directory.resolve(id + ".yml");
    }
    private void syncDirectory() {
        try (var channel = FileChannel.open(directory, READ)) {
            channel.force(true);
        } catch (IOException | UnsupportedOperationException ignored) { /* Windows does not open directories. */
        }
    }

    static void writeItems(ConfigurationSection y, String key, List<DeathItems.Drop> items) {
        y.set(key + ".slots", items.stream().map(DeathItems.Drop::slot).toList());
        byte[] bytes = ItemStack.serializeItemsAsBytes(items.stream().map(DeathItems.Drop::item).toList());
        checkItemFrames(bytes, items.size());
        y.set(key + ".items", Base64.getEncoder().encodeToString(bytes));
    }
    static List<DeathItems.Drop> readItems(ConfigurationSection y, String key) {
        var slots = y.getList(key + ".slots");
        if (slots == null || !slots.stream().allMatch(Integer.class::isInstance))
            throw invalid(key + ".slots");
        String encoded = required(y, key + ".items");
        if (encoded.length() > 16 * 1024 * 1024) throw invalid("packed item size");
        byte[] bytes = Base64.getDecoder().decode(encoded);
        checkItemFrames(bytes, slots.size());
        var items = ItemStack.deserializeItemsFromBytes(bytes);
        if (slots.size() != items.length) throw invalid(key + ".slots");
        List<DeathItems.Drop> result = new ArrayList<>(items.length);
        for (int i = 0; i < items.length; i++) result.add(new DeathItems.Drop(items[i], (Integer) slots.get(i)));
        return List.copyOf(result);
    }

    // Paper's v1 decoder allocates arrays from the stored lengths. Reject truncated or corrupt
    // frames before that allocation. Check writes too so a restart can always read a saved grave.
    private static void checkItemFrames(byte[] bytes, int count) {
        var input = ByteBuffer.wrap(bytes);
        if (!input.hasRemaining() || bytes.length > 12 * 1024 * 1024 || input.get() != 1)
            throw invalid("packed items");
        if (input.remaining() < Integer.BYTES || input.getInt() != count) throw invalid("item count");
        int budget = 32 * 1024 * 1024;
        for (int i = 0; i < count; i++) {
            if (input.remaining() < Integer.BYTES) throw invalid("item length");
            int length = input.getInt();
            if (length <= 0 || length > input.remaining()) throw invalid("item length");
            try {
                budget -= StoredItemData.check(bytes, input.position(), length);
                if (budget < 0) throw invalid("expanded item size");
            } catch (IOException failure) {
                throw new IllegalArgumentException("Invalid stored death item", failure);
            }
            input.position(input.position() + length);
        }
        if (input.hasRemaining()) throw invalid("trailing item data");
    }
    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Missing or invalid death chest field: " + key);
    }
    private static String required(ConfigurationSection y, String key) {
        if (y.get(key) instanceof String value) return value;
        throw invalid(key);
    }
    private static int integer(ConfigurationSection y, String key) {
        if (y.get(key) instanceof Integer value) return value;
        throw invalid(key);
    }
    private static long timestamp(ConfigurationSection y, String key) {
        Object value = y.get(key);
        if (value instanceof Long || value instanceof Integer) return ((Number) value).longValue();
        throw invalid(key);
    }
    private static UUID uuid(ConfigurationSection y, String key) {
        String value = required(y, key);
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw invalid(key);
        return id;
    }
    private static DeathGrave read(ConfigurationSection y) {
        if (integer(y, "version") != 1) throw new IllegalArgumentException("Unknown grave format");
        UUID id = uuid(y, "id"), owner = uuid(y, "owner");
        long created = timestamp(y, "created"), expires = timestamp(y, "expires");
        if (created < 0 || expires <= created) throw invalid("created / expires");
        if (!(y.get("released") instanceof Boolean released)) throw invalid("released");
        // Missing site means an inventory return. A damaged site must never silently become one.
        var site = y.contains("site")
                ? new DeathGrave.Site(uuid(y, "site.world"), integer(y, "site.x"), integer(y, "site.y"),
                          integer(y, "site.z"), integer(y, "site.boxes"))
                : null;
        if (released && (site == null || y.contains("delivery"))) throw invalid("released");
        var delivery = y.contains("delivery")
                ? new DeathGrave.Delivery(
                          uuid(y, "delivery.player"), uuid(y, "delivery.receipt"), readItems(y, "delivery.remaining"))
                : null;
        var loot = readItems(y, "loot");
        if (site != null && loot.size() > site.boxes() * 27) throw invalid("site.boxes");
        if (delivery != null && (!owner.equals(delivery.player()) || delivery.remaining().size() > loot.size()))
            throw invalid("delivery");
        return new DeathGrave(id, owner, required(y, "name"), created, expires, required(y, "date"), required(y, "cause"),
                required(y, "message"), site, loot, delivery, released);
    }
}
