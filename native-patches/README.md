# Detached-part impulse routing

Build the patched SDK from [SpringBridgee/delirium-physics at c110e0e](https://github.com/SpringBridgee/delirium-physics/commit/c110e0e), the source of the Forge 0.3.2 SDK. From that checkout, apply this repository's `native-patches/detached-contact-routing.patch` with `git apply <path-to-patch>`, then run `cargo build --locked -p delirium-sdk`. Use the dev profile, as with the 0.3.2 SDK.

The patch routes part state writes and impulses to the detached articulation. It gives detached limbs their own blast impulse and exports `nm_detached_contacts_supported`, which Forge checks before allowing new cuts.

On Windows, the result is `target/debug/delirium_physics.dll`. Use it with your local Active Ragdoll configuration.
The same GTA IV exports and numbers file used by the Forge 0.3.2 SDK are compatible.

## Reproducible optional release build

`./native-patches/build-sdk.ps1 -SdkRoot <sdk-checkout>` builds a release library from the SDK root, preserving its `.cargo/config.toml` target flags. Optional CargoHome/RustupHome support a local toolchain. This does not change the upstream dev-profile recommendation above.

Cargo searches for config relative to its working directory, not the directory passed with --manifest-path. Building from a parent project silently omitted the SDK's x86-64-v3 flags and produced four movement regression failures locally; building from the SDK root resolved them. Use only on hardware supporting the configured target. No source download, patch application, binaries or game exports are included. The caller must apply the routing patch first.
