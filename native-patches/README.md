# Delirium SDK for Active Ragdoll

## NeoForge 0.4.3 SDK inputs

A first build of this branch needs the farm cow controller. [Rebuild it from source](#rebuild-the-farm-cow-sdk) unless you have a compatible Forge JAR. The 0.4.1 release predates this controller. The Gradle project never copies an entire input archive into the output.

### Reuse a public Forge JAR

Keep the source JAR outside the checkout's build directory. From the repository root, run the following with the normal [development environment](../docs/dev.md#build) and cached Gradle dependencies.

```powershell
.\tools\build-neoforge.ps1 -AssembleOnly -Offline -CowSdkJar 'C:\sdk\active-ragdoll-forge-0.4.3.jar'
```

The Gradle equivalent is `-PcowSdkJar=<absolute-path>`. This route needs no original 0.4.0 ZIP. The input must pass the public archive checks. Gradle reads only the pinned DLL and four SDK notices. It verifies each by SHA-256 and takes project notices from the current checkout. Never use a private build or a game configuration folder.

### Rebuild the farm cow SDK

The [0.4.3 SDK source archive](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-sdk-0.4.3-source.zip) includes the cow changes. Follow the README inside for a direct build. The following steps reproduce the sources from the earlier base.

This version adds PVCPC's Playroom farm cow to the standalone SDK. Use a clean copy of the patched 0.4.0 SDK source package described below and a separate checkout of [Delirium 0.9.3](https://github.com/SpringBridgee/delirium-physics/tree/c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6). Set `$sdk` and `$upstream` to those two directories. From this repository, run the extraction before building the SDK with the same Rust settings as 0.4.0.

```powershell
py native-patches/add-cow.py $sdk $upstream
if ($LASTEXITCODE) { throw 'Unexpected Playroom source' }
Push-Location $sdk
try {
    cargo rustc --locked --offline -p delirium-sdk --lib -- -C link-arg=-Wl,--no-insert-timestamp
    if ($LASTEXITCODE) { throw 'SDK build failed' }
} finally { Pop-Location }
New-Item -ItemType Directory -Force native-patches/build | Out-Null
Copy-Item -LiteralPath "$sdk/target/debug/delirium_physics.dll" -Destination native-patches/build
```

The offline command assumes cached Cargo dependencies. Gradle also accepts `-PcowSdkDll=<absolute-path>`. It verifies the original ZIP, its original DLL, the replacement DLL and the final JAR. A different toolchain may produce a different checksum. For a reviewed rebuild, update `dllHash` in `neoforge/standalone-sdk.gradle`. The `generateSdkDigest` task compiles that same digest into the public loader. Never use a DLL from a player profile.

`add-cow.py` checks six normalized source hashes and extracts the Playroom simulation, the farm cow preset and numeric joint settings. It uses the support controller and three-link inverse kinematics in `horse_ours.rs`, hands falls to `horse_rdr2.rs` and keeps the staged get-up from `horse.rs`. Each animal uses its own local, Z-up collision world.

`cow-stride.rs` adapts Playroom's paired stepping pattern to staggered walking and diagonal trotting. It sets joint targets for the swing and stance legs. The support controller tracks the requested forward speed through leg torques. `cow.rs` applies a turning couple during ground contact and clears the drive when hit. Balance torque is limited to grounded strides and cuts out on loss of balance. NeoForge maps each simulated hoof relative to its own shoulder or hip onto the two-link model.

## Historical Forge 0.4.1 build

The public Forge 0.4.1 JAR bundles the Windows x64 DLL released with 0.4.0. It uses the Delirium Physics 0.9.3 C SDK with Rapier and an [open standalone profile](standalone/README.md). Local exports are optional.

## Original notices for the rebuilt DLL

[Gradle](../forge/standalone-sdk.gradle) downloads and caches the original [0.4.0 Windows x64 package](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-forge-0.4.0-windows-x64.zip) at build time. To supply an existing copy, pass `-PstandaloneSdkZip=<absolute-path-to-zip>` as shown in the [development guide](../docs/dev.md#setup). The task `prepareStandaloneSdk` verifies the ZIP and its original DLL, takes the four SDK notices from the ZIP and stages the separately verified cow DLL. Keep the archive intact. Passing an explicit ZIP with `-PcowSdkJar` also verifies the ZIP.

| Input | SHA-256 |
| --- | --- |
| `active-ragdoll-forge-0.4.0-windows-x64.zip` | `64f7ecfd457bd0608e2b03434d5830c3e8285346e2540c8ad631918aa92b65d8` |
| `config/activeragdoll/delirium_physics.dll` inside that ZIP | `1d94474bdde0b5496effc4c975caa03c6fc1d0c737fc7f513fee54feb41f3c50` |

The release JAR stores the DLL at `dev/ragdoll/nm/delirium_physics.dll`. At startup the [Forge loader](../forge/src/bundled/java/dev/ragdoll/nm/SdkLibrary.java) verifies the cached file and extracts a fresh copy offline to `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll` when needed. User-supplied DLLs and the `library=` setting apply only to the [external loader](../src/local/java/dev/ragdoll/nm/SdkLibrary.java) used by Fabric source builds, core tests and private Forge builds. Never include a player's configuration, cache or DLL in a public build.

## Build the published SDK

Download [active-ragdoll-sdk-0.4.0-source.zip](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-sdk-0.4.0-source.zip), verify it against [SHA256SUMS.txt](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/SHA256SUMS.txt) and unpack it. This is the patched three-crate workspace used for the DLL in both releases. It includes the replacements, lockfile and C header. The Playroom and its assets are outside the build.

Use a Rust toolchain supporting the 2024 edition and a Windows x64 linker. From the directory containing `Cargo.lock` and `.cargo/config.toml`, run the following in PowerShell.

```powershell
$env:CARGO_PROFILE_DEV_DEBUG = '0'
$env:CARGO_PROFILE_DEV_INCREMENTAL = 'false'
$env:CARGO_PROFILE_DEV_SPLIT_DEBUGINFO = 'off'
$env:RUSTFLAGS = '-C target-cpu=x86-64-v3'
cargo build --locked -p delirium-sdk --lib
```

The output is `target/debug/delirium_physics.dll`. Use the optimized dev profile (`opt-level = 3`) and a CPU supporting x86-64-v3, including AVX2 and FMA. The distribution was built with Rust 1.101.0 for `x86_64-pc-windows-gnu` and LLVM-MinGW UCRT. The source package includes the specific GNU linker flags. With MSVC, Cargo also sets the target CPU in the workspace config. Config discovery starts in the current directory. Switching toolchain, target or profile can change simulation results.

## Reapply the patches to upstream

Start from a fresh checkout of [SpringBridgee/delirium-physics at c110e0e](https://github.com/SpringBridgee/delirium-physics/commit/c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6). From the Active Ragdoll repository, point `$sdk` to that checkout.

```powershell
$sdk = (Resolve-Path ../delirium-physics).Path
$patches = (Resolve-Path ./native-patches).Path
foreach ($name in 'detached-contact-routing', 'static-terrain-impact', 'item-world-dependency', 'profile-isolation') {
    git -C $sdk apply --ignore-space-change "$patches/$name.patch"
    if ($LASTEXITCODE) { throw "Cannot apply $name" }
}
./native-patches/build-sdk.ps1 -SdkRoot $sdk
```

The script checks the three pinned inputs, adds the modules and invokes Cargo with `--locked`. Optional `-CargoHome` and `-RustupHome` select an existing toolchain. For the GNU target, set `RUSTFLAGS` as above. Use the release source ZIP for the exact dependency set of the reduced workspace.

| Change | Effect |
| --- | --- |
| `detached-contact-routing.patch` | Sends state writes and impulses to detached parts. Forge checks `nm_detached_contacts_supported` before allowing new cuts. |
| `static-terrain-impact.patch` | Reports the strongest fast terrain contact. Forge reconciles its damage with vanilla fall damage. |
| `item-world-dependency.patch` and `item-world.rs` | Add Rapier 0.36.1 and the C interface for physical drops. |
| `standalone-values.rs`, `standalone.rs` and `standalone/` | Supply the replacement table, character and task settings. `nm_build_standalone()` returns an owned build to release with `nm_build_destroy`. |
| `profile-isolation.patch` | Keeps the process-wide standalone and local profiles separate. Initialize one profile before creating agents. Restart to change it. |
| `gta-export.rs` | Provides `nm_export_gta_files` for the optional singleplayer command. The exporter uses a separate library instance and keeps the result on the player's computer. |

To smoke-test a locally rebuilt DLL, put it alone in a dedicated `ACTIVERAGDOLL_CONFIG` directory and use the [core test runner](../docs/dev.md#tests). Public Forge GameTests exercise the pinned SDK from the release package.
