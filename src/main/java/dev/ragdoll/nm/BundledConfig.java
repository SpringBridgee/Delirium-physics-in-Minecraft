package dev.ragdoll.nm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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
        upgradeNative(root,loader,written);
        for (String entry : entries) {
            Path target = root.resolve(entry).normalize();
            if (!target.startsWith(root) || target.equals(root)) throw new IOException("bad bundled config path: " + entry);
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
                if(line.isBlank() || line.startsWith("#"))continue;
                String[] fields=line.strip().split("\\s+");
                if(fields.length!=3 || !fields[0].matches("[A-Za-z0-9_-]+\\.dll")
                        || !fields[1].matches("[a-fA-F0-9]{64}") || !fields[2].matches("[a-fA-F0-9]{64}"))
                    throw new IOException("Invalid native upgrade manifest");
                Path target=root.resolve(fields[0]);
                if(!Files.isRegularFile(target) || !sha256(Files.readAllBytes(target)).equalsIgnoreCase(fields[1]))continue;
                byte[] replacement;
                try(InputStream data=loader.getResourceAsStream(ROOT+fields[0])) {
                    if(data==null)throw new IOException("Missing bundled native upgrade");
                    replacement=data.readAllBytes();
                }
                if(!sha256(replacement).equalsIgnoreCase(fields[2]))throw new IOException("Bundled native upgrade checksum mismatch");
                Path backup=target.resolveSibling(fields[0]+"."+fields[1].toLowerCase(java.util.Locale.ROOT)+".bak");
                if(!Files.exists(backup))Files.copy(target,backup);
                Path temp=Files.createTempFile(root,"native-upgrade-",".part");
                try {
                    Files.write(temp,replacement);
                    try {Files.move(temp,target,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
                    catch(java.nio.file.AtomicMoveNotSupportedException e) {Files.move(temp,target,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
                } finally {Files.deleteIfExists(temp);}
                written.add(fields[0]);
            }
        }
    }
    static String sha256(byte[] bytes) {
        try {return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
}
