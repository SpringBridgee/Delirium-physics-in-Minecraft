package dev.ragdoll.nm;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class NmSystem {
   public final NmLib lib;
   public final Pointer baseBuild;
   public final Pointer build;
   public final float scale;
   final NmSystem.PartShape[] contactShapes;
   final double inverseBodyMass;
   public final int[] map;
   public final int[] parents = (int[])McRig.PARENT.clone();
   public final Path dir;
   private static NmSystem instance;
   private static String failure;
   private static final Logger LOG = LoggerFactory.getLogger("activeragdoll");
   public static final String NUMBERS_FILE = "numbers.kv";
   public final GetUpClips clips;
   public int tuneResult;
   public long tuneMillis;

   static boolean isNumbersFile(Path p) {
      if (!Files.isRegularFile(p)) {
         return false;
      } else {
         try {
            boolean var3;
            try (InputStream in = Files.newInputStream(p)) {
               byte[] tag = in.readNBytes(4);
               var3 = tag.length == 4 && tag[0] == 68 && tag[1] == 75 && tag[2] == 86 && tag[3] == 49;
            }

            return var3;
         } catch (IOException var6) {
            return false;
         }
      }
   }

   private void exportNumbers(Path numbers) {
      if (!Files.exists(numbers)) {
         try {
            if (this.lib.nm_export_numbers(utf8(numbers.toString())) == 0) {
               LOG.info("Exported Delirium's numbers to {}: set gta=nm/{} to run without GTA IV (local use only, never share it)", numbers, "numbers.kv");
            } else {
               LOG.warn("Couldn't export Delirium's numbers to {}: {}", numbers, this.lastError());
            }
         } catch (UnsatisfiedLinkError var3) {
         }
      }
   }

   public static synchronized NmSystem get(Path configDir) {
      if (instance == null && failure == null) {
         try {
            instance = new NmSystem(configDir);
         } catch (Throwable var3) {
            failure = var3.toString();
            throw var3 instanceof RuntimeException re ? re : new IllegalStateException(var3);
         }

         return instance;
      } else {
         return instance;
      }
   }

   public static String failure() {
      return failure;
   }

   private NmSystem(Path configDir) throws IOException {
      this.dir = configDir;
      List<String> restored = BundledConfig.restore(configDir, NmSystem.class.getClassLoader());
      if (!restored.isEmpty()) {
         LOG.info("Wrote {} file(s) from this private jar into {}: {}", new Object[]{restored.size(), configDir, restored});
      }

      Properties p = new Properties();
      Path props = configDir.resolve("activeragdoll.properties");
      if (Files.exists(props)) {
         try (InputStream in = Files.newInputStream(props)) {
            p.load(in);
         }
      }

      Path libPath = configDir.resolve(p.getProperty("library", "delirium_physics.dll")).toAbsolutePath();
      Path nmDir = configDir.resolve(p.getProperty("nm", "nm"));
      Path numbers = nmDir.resolve("numbers.kv").toAbsolutePath();
      String gtaProp = p.getProperty("gta", "").trim();
      Path gtaPath = gtaProp.isEmpty() ? (Files.isRegularFile(numbers) ? numbers : null) : configDir.resolve(gtaProp).toAbsolutePath();
      if (gtaPath == null) {
         throw new IllegalStateException(
            "Set gta= in " + props + " to your GTA IV folder (the one with GTAIV.exe in it), or put nm/numbers.kv exported from it in " + nmDir
         );
      } else {
         String gta = gtaPath.toString();
         boolean fromNumbersFile = isNumbersFile(gtaPath);
         if (!Files.exists(libPath)) {
            throw new IllegalStateException("Delirium library not found: " + libPath);
         } else {
            this.lib = (NmLib)Native.load(libPath.toString(), NmLib.class, Map.of("string-encoding", "UTF-8"));
            this.lib.nm_crash_report(utf8(configDir.toAbsolutePath().toString()));
            int unlocked = this.lib.nm_unlock(utf8(gta));
            if (unlocked != 0 && fromNumbersFile) {
               throw new IllegalStateException(
                  "nm_unlock "
                     + gta
                     + ": "
                     + this.lastError()
                     + " (a numbers file needs the Delirium SDK built with nm_export_numbers; the upstream release library only reads GTAIV.exe: set gta= to your GTA IV folder instead)"
               );
            } else {
               this.check(unlocked, "nm_unlock (your GTA IV folder or nm/numbers.kv: " + gta + ")");
               if (fromNumbersFile) {
                  LOG.info("Delirium numbers read from {} (no GTA IV install needed)", gta);
               } else {
                  this.exportNumbers(numbers);
               }

               this.check(this.lib.nm_init(utf8(nmDir.resolve("character.xrt").toAbsolutePath().toString())), "nm_init character.xrt");
               this.check(this.lib.nm_load_task_params(utf8(nmDir.resolve("taskparams.txt").toAbsolutePath().toString())), "nm_load_task_params");
               this.lib.nm_set_step_limit(0);
               this.lib.nm_set_headshot_kills(0);
               this.lib.nm_tune_file(utf8(configDir.resolve("tune.txt").toAbsolutePath().toString()));
               this.baseBuild = this.lib.nm_build_load(utf8(nmDir.resolve("build.txt").toAbsolutePath().toString()));
               if (this.baseBuild == null) {
                  throw new IllegalStateException("nm_build_load: " + this.lastError());
               } else {
                  int[] m = new int[18];

                  for (int b = 0; b < 18; b++) {
                     m[b] = this.lib.nm_rig_part_for_name(McRig.NAMES[b]);
                  }

                  m[0] = 0;
                  float[] rest = McRig.bindPositions();
                  float[] joints = new float[63];
                  this.check(this.lib.nm_rig_joints(18, this.parents, rest, m, joints), "nm_rig_joints");
                  this.map = m;
                  Pointer fitted = this.lib.nm_build_fit_sized(this.baseBuild, joints, 2);
                  if (fitted == null) {
                     throw new IllegalStateException("nm_build_fit_sized: " + this.lastError());
                  } else {
                     this.build = fitted;
                     this.scale = this.lib.nm_build_get_scale(this.build);
                     this.lib.nm_build_set_head(this.build, 0.06F * this.scale, 1.9F);
                     this.contactShapes = this.loadContactShapes();
                     this.inverseBodyMass = 1.0 / this.lib.nm_build_get_weight(this.build);
                     long t0 = System.nanoTime();
                     this.tuneResult = this.lib.nm_build_tune(this.build, 64);
                     this.tuneMillis = (System.nanoTime() - t0) / 1000000L;
                     this.clips = GetUpClips.load(nmDir.resolve("getup.txt"));
                  }
               }
            }
         }
      }
   }

   private NmSystem.PartShape[] loadContactShapes() {
      int count = this.check(this.lib.nm_build_part_count(this.build), "body part count");
      NmSystem.PartShape[] shapes = new NmSystem.PartShape[count];
      float[] mass = new float[1];
      float[] radius = new float[1];
      float[] halfLength = new float[1];

      for (int i = 0; i < count; i++) {
         this.check(this.lib.nm_build_part_info(this.build, i, mass, radius, halfLength, null), "body part shape");
         double r = Math.max(0.085, (double)(radius[0] * this.scale));
         double h = halfLength[0] * this.scale;
         double inverseMass = 1.0 / (mass[0] * Math.pow(this.scale, 3.0));
         double inverseInertia = inverseMass / (0.4 * r * r + h * h / 3.0);
         shapes[i] = new NmSystem.PartShape(r, h, inverseMass, inverseInertia);
      }

      return shapes;
   }

   public String rigReport() {
      byte[] buf = new byte[4096];
      int n = this.lib.nm_rig_check(18, this.parents, McRig.bindPositions(), this.map, buf, buf.length);
      return n + " problem(s): " + cstr(buf);
   }

   public String lastError() {
      byte[] buf = new byte[1024];
      this.lib.nm_last_error(buf, buf.length);
      return cstr(buf);
   }

   public int check(int rc, String what) {
      if (rc < 0) {
         throw new IllegalStateException(what + " failed (" + rc + "): " + this.lastError());
      } else {
         return rc;
      }
   }

   public static byte[] utf8(String s) {
      byte[] b = s.getBytes(StandardCharsets.UTF_8);
      return Arrays.copyOf(b, b.length + 1);
   }

   public static String cstr(byte[] b) {
      int n = 0;

      while (n < b.length && b[n] != 0) {
         n++;
      }

      return new String(b, 0, n, StandardCharsets.UTF_8);
   }

   record PartShape(double radius, double halfLength, double inverseMass, double inverseInertia) {
   }
}
