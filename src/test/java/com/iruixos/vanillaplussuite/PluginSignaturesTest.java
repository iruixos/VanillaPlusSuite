package com.iruixos.vanillaplussuite;

import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PluginSignaturesTest {
    @TempDir Path plugins;
    private static final String NAME = "iruixosCourier";
    private static final String MAIN = "com.iruixos.courier.CourierPlugin";
    private static final String VERSION = "0.1.1";
    private final Properties pins = new Properties();
    private PluginSignatures verifier;
    private KeyPair key;
    private Path jar;
    private Path sidecar;
    private byte[] bytes;
    private byte[] signature;

    @BeforeEach
    void setup() throws Exception {
        key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        pins.setProperty("main." + NAME, MAIN);
        pins.setProperty("key." + NAME, Base64.getEncoder().encodeToString(key.getPublic().getEncoded()));
        verifier = new PluginSignatures(plugins, pins, Runnable::run);
        bytes = jar(NAME, VERSION, MAIN);
        jar = Files.write(plugins.resolve("custom-name.jar"), bytes);
        sidecar = plugins.resolve("custom-name.jar.sig");
        signature = sign(bytes, key);
    }

    private static byte[] jar(String name, String version, String main) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new JarOutputStream(out)) {
            zip.putNextEntry(new JarEntry("plugin.yml"));
            String text = "name: " + name + "\nversion: '" + version + "'\nmain: " + main + "\n";
            zip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    private static byte[] sign(byte[] bytes, KeyPair keys) throws Exception {
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(keys.getPrivate());
        signer.update(bytes);
        return signer.sign();
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private boolean trusted() {
        return verifier.verify(NAME, VERSION, jar);
    }

    @Test
    void labelsOnlyTheCorrectSignedBytesAndIdentity() throws Exception {
        assertFalse(trusted());
        Files.write(sidecar, signature);
        assertTrue(trusted());
        assertFalse(verifier.verify("IruixosCourier", VERSION, jar));
        assertFalse(verifier.verify(NAME, "0.1.2", jar));
        for (var other : List.of(jar("Other", VERSION, MAIN), jar(NAME, VERSION, "Other"),
                jar(NAME, "0.1.0", MAIN), new byte[15])) {
            Files.write(jar, other);
            Files.write(sidecar, sign(other, key));
            assertFalse(trusted());
        }
    }

    @Test
    void doesNotTrustAPluginSuppliedKeyOrAnotherPluginsSignature() throws Exception {
        var other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.write(sidecar, sign(bytes, other));
        Files.write(plugins.resolve(NAME + ".pem"), other.getPublic().getEncoded());
        pins.setProperty("key.Other", Base64.getEncoder().encodeToString(other.getPublic().getEncoded()));
        assertFalse(trusted());
        Files.write(sidecar, signature);
        bytes[bytes.length - 1]++;
        Files.write(jar, bytes);
        assertFalse(trusted());
    }

    @Test
    void absentOrInvalidSidecarsCannotBypassVerification() throws Exception {
        pins.setProperty("legacy." + NAME + "." + VERSION, hash(bytes));
        assertTrue(trusted());
        pins.setProperty("signature." + NAME + "." + VERSION, Base64.getEncoder().encodeToString(signature));
        for (int size : List.of(0, 1, 63, 64, 65, 65536)) {
            Files.write(sidecar, new byte[size]);
            assertFalse(trusted());
        }
        Files.delete(sidecar);
        Files.createSymbolicLink(sidecar, Files.write(plugins.resolve("untrusted"), signature));
        assertFalse(trusted());
        Files.delete(sidecar);
        Files.createDirectory(sidecar);
        assertFalse(trusted());
    }

    @Test
    void courierCacheIsContentAddressedAndStillRequiresThePinnedKey() throws Exception {
        var cache = Files.createDirectories(plugins.resolve("iruixosCourier/signatures"));
        Files.write(cache.resolve("wrong.sig"), signature);
        assertFalse(trusted());
        var receipt = Files.write(cache.resolve(hash(bytes) + ".sig"), signature);
        assertTrue(trusted());
        Files.write(receipt, new byte[64]);
        assertFalse(trusted());
        Files.write(receipt, signature);
        Files.move(cache, plugins.resolve("external"));
        Files.createSymbolicLink(cache, plugins.resolve("external"));
        assertFalse(trusted());
    }

    @Test
    void bundledSignaturesAreVerifiedRatherThanMatchingTheVersionAlone() throws Exception {
        String id = "signature." + NAME + "." + VERSION;
        pins.setProperty(id, Base64.getEncoder().encodeToString(signature));
        assertTrue(trusted());
        pins.setProperty(id, "bad encoding");
        assertFalse(trusted());
        pins.setProperty(id, Base64.getEncoder().encodeToString(signature));
        Files.write(jar, jar(NAME, "0.1.0", MAIN));
        assertFalse(trusted());
    }

    @Test
    void unsignedLegacyBuildRequiresTheExactNameVersionAndHash() throws Exception {
        String name = "Superintendent";
        String version = "0.1.0-dev.3";
        String main = "com.iruixos.superintendent.SuperintendentPlugin";
        pins.setProperty("main." + name, main);
        byte[] trusted = jar(name, version, main);
        pins.setProperty("legacy." + name + "." + version, hash(trusted));
        assertFalse(verifier.verify(name, version, jar));
        Files.write(jar, trusted);
        assertTrue(verifier.verify(name, version, jar));
        assertFalse(verifier.verify(name, "0.1.0-dev.4", jar));
        assertFalse(verifier.verify(NAME, version, jar));
        trusted[0]++;
        Files.write(jar, trusted);
        assertFalse(verifier.verify(name, version, jar));
    }

    @Test
    void onlyTopLevelJarsAndTheOriginalOfAPaperRemapQualify() throws Exception {
        Files.write(sidecar, signature);
        var remap = Files.createDirectory(plugins.resolve(".paper-remapped"));
        var copy = Files.write(remap.resolve(jar.getFileName()), new byte[3]);
        assertTrue(verifier.verify(NAME, VERSION, copy));
        var elsewhere = Files.createDirectory(plugins.resolve("update"));
        var queued = Files.write(elsewhere.resolve(jar.getFileName()), bytes);
        Files.write(elsewhere.resolve(sidecar.getFileName()), signature);
        assertFalse(verifier.verify(NAME, VERSION, queued));
        assertFalse(verifier.verify(NAME, VERSION, elsewhere.resolve("..").resolve(jar.getFileName())));
        Files.delete(jar);
        assertFalse(verifier.verify(NAME, VERSION, copy));
        Files.createSymbolicLink(jar, queued);
        assertFalse(trusted());
        assertFalse(verifier.verify(NAME, VERSION, copy));
    }

    @Test
    void verifiesOnceOffThreadAndNeverTransfersAResultToANewInstance() {
        var first = mock(Plugin.class, RETURNS_DEEP_STUBS);
        var replacement = mock(Plugin.class, RETURNS_DEEP_STUBS);
        for (var plugin : List.of(first, replacement)) {
            when(plugin.getName()).thenReturn(NAME);
            when(plugin.getPluginMeta().getMainClass()).thenReturn(plugin.getClass().getName());
            when(plugin.getPluginMeta().getVersion()).thenReturn(VERSION);
        }
        var queue = new ArrayDeque<Runnable>();
        var observed = spy(new PluginSignatures(plugins, pins, queue::add));
        doReturn(true).when(observed).verify(eq(NAME), eq(VERSION), any(Path.class));
        observed.observe(first);
        assertTrue(queue.isEmpty(), "wrong main class");
        pins.setProperty("main." + NAME, first.getClass().getName());
        observed.observe(first);
        observed.observe(first);
        assertEquals(1, queue.size());
        assertFalse(observed.verified(first));
        queue.remove().run();
        assertTrue(observed.verified(first));
        assertFalse(observed.verified(replacement));
        observed.observe(replacement);
        assertFalse(observed.verified(first));
        assertFalse(observed.verified(replacement));
        queue.remove().run();
        assertTrue(observed.verified(replacement));
    }

    @Test
    void shippedKeysAreDistinctAndSuperintendentRetainsOnlyItsThreeLegacyBuilds() throws Exception {
        var shipped = new Properties();
        try (var input = PluginSignatures.class.getResourceAsStream("plugin-signatures.properties")) {
            assertNotNull(input);
            shipped.load(input);
        }
        var keys = new HashSet<>();
        for (var name : List.of("Duskweaver", "MarkAndMantle", "Nexora", "Reapwright",
                "Superintendent", "VanillaPlusSuite", "WayBridge", NAME)) {
            assertTrue(shipped.getProperty("main." + name).startsWith("com.iruixos."));
            byte[] data = Base64.getDecoder().decode(shipped.getProperty("key." + name));
            assertTrue(keys.add(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(data))));
        }
        assertEquals(MAIN, shipped.getProperty("main." + NAME));
        assertEquals("com.iruixos.superintendent.SuperintendentPlugin", shipped.getProperty("main.Superintendent"));
        assertNotNull(shipped.getProperty("signature.Superintendent.0.1.0"));
        assertNotNull(shipped.getProperty("signature.iruixosCourier.0.1.2"));
        var legacy = shipped.stringPropertyNames().stream()
                .filter(key -> key.startsWith("legacy.Superintendent.")).sorted().toList();
        assertEquals(List.of("legacy.Superintendent.0.1.0-dev.1", "legacy.Superintendent.0.1.0-dev.2",
                "legacy.Superintendent.0.1.0-dev.3"), legacy);
        for (var property : shipped.stringPropertyNames()) {
            if (property.startsWith("legacy.")) assertTrue(shipped.getProperty(property).matches("[0-9a-f]{64}"));
            if (property.startsWith("signature.")) {
                assertEquals(64, Base64.getDecoder().decode(shipped.getProperty(property)).length);
                assertFalse(shipped.containsKey(property.replace("signature.", "legacy.")));
            }
        }
    }
}
