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
        y.set(key + ".items", Base64.getEncoder().encodeToString(bytes));
    }
    static List<DeathItems.Drop> readItems(ConfigurationSection y, String key) {
        var items = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(required(y, key + ".items")));
        var slots = y.getIntegerList(key + ".slots");
        if (slots.size() != items.length) throw new IllegalArgumentException("Equipment slot count mismatch");
        List<DeathItems.Drop> result = new ArrayList<>();
        for (int i = 0; i < items.length; i++) result.add(new DeathItems.Drop(items[i], slots.get(i)));
        return List.copyOf(result);
    }
    private static String required(ConfigurationSection y, String key) {
        return Objects.requireNonNull(y.getString(key), key);
    }
    private static UUID uuid(ConfigurationSection y, String key) {
        return UUID.fromString(required(y, key));
    }
    private static DeathGrave read(ConfigurationSection y) {
        if (y.getInt("version") != 1) throw new IllegalArgumentException("Unknown grave format");
        var site = y.isConfigurationSection("site")
                ? new DeathGrave.Site(uuid(y, "site.world"), y.getInt("site.x"), y.getInt("site.y"), y.getInt("site.z"),
                          y.getInt("site.boxes"))
                : null;
        var delivery = y.isConfigurationSection("delivery")
                ? new DeathGrave.Delivery(
                          uuid(y, "delivery.player"), uuid(y, "delivery.receipt"), readItems(y, "delivery.remaining"))
                : null;
        return new DeathGrave(uuid(y, "id"), uuid(y, "owner"), required(y, "name"), y.getLong("created"),
                y.getLong("expires"), required(y, "date"), required(y, "cause"), required(y, "message"), site,
                readItems(y, "loot"), delivery, y.getBoolean("released"));
    }
}
