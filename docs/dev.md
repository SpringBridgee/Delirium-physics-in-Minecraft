# Developing for Minecraft 1.21.1

The `1.21.1` branch builds Active Ragdoll 0.4.3 for NeoForge 21.1.262 with ModDevGradle 2.0.152, Gradle 8.8 and JDK 21. The [Forge 1.20.1 branch](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/main) has its own build. The archived Fabric 1.20.1 build is isolated under `fabric/`.

## Build

Use a full JDK 21. On Windows, you can copy `tools/local.example.ps1` to `tools/local.ps1` and set `JAVA_HOME` and an optional `ACTIVERAGDOLL_GRADLE_HOME`. Keep machine-specific paths in that ignored file. From the root in PowerShell, run

```powershell
if (Test-Path .\tools\local.ps1) { . .\tools\local.ps1 }
if ($env:ACTIVERAGDOLL_GRADLE_HOME) { $env:GRADLE_USER_HOME = $env:ACTIVERAGDOLL_GRADLE_HOME }
$sdk = 'C:\sdk\active-ragdoll-forge-0.4.3.jar'
.\gradlew.bat build verifyPhysics "-PcowSdkJar=$sdk" --console=plain
```

The output is `neoforge/build/libs/active-ragdoll-neoforge-1.21.1-0.4.3.jar`. Both `assemble` and `check` run `verifyPublicJar`. This checks the bundled library and notices and rejects private files, additional binaries and GameTest fixtures. `build` also runs JUnit. `.\tools\build-neoforge.ps1` is a Windows shortcut. Only the explicit `-Install` option copies the JAR to `ACTIVERAGDOLL_NEOFORGE_MODS`.

The cow controller requires the newer SDK. Supply an existing public JAR containing the pinned DLL and its four notices with `-PcowSdkJar`. The [build](../neoforge/standalone-sdk.gradle) checks each hash before extracting those five resources. Alternatively, [build the native library](../native-patches/README.md) and use `-PcowSdkDll` together with the original 0.4.0 ZIP for the notices. The standalone ZIP alone predates cow support. Do not use a game profile as input. Pass the same SDK argument to each Gradle command below.

## Testing

Use Windows x64 and an x86-64-v3 processor with AVX2 and FMA for the bundled engine. Keep development worlds separate from play instances. `runClient` uses `neoforge/run/`. The [persistence fixture](persistence-acceptance.md) has a separate opt-in directory.

- `.\gradlew.bat test` runs the tests under `neoforge/src/test/` and `neoforge/src/bundledTest/`, including network codecs and SDK cache recovery.
- `verifyPhysics` runs the shared native tests with the standalone SDK. `verifyCoreIsolation` compiles the core without Minecraft or loader types.
- `runGameTestServer` uses `neoforge/run-test/` by default. Choose a fresh absolute folder with `-PgameTestDirectory=...`. The server generates a flat world and the test fixture fixes the time at night. The ten base namespaces run by default. To select them explicitly use

```powershell
$tests = 'activeragdoll,activeragdoll_equipment,activeragdoll_ascent,activeragdoll_swimming,activeragdoll_animation,activeragdoll_cleanup,activeragdoll_leads,activeragdoll_bloodflow,activeragdoll_recovery,activeragdoll_duel'
.\gradlew.bat runGameTestServer "-PcowSdkJar=$sdk" "-PgameTestNamespaces=$tests" --console=plain
```

For integration coverage, put the NeoForge 1.21.1 builds of **TaCZ 1.2.0-hotfix2**, **Hundred Years War 0.8.1r-fix2**, Better Combat 2.4.0, Player Animator 2.0.4 and Cloth Config 15.0.166 in the chosen test directory’s `mods/` subfolder. Run the extended suite separately.

```powershell
$full = "$tests,activeragdoll_tacz,activeragdoll_hyw,activeragdoll_hyw_bc,activeragdoll_bc"
$gameDir = Join-Path $PWD 'neoforge\build\integration-world'
.\gradlew.bat runGameTestServer "-PcowSdkJar=$sdk" "-PgameTestNamespaces=$full" "-PgameTestDirectory=$gameDir" --console=plain
```

The 0.4.3 base run has 173 tests. The extended run has 219, including the base cases. Better Mob Combat 1.3.4 is excluded from this setup. Its dedicated-server mixin loads a client animation class and its client upswing signature conflicts with Hundred Years War 0.8.1r-fix2. A selected integration requires its matching mods. Check the GameTest summary for zero failures. `failedRestorePreservesTheCorpseSnapshot` deliberately supplies a damaged snapshot and logs `Invalid full body snapshot`. A clean installation should report `Delirium Physics 100 ready (standalone`, `Rig check: 0 problem(s)` and `Get-up: CMU 140 (six takes)`.

The historical `.\tools\run-tests.ps1` runner uses the Fabric project and its external SDK loader. Set `ACTIVERAGDOLL_CONFIG` to an isolated test folder containing the matching DLL for that runner.

## Delirium SDK

