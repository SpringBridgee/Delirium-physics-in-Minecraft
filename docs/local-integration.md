# Local integration branch

Forge version is 0.2.1, matching the current local artifact. Upstream/Fabric version metadata is preserved separately.

This branch starts from upstream main b2f9b8409d8d605cd62835d9b43fd36b0886b67a and carries the Forge/shared source of local commit aca7c7a. It is the complete public-source integration branch, not a replacement for upstream main or a request to merge all changes at once.

Local Forge sources/resources live under forge/. Native/physics/math/PoseSource remain under shared src/. Fabric-facing sources are preserved; Fabric build/runtime parity has not been verified. Forge uses the locally validated pinned toolchain and explicit production refmap checks. Build from forge/ with ./gradlew test build (JDK 17). Native tests need the user's own config under forge/run/config/activeragdoll or an override. Optional -PprivateConfig remains supported; never publish private jars.

Includes local combat/animation handoff, persistence safeguards and acceptance fixture, native upgrade support, unified backwards-compatible feature settings, and upstream blast dismemberment. Obsolete upstream-only Forge configuration/renderer classes are removed to avoid compiling two implementations.

No DLL, GTA exports, config, private manifest or finished jar is included. The public source therefore matches gameplay logic, not the self-contained private artifact. Experimental animation locomotion and new dismemberment remain default-off. Visual/FPS and live TACZ acceptance remain outstanding.

The independent PRs #27, #28 and #29 remain available for review. This integrated branch contains their local implementations; Git may still require conflict resolution when upstream adopts adapted variants. Sync upstream intentionally and rerun tests rather than forcing either side over the other.

Validation of this exact integrated source tree: Forge test/build passed with 106 unit/native tests, zero failures or skipped tests. The relocated build and remapped jar checks pass. This uses locally available native runtime/data outside the public source tree. The unchanged local gameplay tree previously passed 41 Forge GameTests; those are not a fresh relocated-game run.
