package dev.ragdoll.nm;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Process-wide Delirium setup: loads the SDK library, unlocks it with the player's own GTA IV,
 * loads the exported character / build / task tuning and fits the body to the Minecraft biped.
 * Nothing from GTA IV ships with the mod: every path points at the player's own files.
 */
public final class NmSystem {
    public final NmLib lib;
    public final boolean detachedContactsSupported;
    public final Pointer baseBuild;
    /** The body fitted to the Minecraft biped's bones. */
    public final Pointer build;
    public final float scale;
    private final FittedBody adult;
    private FittedBody baby;
    public final int[] map;
    public final int[] parents = McRig.PARENT.clone();
    public final Path dir;

    record PartShape(double radius, double halfLength, double inverseMass, double inverseInertia) {}
    record FittedBody(Pointer build, float scale, PartShape[] contactShapes, double inverseBodyMass) {}

    private static NmSystem instance;
    private static String failure;

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("activeragdoll");
    /** Delirium's numbers, exported once from the player's own GTAIV.exe: local use only, never shared. */
    public static final String NUMBERS_FILE = "numbers.kv";

    /** A numbers file (its "DKV1" tag) rather than a game folder or program. */
    static boolean isNumbersFile(Path p) {
        if (!Files.isRegularFile(p)) return false;
        try (InputStream in = Files.newInputStream(p)) {
            byte[] tag = in.readNBytes(4);
            return tag.length == 4 && tag[0] == 'D' && tag[1] == 'K' && tag[2] == 'V' && tag[3] == '1';
        } catch (IOException e) {
            return false;
        }
    }

    /** Unlocked from the game: keeps a numbers file beside the exported files (once), so the game can go later. */
    private void exportNumbers(Path numbers) {
        if (Files.exists(numbers)) return;
        try {
            if (lib.nm_export_numbers(utf8(numbers.toString())) == 0)
                LOG.info("Exported Delirium's numbers to {}: set gta=nm/{} to run without GTA IV (local use only, never share it)", numbers, NUMBERS_FILE);
            else LOG.warn("Couldn't export Delirium's numbers to {}: {}", numbers, lastError());
        } catch (UnsatisfiedLinkError e) {
            // the upstream release library: it only reads the game
        }
    }

    public static synchronized NmSystem get(Path configDir) {
        if (instance != null || failure != null) return instance;
        try {
            instance = new NmSystem(configDir);
        } catch (Throwable t) {
            failure = t.toString();
            throw t instanceof RuntimeException re ? re : new IllegalStateException(t);
        }
        return instance;
    }

    public static String failure() { return failure; }

    private NmSystem(Path configDir) throws IOException {
        this.dir = configDir;
        java.util.List<String> restored = BundledConfig.restore(configDir, NmSystem.class.getClassLoader());
        if (!restored.isEmpty()) LOG.info("Wrote {} file(s) from this private jar into {}: {}", restored.size(), configDir, restored);
        Properties p = new Properties();
        Path props = configDir.resolve("activeragdoll.properties");
        if (Files.exists(props)) try (InputStream in = Files.newInputStream(props)) { p.load(in); }
        Path libPath = configDir.resolve(p.getProperty("library", "delirium_physics.dll")).toAbsolutePath();
        Path nmDir = configDir.resolve(p.getProperty("nm", "nm"));
        // `gta` is your GTA IV folder, its GTAIV.exe, or the numbers file exported once from it (nm/numbers.kv).
        // A relative path is taken from this config folder (keeps non-ASCII folder names out of the file);
        // left empty, nm/numbers.kv is used when it's there.
        Path numbers = nmDir.resolve(NUMBERS_FILE).toAbsolutePath();
        String gtaProp = p.getProperty("gta", "").trim();
        Path gtaPath = gtaProp.isEmpty() ? (Files.isRegularFile(numbers) ? numbers : null) : configDir.resolve(gtaProp).toAbsolutePath();
        if (gtaPath == null) throw new IllegalStateException("Set gta= in " + props
                + " to your GTA IV folder (the one with GTAIV.exe in it), or put nm/" + NUMBERS_FILE + " exported from it in " + nmDir);
        String gta = gtaPath.toString();
        boolean fromNumbersFile = isNumbersFile(gtaPath);
        if (!Files.exists(libPath)) throw new IllegalStateException("Delirium library not found: " + libPath);
        // the SDK takes UTF-8 paths (JNA's default is the system code page: GBK breaks Chinese folder names)
        lib = Native.load(libPath.toString(), NmLib.class, java.util.Map.of(com.sun.jna.Library.OPTION_STRING_ENCODING, "UTF-8"));
        boolean supported;
        try { supported=lib.nm_detached_contacts_supported()==1; } catch(UnsatisfiedLinkError e) { supported=false; }
        detachedContactsSupported=supported;
        lib.nm_crash_report(utf8(configDir.toAbsolutePath().toString()));
        int unlocked = lib.nm_unlock(utf8(gta));
        if (unlocked != 0 && fromNumbersFile) throw new IllegalStateException("nm_unlock " + gta + ": " + lastError()
                + " (a numbers file needs the Delirium SDK built with nm_export_numbers; the upstream release library only reads"
                + " GTAIV.exe: set gta= to your GTA IV folder instead)");
        check(unlocked, "nm_unlock (your GTA IV folder or nm/" + NUMBERS_FILE + ": " + gta + ")");
        if (fromNumbersFile) LOG.info("Delirium numbers read from {} (no GTA IV install needed)", gta);
        else exportNumbers(numbers);
        check(lib.nm_init(utf8(nmDir.resolve("character.xrt").toAbsolutePath().toString())), "nm_init character.xrt");
        check(lib.nm_load_task_params(utf8(nmDir.resolve("taskparams.txt").toAbsolutePath().toString())), "nm_load_task_params");
        // the Playroom's choice: a pushed body keeps stepping as long as it takes instead of giving up
        // after the game's step count (a long stagger rather than a sudden drop)
        lib.nm_set_step_limit(0);
        // Minecraft decides whether a head hit kills the host. Dummies have no vanilla health.
        lib.nm_set_headshot_kills(0);
        lib.nm_tune_file(utf8(configDir.resolve("tune.txt").toAbsolutePath().toString()));
        baseBuild = lib.nm_build_load(utf8(nmDir.resolve("build.txt").toAbsolutePath().toString()));
        if (baseBuild == null) throw new IllegalStateException("nm_build_load: " + lastError());

        // map our bones to NM parts by name, then let nm_rig_joints fill knees/spine/neck/clavicles
        int[] m = new int[McRig.BONES];
        for (int b = 0; b < McRig.BONES; b++) m[b] = lib.nm_rig_part_for_name(McRig.NAMES[b]);
        m[McRig.HIPS] = 0;
        float[] rest = McRig.bindPositions();
        float[] joints = new float[21 * 3];
        check(lib.nm_rig_joints(McRig.BONES, parents, rest, m, joints), "nm_rig_joints");
        map = m;
        Pointer fitted = lib.nm_build_fit_sized(baseBuild, joints, 2 /* NM_SIZE_AUTO */);
        if (fitted == null) throw new IllegalStateException("nm_build_fit_sized: " + lastError());
        build = fitted;
        scale = lib.nm_build_get_scale(build);
        // the Minecraft head is a 0.5 block cube, twice a person's: a bigger, higher head capsule
        lib.nm_build_set_head(build, 0.06f * scale, 1.9f);
        adult = fittedBody(build, scale, BipedSize.ADULT);
        // a Minecraft body isn't shaped like the game man (short legs, big head): search the game's own
        // balance settings for ones it stands with (cached in tune.txt after the first run)
        long t0 = System.nanoTime();
        tuneResult = lib.nm_build_tune(build, 64);
        tuneMillis = (System.nanoTime() - t0) / 1_000_000;
        // GTA IV's get-up animations exported from the player's game (tools/getup-export); our own
        // keyframes when the file isn't there
        clips = GetUpClips.load(nmDir.resolve("getup.txt"));
    }

