package com.iruixos.vanillaplussuite;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Manages death messages outside the main config, including lossless-value migration. */
final class DeathMessagesConfig {
    private final JavaPlugin plugin;
    private FileConfiguration active;

    DeathMessagesConfig(JavaPlugin plugin) { this.plugin = plugin; }

    FileConfiguration getConfig() { return active; }

    /**
     * Before mutating any existing configuration, validate both files and create
     * a timestamped backup. Existing user values (including complete message lists)
     * take precedence over new defaults. A failed write leaves the backup intact.
     */
    void reloadAndMigrate() throws IOException, InvalidConfigurationException {
        File mainFile = new File(plugin.getDataFolder(), "config.yml");
        File deathFile = new File(plugin.getDataFolder(), "config-deathmessages.yml");
        if (!mainFile.isFile()) throw new IOException("Main configuration is missing: " + mainFile);

        YamlConfiguration main = loadStrict(mainFile);
        YamlConfiguration defaults;
        YamlConfiguration deathDefaults;
        try (InputStream input = plugin.getResource("config.yml");
             InputStream deathInput = plugin.getResource("config-deathmessages.yml")) {
            if (input == null || deathInput == null) throw new IOException("Bundled configuration resources missing");
            defaults = new YamlConfiguration();
            deathDefaults = new YamlConfiguration();
            defaults.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            deathDefaults.load(new InputStreamReader(deathInput, StandardCharsets.UTF_8));
        }

        // Don't silently overwrite or discard invalid existing external YAML.
        if (deathFile.exists() && !deathFile.isFile()) throw new IOException("Not a file: " + deathFile);
        validate(mainFile, main, defaults);
        validate(mainFile, main, deathDefaults);
        YamlConfiguration death = deathFile.isFile() ? loadStrict(deathFile) : new YamlConfiguration();
        if (deathFile.isFile()) validate(deathFile, death, deathDefaults);
        else death.loadFromString(deathDefaults.saveToString());
        boolean hadLegacy = main.isConfigurationSection("death-messages");
        boolean createExternal = !deathFile.isFile();
        boolean changeMain = hadLegacy;
        boolean changeDeath = createExternal;

        if (createExternal && hadLegacy) {
            ConfigurationSection legacy = main.getConfigurationSection("death-messages");
            // Use the old section as the authoritative source for existing settings.
            for (Map.Entry<String, Object> entry : legacy.getValues(true).entrySet()) {
                if (entry.getValue() instanceof ConfigurationSection) continue;
                death.set("death-messages." + entry.getKey(), entry.getValue());
            }
        }
        // Fill missing defaults without replacing administrator choices, for both
        // existing external files and newly migrated files.
        for (String path : deathDefaults.getKeys(true)) {
            if (deathDefaults.isConfigurationSection(path)) continue;
            if (!death.contains(path, true)) {
                death.set(path, deathDefaults.get(path));
                changeDeath = true;
            }
        }
        for (String path : defaults.getKeys(true)) {
            if (defaults.isConfigurationSection(path)) continue;
            if (!main.contains(path, true)) {
                main.set(path, defaults.get(path));
                changeMain = true;
            }
        }
        if (main.contains("plugin-list", true)) {
            main.set("plugin-list", null);
            changeMain = true;
        }
        if (hadLegacy) {
            main.set("death-messages", null);
            // Existing external settings win when both files exist. Preserve the
            // original main configuration in a backup for manual recovery.
            if (!createExternal) plugin.getLogger().warning(
                    "Found legacy death-messages in config.yml and an existing config-deathmessages.yml; " +
                    "keeping the external file as authoritative. The old section is preserved in a backup.");
        }

        // Validate what will be written before touching either on-disk file.
        if (!death.isConfigurationSection("death-messages.messages"))
            throw new IOException("Death-message categories must be a YAML mapping");
        if (changeDeath) {
            if (deathFile.isFile()) backUp(deathFile.toPath());
            writeAtomically(deathFile.toPath(), death.saveToString());
        }
        if (changeMain) {
            backUp(mainFile.toPath());
            writeAtomically(mainFile.toPath(), main.saveToString());
        }
        active = death;
        if (createExternal) plugin.getLogger().info(hadLegacy
                ? "Migrated legacy death messages to config-deathmessages.yml."
                : "Created config-deathmessages.yml with bundled defaults.");
        if (changeMain) plugin.getLogger().info("Updated config.yml.");
    }

    // A scalar in place of a mapping would be overwritten by set("module.child", ...).
    // Check both files before filling defaults or advancing the live configuration.
    private static void validate(File file, YamlConfiguration candidate, YamlConfiguration defaults) throws IOException {
        if (candidate.getKeys(false).isEmpty()) throw new IOException(file.getName() + " is empty");
        for (String key : defaults.getKeys(true)) {
            Object value = candidate.get(key);
            if (value == null) continue;
            Object expected = defaults.get(key);
            boolean valid = switch (expected) {
                case ConfigurationSection ignored -> value instanceof ConfigurationSection;
                case Double ignored -> value instanceof Number number && Double.isFinite(number.doubleValue());
                case List<?> ignored -> value instanceof List<?> list && (key.endsWith(".steps-seconds")
                        ? list.stream().allMatch(v -> v instanceof Integer n && n >= 0)
                        : list.stream().allMatch(String.class::isInstance));
                default -> expected.getClass().isInstance(value);
            };
            if (!valid) throw new IOException(file.getName() + " has an invalid value at " + key);
        }
    }

    private static YamlConfiguration loadStrict(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().parseComments(true);
        yaml.load(file);
        return yaml;
    }

    private static void backUp(Path path) throws IOException {
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now());
        Path target = path.resolveSibling(path.getFileName() + ".backup-" + stamp);
        int i = 1;
        while (Files.exists(target)) target = path.resolveSibling(path.getFileName() + ".backup-" + stamp + "-" + i++);
        Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
    }

    private static void writeAtomically(Path path, String content) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), ".vps-config-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
