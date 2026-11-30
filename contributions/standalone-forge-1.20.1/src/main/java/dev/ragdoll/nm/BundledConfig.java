package dev.ragdoll.nm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;

public final class BundledConfig {
   static final String ROOT = "private-config/";
   private static final String PREVIOUS_TASK_PARAMS_SHA256 = "7194df40e0ff109f449f261f9088b5a47995eccb312d3b75f5c93268b32661b5";
   private static final String SHORT_WOUND_REACTION_SHA256 = "7570cf00e00dc9e4c944ea0a74612cba91e4e7e0d84b660dae8a62aaebd60dff";

   private BundledConfig() {
   }

   public static List<String> restore(Path configDir, ClassLoader loader) throws IOException {
      List<String> written = new ArrayList<>();
      InputStream index = loader.getResourceAsStream("private-config/index.txt");
      if (index == null) {
         return written;
      } else {
         List<String> entries = new ArrayList<>();

         String line;
         try (BufferedReader in = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8))) {
            while ((line = in.readLine()) != null) {
               line = line.strip();
               if (!line.isEmpty()) {
                  entries.add(line);
               }
            }
         }

         Path var16 = configDir.toAbsolutePath().normalize();

         for (String entry : entries) {
            Path target = var16.resolve(entry).normalize();
            if (!target.startsWith(var16) || target.equals(var16)) {
               throw new IOException("bad bundled config path: " + entry);
            }

            boolean updateUnmodifiedTaskParams = false;
            if (entry.equals("nm/taskparams.txt") && Files.isRegularFile(target)) {
               String digest = sha256(target);
               updateUnmodifiedTaskParams = digest.equals(PREVIOUS_TASK_PARAMS_SHA256) || digest.equals(SHORT_WOUND_REACTION_SHA256);
            }
            if (!Files.exists(target) || updateUnmodifiedTaskParams) {
               try (InputStream data = loader.getResourceAsStream("private-config/" + entry)) {
                  if (data == null) {
                     throw new IOException("bundled config file missing from the jar: " + entry);
                  }

                  Files.createDirectories(target.getParent());
                  Path partial = target.resolveSibling(target.getFileName() + ".part");
                  Files.copy(data, partial, StandardCopyOption.REPLACE_EXISTING);
                  Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
               }

               written.add(entry);
            }
         }

         return written;
      }
   }

   private static String sha256(Path file) throws IOException {
      try {
         MessageDigest digest = MessageDigest.getInstance("SHA-256");
         digest.update(Files.readAllBytes(file));
         return HexFormat.of().formatHex(digest.digest());
      } catch (NoSuchAlgorithmException e) {
         throw new IllegalStateException("SHA-256 is unavailable", e);
      }
   }
}