- [Delirium Physics](https://github.com/PVCPC/delirium-physics) provides the C API in `crates/delirium-sdk/include/delirium_physics.h`. See [the patched SDK build](../native-patches/README.md) for the native additions. `NmLib.java` declares the functions used by the physics core.
- NeoForge 0.4.3 shares the cow-enabled SDK with Forge 0.4.3. The [public loader](../neoforge/src/bundled/java/dev/ragdoll/nm/SdkLibrary.java) extracts it offline to `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll`. It verifies the cache before loading, repairs a missing or damaged copy from the JAR and ignores `library=`. The optional exporter uses the same verified SDK in a separate library instance.
- The open profile initializes through `nm_build_standalone`. A complete local export uses the original loader. The SDK stores global state, so switching profiles requires a restart. Each profile has its own balance cache.
- Historical Fabric builds (`.\gradlew.bat -p fabric build -x test`) compile the [external SDK loader](../src/local/java/dev/ragdoll/nm/SdkLibrary.java). It resolves `library=` relative to the configuration directory and defaults to `delirium_physics.dll`. The published Fabric 0.3.1 release still needs its matching SDK and local export. Keep the two loaders in separate game directories.
- Pass native paths as UTF-8 byte arrays via `NmSystem.utf8`. JNA's default conversion can break non-ASCII paths.

### Get-up clips

Standalone builds include six retargeted CMU subject 140 clips for prone, supine and side starts. Run `python tools/convert-getup.py PATH_TO_140` with NumPy and SciPy from the repository root to reproduce the motion file. The converter checks the original BVH bytes. The [credits and terms](../THIRD_PARTY.md#cmu-get-up-motions) cover the data. The optional local profile can still use its own clips.

`tools/getup-export` (Rust) reads GTA IV's `get_up_fast` clips from `anim.img` (`get_up.wad`, `get_up_back.wad`) with
the skeleton from `playerped.rpf` (`player.wft`) and writes `nm\getup.txt`. It needs Delirium's repository checked out
next to this one (`../delirium-physics`). Run `.\tools\getup-export\build-and-run.ps1 -Gta <GTAIV folder> -Config <config folder>`.

## Code layout

The shared core under `src/main/java/dev/ragdoll/` comprises `nm/`, `physics/`, `pose/` and `entity/PoseSource.java`. Keep it independent of Minecraft using `V3` and `Bounds`. The NeoForge implementation uses Mojang names under `neoforge/src/main/java/dev/ragdoll/forge/`. The Java package and mod ID `activeragdoll` are retained across branches.

| Area | Responsibilities |
| --- | --- |
| `RagdollForge`, `*Options` | Registration, events, commands and settings |
| `body/BodyManager`, `body/BodyIO` | Humanoid takeover, movement, impacts, terrain and recovery |
| `body/DropWorld`, `body/ItemPhysics` | Rapier item simulation in 512-block regions and pickup |
| `entity/` | Corpses, dummies and dropped equipment |
| `net/Net` | NeoForge payload registration, stream codecs and distribution |
| `client/` | Body and item rendering, wounds and configuration screens |
| `compat/` | Optional TaCZ and Hundred Years War adapters |
| `mixin/` | Hooks listed in `activeragdoll.mixins.json` and the optional `activeragdoll.{tacz,mobstacz,hyw}.mixins.json` configs gated by `requiredMods` |

TaCZ rounds are grouped per body and tick by `GunHits`. Shotgun pellets produce one impulse. `BodyManager.catchBullets` also checks segments outside the upright vanilla hitbox so a prone body can still be hit. The soldier integration retains the existing model and loadout adapters and allows full-height steps during physical path following.

## Conventions (learned the hard way)

- **Axes:** NM is Z up. Minecraft → NM position `(x, -z, y)`; rotations `q_nm = r q r⁻¹` with `r` 90° about X. The
  bind pose faces -Y (Minecraft yaw 0, facing +Z), its left side at +X.
- **Size:** the adult fit is about 0.7859 standalone or 0.8012 with the local character. Use the fitted scale. `nm_build_part_frame` is in NM's own metres (times the scale);
  `nm_rig_pose`'s hips aren't scaled.
- **Impulses:** the SDK divides host impulses by s^3.5, so multiply by s^3.5 first (`NmBody.imp`). Then the numbers
  are on a GTA man's scale: 60 is a firm shove, 200 knocks most over.
- **Terrain** must be a triangle mesh with outward normals (`nm_world_set_mesh`): boxes as walls make the balancer fail.
- **Dummies and corpses getting up** (`finishGetUpAndBalance`) destroy and recreate the agent, or its "fallen" flag
  stays and it loops between falling and getting up.
- **Players' velocity** on the server is about 0 (the client moves them): use `BodyManager.velocity(p)`, from the
  position change per tick.
- **Player collisions:** every tick, nearby players go into each body's world as moving boxes (`nm_world_set_boxes`,
  13 floats each: centre, quaternion, half sizes, velocity).

## Data rules

Keep all player exports, local DLLs, properties, caches and private builds out of the repository and public releases. The public NeoForge build verifies the cow-enabled DLL and four SDK notices against their individual SHA-256 hashes. The DLL includes three pinned [community replacements](../native-patches/standalone/README.md). See the [SDK source and licences](../THIRD_PARTY.md) for redistribution details.

## Checking shared sources

From the root of either worktree, pass the other worktree root to the offline PowerShell check.

```powershell
.\tools\check-shared-sources.ps1 -OtherRoot '..\other-worktree'
```

The check scans both trees for Java sources under `nm`, `physics` and `pose` plus `entity/PoseSource.java`.
It flags references to Minecraft and loader packages. `NmLib.java` and `NmBody.java` can differ for platform-specific SDK calls but must still pass the scan.
All other core files, the selected loader helpers listed in the script and the script itself must match across branches after line ending normalization.