    synchronized FittedBody body(BipedSize size) {
        if (size == BipedSize.ADULT) return adult;
        if (baby == null) {
            float[] joints = new float[21 * 3];
            float[] rest = McRig.bindPositions();
            for (int i = 0; i < rest.length; i++) rest[i] *= (float) size.body;
            check(lib.nm_rig_joints(McRig.BONES, parents, rest, map.clone(), joints), "map baby zombie joints");
            Pointer fitted = lib.nm_build_fit_sized(baseBuild, joints, 2 /* NM_SIZE_AUTO */);
            if (fitted == null) throw new IllegalStateException("fit baby zombie body: " + lastError());
            try {
                float fittedScale = lib.nm_build_get_scale(fitted);
                float headRatio = (float) (size.part(Skeleton.HEAD) / size.body);
                check(lib.nm_build_set_head(fitted, 0.06f * fittedScale * headRatio, 1.9f * headRatio), "fit baby head");
                check(lib.nm_build_tune(fitted, 64), "tune baby balance");
                baby = fittedBody(fitted, fittedScale, size);
            } catch (RuntimeException e) {
                lib.nm_build_destroy(fitted);
                throw e;
            }
        }
        return baby;
    }

    private FittedBody fittedBody(Pointer build, float scale, BipedSize size) {
        int count = check(lib.nm_build_part_count(build), "body part count");
        PartShape[] shapes = new PartShape[count];
        float[] mass = new float[1], radius = new float[1], halfLength = new float[1];
        for (int i = 0; i < count; i++) {
            check(lib.nm_build_part_info(build, i, mass, radius, halfLength, null), "body part shape");
            // Pad narrow hands and feet toward Minecraft's visible block-shaped limbs.
            double r = Math.max(0.085 * size.body, radius[0] * scale);
            double h = halfLength[0] * scale;
            double inverseMass = 1 / (mass[0] * Math.pow(scale, 3));
            // The contact torque normal to the capsule's long axis uses its cross-sectional inertia.
            double inverseInertia = inverseMass / (0.4 * r * r + h * h / 3);
            shapes[i] = new PartShape(r, h, inverseMass, inverseInertia);
        }
        return new FittedBody(build, scale, shapes, 1.0 / lib.nm_build_get_weight(build));
    }

    /** GTA IV's get-up clips on our rig, or null. */
    public final GetUpClips clips;

    /** nm_build_tune: how many of its 3 push tests the tuned body stands through (0-3). */
    public int tuneResult;
    public long tuneMillis;

    public String rigReport() {
        byte[] buf = new byte[4096];
        int n = lib.nm_rig_check(McRig.BONES, parents, McRig.bindPositions(), map, buf, buf.length);
        return n + " problem(s): " + cstr(buf);
    }

    public String lastError() {
        byte[] buf = new byte[1024];
        lib.nm_last_error(buf, buf.length);
        return cstr(buf);
    }

    public int check(int rc, String what) {
        if (rc < 0) throw new IllegalStateException(what + " failed (" + rc + "): " + lastError());
        return rc;
    }

    /** NUL terminated UTF-8 (the SDK's paths are UTF-8). */
    public static byte[] utf8(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        return java.util.Arrays.copyOf(b, b.length + 1);
    }

    public static String cstr(byte[] b) {
        int n = 0;
        while (n < b.length && b[n] != 0) n++;
        return new String(b, 0, n, StandardCharsets.UTF_8);
    }
}
