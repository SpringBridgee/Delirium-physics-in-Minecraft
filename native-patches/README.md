# Detached-part native routing

Apply `detached-contact-routing.patch` to SpringBridgee/delirium-physics `c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6` (numbers-file compatibility on main `23aea85`). Both changed functions route native global part indices to a cut articulation/local index. Impulses return before changing the attached body's look/partial-hit state.

Built delirium-sdk release with project-local Rust 1.100.1. Focused severing, snapshot and handoff tests passed 13/13. Adult/baby off-center head contact tests compare all pelvis linear/angular components against an unhit control after a physics step, and require positive detached-head momentum. The old installed DLL fails the latter assertion.

Build from the SDK root with `build-sdk.ps1`, not from the mod root with only `--manifest-path`. Cargo discovers `.cargo/config.toml` by working directory; this SDK requires its `target-cpu=x86-64-v3` flags for the verified floating-point/physics path. Omitting them caused four misleading movement failures in both patched and unpatched control builds. Correct flags resolve all four; the full isolated suite passed 102/102.

Validated patched release SHA-256: `8742c7488bc8724a2e7cfcc873cf5dfe1dee8c438760b0a8ff38abb295c6930d`. It is included in the private local bundle, with a hash-gated upgrade from the previous library `29292c51e22e633cb1fe7754714de305d2448e33956dd0585fd78c1bd9e684fe`. This target requires x86-64-v3/AVX2-capable hardware, as in the upstream SDK configuration; this build was verified on the local machine only.

SDK build sources and local assets stay under ignored build/. No proprietary data or binary is included in the patch or PR.


Current follow-up uses the upstream b2f9b84 patch: capability export plus detached explosion impulses. Release SHA-256 is ca4d0dceea56b5e0548961a1d8294be8543075bfc0a5c03f0891bc47ccb22d45; the older hash above records the preceding local build. For an SDK extracted beneath the mod repository without its own .git, apply from the mod root with `git apply --directory=build/sdk-source native-patches/detached-contact-routing.patch`; Git invoked inside that ignored directory can silently skip patch paths.
