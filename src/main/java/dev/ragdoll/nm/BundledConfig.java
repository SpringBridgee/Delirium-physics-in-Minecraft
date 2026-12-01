package dev.ragdoll.nm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A player's private build of the mod may carry their own config folder inside the jar (`private-config/`, listed in
 * `private-config/index.txt`, one path per line). On start the files missing from the config folder are written
 * there. Config/data files are never overwritten; explicitly listed, hash-matched old native libraries
 * may be backed up and upgraded before loading. The public jar has no such folder, so this does nothing there.
 * Such a jar holds GTA IV data from the player's own copy: local use only, never shared.
 */
public final class BundledConfig {
    private BundledConfig() {}

    static final String ROOT = "private-config/";

    /** The paths written into `configDir`, empty when the jar carries no config or nothing was missing. */
    public static List<String> restore(Path configDir, ClassLoader loader) throws IOException {
        List<String> written = new ArrayList<>();
        InputStream index = loader.getResourceAsStream(ROOT + "index.txt");
        if (index == null) return written;
        List<String> entries = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                line = line.strip();
                if (!line.isEmpty()) entries.add(line);
            }
        }
        Path root = configDir.toAbsolutePath().normalize();
        for (String entry : entries) {
            Path target = root.resolve(entry).normalize();
            if (!target.startsWith(root) || target.equals(root)) throw new IOException("bad bundled config path: " + entry);
        }
        upgradeNative(root, loader, written);
        for (String entry : entries) {
            Path target = root.resolve(entry).normalize();
            if (Files.exists(target)) continue;
            try (InputStream data = loader.getResourceAsStream(ROOT + entry)) {
                if (data == null) throw new IOException("bundled config file missing from the jar: " + entry);
                Files.createDirectories(target.getParent());
                Path partial = target.resolveSibling(target.getFileName() + ".part");
                Files.copy(data, partial, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(partial, target);
            }
            written.add(entry);
        }
        return written;
    }

    /** Manifest: DLL filename, old SHA-256, bundled SHA-256. Unknown user libraries stay untouched. */
    private static void upgradeNative(Path root,ClassLoader loader,List<String> written) throws IOException {
        InputStream manifest=loader.getResourceAsStream(ROOT+"native-upgrades.txt");
        if(manifest==null)return;
        try(var reader=new BufferedReader(new InputStreamReader(manifest,StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;) {
                line = line.strip();
                if(line.isEmpty() || line.startsWith("#"))continue;
                String[] fields=line.split("\\s+");
                if(fields.length!=3 || !fields[0].matches("[A-Za-z0-9_-]+\\.dll")
                        || !fields[1].matches("[a-fA-F0-9]{64}") || !fields[2].matches("[a-fA-F0-9]{64}"))
                    throw new IOException("Invalid native upgrade manifest");
                Path target=root.resolve(fields[0]);
                if (!Files.isRegularFile(target)) continue;
                byte[] installed = Files.readAllBytes(target);
                String oldHash = fields[1].toLowerCase(Locale.ROOT);
                if (!sha256(installed).equals(oldHash)) continue;
                byte[] replacement;
                try(InputStream data=loader.getResourceAsStream(ROOT+fields[0])) {
                    if(data==null)throw new IOException("Missing bundled native upgrade");
                    replacement=data.readAllBytes();
                }
                if(!sha256(replacement).equalsIgnoreCase(fields[2]))throw new IOException("Bundled native upgrade checksum mismatch");
                Path backup = target.resolveSibling(fields[0] + "." + oldHash + ".bak");
                if (!matchesHash(backup, oldHash)) replaceFile(backup, installed);
                if (!matchesHash(backup, oldHash)) throw new IOException("Native upgrade backup checksum mismatch");
                if (!matchesHash(target, oldHash)) continue;
                replaceFile(target, replacement);
                written.add(fields[0]);
            }
        }
    }

    private static boolean matchesHash(Path path, String hash) throws IOException {
        return Files.isRegularFile(path) && sha256(Files.readAllBytes(path)).equals(hash);
    }

    private static void replaceFile(Path path, byte[] data) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), "native-upgrade-", ".part");
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
    static String sha256(byte[] bytes) {
        try {return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
}
