package com.iruixos.vanillaplussuite;

import org.bukkit.plugin.Plugin;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.zip.ZipInputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Local attribution for the plugin list only. Paper controls plugin loading. */
final class PluginSignatures {
    private static final int MAX_JAR = 16 * 1024 * 1024;
    private static final int SIGNATURE_BYTES = 64;

    private final Path plugins;
    private final Properties pins;
    private final Executor worker;
    // Accessed on the server thread. At most one result per known name, bound to the loaded instance.
    private final Map<String, Check> checks = new HashMap<>();

    private record Check(Plugin plugin, CompletableFuture<Boolean> verified) {}

    static PluginSignatures load(VanillaPlusSuite suite) {
        var pins = new Properties();
        try (var stream = PluginSignatures.class.getResourceAsStream("plugin-signatures.properties")) {
            if (stream == null) throw new IOException("Missing plugin signatures");
            pins.load(stream);
        } catch (IOException | IllegalArgumentException ex) {
            pins.clear();
            suite.getLogger().warning("Cannot read plugin signatures. Using the standard plugin groups.");
        }
        var server = suite.getServer();
        return new PluginSignatures(server.getPluginsFolder().toPath(), pins,
                task -> server.getScheduler().runTaskAsynchronously(suite, task));
    }

    PluginSignatures(Path plugins, Properties pins, Executor worker) {
        this.plugins = plugins.toAbsolutePath().normalize();
        this.pins = pins;
        this.worker = worker;
    }

    void observe(Plugin plugin) {
        String name = plugin.getName();
        String main = pins.getProperty("main." + name);
        if (main == null || !main.equals(plugin.getClass().getName())) return;
        Check prior = checks.get(name);
        if (prior != null && prior.plugin == plugin) return;
        try {
            var meta = plugin.getPluginMeta();
            if (!main.equals(meta.getMainClass())) return;
            String version = meta.getVersion();
            var source = plugin.getClass().getProtectionDomain().getCodeSource();
            if (source == null || !"file".equals(source.getLocation().getProtocol())) return;
            Path file = Path.of(source.getLocation().toURI()).toAbsolutePath().normalize();
            // No Bukkit objects are inspected on the worker or file contents read by /plugins.
            var result = CompletableFuture.supplyAsync(() -> verify(name, version, file), worker);
            checks.put(name, new Check(plugin, result));
        } catch (URISyntaxException | RuntimeException ignored) {
            // An unknown source or unavailable scheduler cannot confer a publisher identity.
        }
    }

    boolean verified(Plugin plugin) {
        Check check = checks.get(plugin.getName());
        return check != null && check.plugin == plugin
                && check.verified.state() == Future.State.SUCCESS && check.verified.resultNow();
    }

    boolean verify(String name, String version, Path source) {
        String main = pins.getProperty("main." + name);
        if (main == null || version == null || !source.isAbsolute() || !source.equals(source.normalize())) return false;
        try {
            // Paper can load a transformed copy. Verify the original distribution, never the cache bytes.
            Path remapped = plugins.resolve(".paper-remapped");
            if (remapped.equals(source.getParent())) {
                if (!Files.isDirectory(remapped, NOFOLLOW_LINKS) || !Files.isRegularFile(source, NOFOLLOW_LINKS)) {
                    return false;
                }
                source = plugins.resolve(source.getFileName());
            }
            if (!plugins.equals(source.getParent()) || !source.getFileName().toString().endsWith(".jar")
                    || !Files.isRegularFile(source, NOFOLLOW_LINKS) || Files.size(source) > MAX_JAR) return false;
            byte[] jar;
            try (var input = Files.newInputStream(source, NOFOLLOW_LINKS)) {
                jar = input.readNBytes(MAX_JAR + 1);
            }
            if (jar.length == 0 || jar.length > MAX_JAR) return false;
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));
            String identity = name + "." + version;
            byte[] signature = signature(source, hash, identity);
            if (signature == null) {
                // A supplied but invalid signature must never fall back to a legacy checksum.
                return hash.equals(pins.getProperty("legacy." + identity));
            }
            String key = pins.getProperty("key." + name);
            if (key == null || signature.length != SIGNATURE_BYTES) return false;
            var spec = new X509EncodedKeySpec(Base64.getDecoder().decode(key));
            var verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(spec));
            verifier.update(jar);
            return verifier.verify(signature) && descriptorMatches(jar, name, version, main);
        } catch (IOException | GeneralSecurityException | RuntimeException ex) {
            return false;
        }
    }

    private byte[] signature(Path jar, String hash, String identity) throws IOException {
        Path sidecar = jar.resolveSibling(jar.getFileName() + ".sig");
        if (!Files.notExists(sidecar, NOFOLLOW_LINKS)) return readSignature(sidecar);

        Path courier = plugins.resolve("iruixosCourier");
        Path cache = courier.resolve("signatures");
        if (Files.isDirectory(courier, NOFOLLOW_LINKS) && Files.isDirectory(cache, NOFOLLOW_LINKS)) {
            Path stored = cache.resolve(hash + ".sig");
            if (!Files.notExists(stored, NOFOLLOW_LINKS)) return readSignature(stored);
        }
        String bundled = pins.getProperty("signature." + identity);
        return bundled == null ? null : Base64.getDecoder().decode(bundled);
    }

    private static byte[] readSignature(Path path) throws IOException {
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) throw new IOException("Unsafe signature path");
        try (var stream = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            return stream.readNBytes(SIGNATURE_BYTES + 1);
        }
    }

    // Only parse authenticated bytes. A different signed release may have replaced the file on disk.
    private static boolean descriptorMatches(byte[] jar, String name, String version, String main) throws IOException {
        try (var files = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (var entry = files.getNextEntry(); entry != null; entry = files.getNextEntry()) {
                if (!entry.getName().equals("plugin.yml")) continue;
                var options = new LoaderOptions();
                options.setAllowDuplicateKeys(false);
                options.setCodePointLimit(131072);
                Object descriptor = new Yaml(new SafeConstructor(options)).load(files);
                return descriptor instanceof Map<?, ?> fields
                        && name.equals(fields.get("name")) && main.equals(fields.get("main"))
                        && version.equals(fields.get("version"));
            }
        }
        return false;
    }
}
