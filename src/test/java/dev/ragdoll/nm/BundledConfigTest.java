package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

class BundledConfigTest {
    @Test void upgradesOnlyKnownNativeWithBackup() throws IOException {
        Path jar=jarRoot("delirium_physics.dll\n","delirium_physics.dll");
        Path config=Files.createTempDirectory("native-upgrade");
        try {
            byte[] old="old native".getBytes(StandardCharsets.UTF_8);
            byte[] replacement=Files.readAllBytes(jar.resolve("private-config/delirium_physics.dll"));
            String hash=BundledConfig.sha256(old);
            Files.writeString(jar.resolve("private-config/native-upgrades.txt"),"delirium_physics.dll "+hash+" "+BundledConfig.sha256(replacement));
            Path dll=config.resolve("delirium_physics.dll");Files.write(dll,old);
            Path backup = config.resolve("delirium_physics.dll." + hash + ".bak");
            Files.writeString(backup, "interrupted backup");
            org.junit.jupiter.api.Assertions.assertEquals(List.of("delirium_physics.dll"),BundledConfig.restore(config,loader(jar)));
            org.junit.jupiter.api.Assertions.assertArrayEquals(replacement,Files.readAllBytes(dll));
            org.junit.jupiter.api.Assertions.assertArrayEquals(old,Files.readAllBytes(backup));
            org.junit.jupiter.api.Assertions.assertTrue(BundledConfig.restore(config,loader(jar)).isEmpty());
            Files.writeString(dll,"custom native");
            org.junit.jupiter.api.Assertions.assertTrue(BundledConfig.restore(config,loader(jar)).isEmpty());
            org.junit.jupiter.api.Assertions.assertEquals("custom native",Files.readString(dll));
        } finally {delete(jar);delete(config);}
    }

    @Test void refusesCorruptNativeUpgradeBeforeReplacingFile() throws IOException {
        Path jar=jarRoot("delirium_physics.dll\n","delirium_physics.dll");
        Path config=Files.createTempDirectory("native-corrupt");
        try {
            byte[] old="old".getBytes(StandardCharsets.UTF_8);
            Files.write(config.resolve("delirium_physics.dll"),old);
            Files.writeString(jar.resolve("private-config/native-upgrades.txt"),"delirium_physics.dll "+BundledConfig.sha256(old)+" "+"0".repeat(64));
            org.junit.jupiter.api.Assertions.assertThrows(IOException.class,()->BundledConfig.restore(config,loader(jar)));
            org.junit.jupiter.api.Assertions.assertArrayEquals(old,Files.readAllBytes(config.resolve("delirium_physics.dll")));
        } finally {delete(jar);delete(config);}
    }
    static Path jarRoot(String index, String... files) throws IOException {
        Path root = Files.createTempDirectory("bundled-jar");
        Path cfg = root.resolve("private-config");
        Files.createDirectories(cfg.resolve("nm"));
        Files.writeString(cfg.resolve("index.txt"), index, StandardCharsets.UTF_8);
        for (String f : files) Files.writeString(cfg.resolve(f), "from jar: " + f, StandardCharsets.UTF_8);
        return root;
    }

    static ClassLoader loader(Path root) throws IOException {
        return new URLClassLoader(new URL[]{root.toUri().toURL()}, null);
    }

    static void delete(Path p) throws IOException {
        try (var s = Files.walk(p)) {
            for (Path x : s.sorted(Comparator.reverseOrder()).toList()) Files.delete(x);
        }
    }

    @Test
    void writesOnlyMissingFiles() throws IOException {
        Path jar = jarRoot("a.properties\nnm/b.txt\n\n", "a.properties", "nm/b.txt");
        Path config = Files.createTempDirectory("config");
        try {
            Files.writeString(config.resolve("a.properties"), "mine", StandardCharsets.UTF_8);
            List<String> written = BundledConfig.restore(config.resolve("."), loader(jar));
            if (!written.equals(List.of("nm/b.txt"))) throw new AssertionError("wrote " + written);
            if (!Files.readString(config.resolve("a.properties")).equals("mine")) throw new AssertionError("overwrote a player's file");
            if (!Files.readString(config.resolve("nm/b.txt")).equals("from jar: nm/b.txt")) throw new AssertionError("wrong content");
            if (!BundledConfig.restore(config, loader(jar)).isEmpty()) throw new AssertionError("wrote again on the second start");
        } finally {
            delete(jar);
            delete(config);
        }
    }

    @Test
    void publicJarDoesNothing() throws IOException {
        Path empty = Files.createTempDirectory("public-jar");
        Path config = empty.resolve("config");
        try {
            if (!BundledConfig.restore(config, loader(empty)).isEmpty() || Files.exists(config)) {
                throw new AssertionError("a jar without private-config wrote something");
            }
        } finally {
            delete(empty);
        }
    }

    @Test
    void refusesPathsOutsideTheConfigFolder() throws IOException {
        Path jar = jarRoot("../escape.txt\n");
        Path config = Files.createTempDirectory("config");
        try {
            BundledConfig.restore(config, loader(jar));
            throw new AssertionError("accepted ../escape.txt");
        } catch (IOException expected) {
            if (Files.exists(config.getParent().resolve("escape.txt"))) throw new AssertionError("wrote outside the config folder");
        } finally {
            delete(jar);
            delete(config);
        }
    }
}
