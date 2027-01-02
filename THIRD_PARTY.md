# Licences and credits

## Active Ragdoll

The Java mod, native additions and tools in this repository are licensed under [GNU GPL version 3 only](LICENSE) (GPL-3.0-only). NeoForge 0.4.3 uses the [0.4.0 SDK sources](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-sdk-0.4.0-source.zip) with the [quadruped changes](native-patches/README.md). The archive supplies the patched Rust workspace, replacement data, Cargo lockfile and dependency notices.

The JAR includes the project licence at `META-INF/LICENSE` and these credits at `META-INF/THIRD_PARTY.md`. Under `META-INF/activeragdoll/` it carries `Delirium-LICENSE`, `no-game-LICENSE`, `no-game-README.md` and `rust-dependencies.txt` from the 0.4.0 Windows package.

## Delirium Physics and the standalone profile

- [Delirium Physics](https://github.com/PVCPC/delirium-physics) by PVCPC is a reverse-engineered implementation of NaturalMotion's Euphoria as used in GTA IV. Active Ragdoll calls the C SDK via JNA. The bundled SDK is based on [SpringBridgee/delirium-physics 0.9.3, c110e0e](https://github.com/SpringBridgee/delirium-physics/commit/c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6), GPL-3.0-only. The [patches and build instructions](native-patches/README.md) cover detached parts, terrain impacts, item simulation, the optional local exporter and standalone initialization.
- [lihogloglo/delirium-physics-no-game, 976f7bf](https://github.com/lihogloglo/delirium-physics-no-game/tree/976f7bf0519ec861795424f0d96d71f75d8a9401) ports [ronokopl's no-game project](https://github.com/ronokopl/delirium-physics-no-game) to 0.9.3. The standalone DLL embeds three replacement inputs from this port and uses an adapted loader. See [file origins and limitations](native-patches/standalone/README.md) and [the original GPL-3.0-only licence with its additional permission](native-patches/standalone/LICENSE). The additional permission applies to the respective upstream contributions.
- The farm cow uses PVCPC's [Playroom quadruped](https://github.com/SpringBridgee/delirium-physics/tree/c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6/crates/delirium-room/src), including its physical preset, joint parameters, balance, stepping and recovery. Active Ragdoll extracts the simulation, adapts steering and exposes a C interface. The Playroom renderer, art and optional game readers are excluded.
- [Rapier 3D 0.36.1](https://github.com/dimforge/rapier) by Dimforge, Apache-2.0, simulates item drops. Cargo resolves the rest of the Rust dependencies from the SDK lockfile.
- The optional Forge exporter uses Delirium's data readers and PC export logic. The separate `tools/getup-export` tool uses the `delirium` and `delirium-data` crates to read local clips.

## CMU get-up motions

The standalone Forge JAR includes `data/activeragdoll/motion/getup.cmu` as a separate motion data resource. The [offline converter](tools/convert-getup.py) adapts six recordings from the [Carnegie Mellon University Graphics Lab Motion Capture Database](https://mocap.cs.cmu.edu/) for the mod's humanoid rig.

| Starting position | [Subject 140 trials](https://github.com/una-dinosauria/cmu-mocap/blob/09a07f54f3bbb58797325f009282d0b2048a2871/cmu-mocap-index-text.txt#L2729-L2739) |
| --- | --- |
| Face down | `140_01`, `140_02` |
| On one side | `140_03`, `140_04` |
| On the back | `140_08`, `140_09` |

The inputs come from [Bruce Hahne's 2010 MotionBuilder BVH conversion](https://github.com/una-dinosauria/cmu-mocap/tree/09a07f54f3bbb58797325f009282d0b2048a2871/data/140). Hahne places [no additional restrictions](https://github.com/una-dinosauria/cmu-mocap/blob/09a07f54f3bbb58797325f009282d0b2048a2871/READMEFIRST.txt#L169-L183) on this conversion.

[CMU's terms](https://mocap.cs.cmu.edu/) and [FAQ](https://mocap.cs.cmu.edu/faqs.php) allow copying, modification, redistribution and inclusion in commercial products. Direct resale of the motion data is prohibited, even in converted form. These terms apply to the motion data. The mod code and converter remain GPL-3.0-only.

> The data used in this project was obtained from mocap.cs.cmu.edu. The database was created with funding from NSF EIA-0196217.

## Minecraft ecosystem

- [NeoForge](https://github.com/neoforged/NeoForge), LGPL-2.1, runs the Minecraft 1.21.1 build. [ModDevGradle](https://github.com/neoforged/ModDevGradle) provides the development environment.
- [Minecraft Forge](https://minecraftforge.net), LGPL-2.1, runs the separate Minecraft 1.20.1 build.
- [Fabric Loader and Fabric API](https://fabricmc.net), Apache-2.0, run the older Fabric build.
- [JNA](https://github.com/java-native-access/jna), Apache-2.0 or LGPL-2.1, is supplied by Minecraft.
- Better Combat, Better Mob Combat, Hundred Years War, Timeless and Classics Zero (TaCZ) and Mobs Use Gun TACZ are optional integrations. They are distributed separately. TaCZ provides the firearms. Mobs Use Gun TACZ can give mobs shooting AI. Active Ragdoll supplies compatible poses and hit reactions.

## Games and trademarks

Grand Theft Auto IV belongs to Rockstar Games. The standalone profile uses community replacements. Game files and player exports are excluded from the release. Keep any optional exports from your copy on your own machine.

Minecraft belongs to Mojang and Microsoft. NaturalMotion and Euphoria are NaturalMotion's marks. This project is independent of Rockstar Games, Take-Two Interactive, NaturalMotion, Mojang and Microsoft.
