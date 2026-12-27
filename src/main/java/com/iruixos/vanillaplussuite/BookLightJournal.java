package com.iruixos.vanillaplussuite;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Durable write-ahead intents. The caller writes world blocks only after a snapshot completes. */
final class BookLightJournal {
    record Cell(UUID world, int x, int y, int z) {
        String encode() { return world + ":" + x + ":" + y + ":" + z; }
        static Cell parse(String value) {
            String[] parts = value.split(":", -1);
            if (parts.length != 4) throw new IllegalArgumentException("Expected four fields in light coordinate");
            return new Cell(UUID.fromString(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        }
    }

    static final int LEGACY_LEVEL = -1;
    private final Path file;
    BookLightJournal(Path file) { this.file = file; }

    Map<Cell,Integer> read() throws IOException {
        if (Files.notExists(file)) {
            if (Files.exists(backup())) throw new IOException("Primary light journal missing, backup present");
            return Map.of();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try { yaml.load(file.toFile()); }
        catch (InvalidConfigurationException e) { throw new IOException("Invalid light journal YAML", e); }
        boolean legacy = !yaml.contains("version");
        if (!legacy && (!yaml.isInt("version") || yaml.getInt("version") != 2)) throw new IOException("Unknown light journal format");
        String key = legacy ? "locations" : "entries";
        if (!(yaml.get(key) instanceof List<?> raw)) throw new IOException("Missing light journal list");
        List<String> rows = new ArrayList<>();
        Map<Cell,Integer> entries = new LinkedHashMap<>();
        try {
            for (Object item : raw) {
                if (!(item instanceof String row)) throw new IllegalArgumentException("Non-text light record");
                rows.add(row);
                int split = legacy ? -1 : row.lastIndexOf('=');
                int level = legacy ? LEGACY_LEVEL : Integer.parseInt(row.substring(split + 1));
                if (level != LEGACY_LEVEL && (level < 1 || level > 15)) throw new IllegalArgumentException("Invalid light level");
                Cell cell = Cell.parse(legacy ? row : row.substring(0, split));
                if (entries.putIfAbsent(cell, level) != null) throw new IllegalArgumentException("Duplicate light record");
            }
        } catch (RuntimeException e) { throw new IOException("Invalid light journal record", e); }
        if (!legacy && (yaml.getInt("count", -1) != rows.size() || !digest(rows).equals(yaml.getString("sha256"))))
            throw new IOException("Light journal checksum mismatch");
        return Map.copyOf(entries);
    }

    void write(Map<Cell,Integer> entries) throws IOException {
        List<String> rows = entries.entrySet().stream()
                .map(e -> e.getKey().encode() + "=" + e.getValue()).sorted().toList();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", 2);
        yaml.set("count", rows.size());
        yaml.set("entries", rows);
        yaml.set("sha256", digest(rows));
        Path dir = file.getParent();
        Files.createDirectories(dir);
        if (Files.exists(file) || Files.exists(backup())) {
            // Preserve an unexpected or damaged live file for the operator.
            read();
            replace(backup(), Files.readAllBytes(file));
        }
        replace(file, yaml.saveToString().getBytes(StandardCharsets.UTF_8));
        // Directory handles are unavailable on some filesystems, including Windows.
        try (FileChannel channel = FileChannel.open(dir, StandardOpenOption.READ)) { channel.force(true); }
        catch (IOException | UnsupportedOperationException ignored) { }
    }

    private Path backup() { return file.resolveSibling(file.getFileName() + ".last-good"); }

    private static void replace(Path path, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(path.getParent(), ".book-light-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ByteBuffer data = ByteBuffer.wrap(bytes);
                while (data.hasRemaining()) channel.write(data);
                channel.force(true);
            }
            // If the filesystem cannot commit atomically, retain the original and suspend lighting.
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    private static String digest(List<String> rows) {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            for (String row : rows) hash.update((row + "\n").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
}
