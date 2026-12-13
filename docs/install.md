# Installing

## Forge singleplayer on Windows

1. Put the Forge release JAR in your Minecraft instance's `mods` folder.
2. On a fresh setup, create `config/activeragdoll` in the same instance and place the matching Windows x64 `delirium_physics.dll` there. Forge 0.3.9 uses the [0.3.8 SDK](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.3.8/delirium_physics.dll). The [SDK build guide](../native-patches/README.md) covers building it from source. If you already installed both 0.3.8 files, replace just the JAR. Keep any existing configuration and local GTA IV exports.
3. In Steam, use **Manage → Browse local files** for GTA IV. Open the subfolder that directly contains `GTAIV.exe` and copy its address from File Explorer.
4. Open a singleplayer world. Click `/ragdoll-export` in Minecraft chat, paste the folder path, and press Enter. You can also type the command yourself. Spaces and pasted quotation marks are accepted.

```text
/ragdoll-export C:\SteamLibrary\steamapps\common\Grand Theft Auto IV\GTAIV
```

The mod exports the required files from your own GTA IV installation on your computer. The locally installed SDK saves them in a new `config/activeragdoll/nm-export-…` folder and reports when the physics has started. Use Steam GTA IV: The Complete Edition 1.2.0.59 or GTA IV 1.0.8.0. The optional GTA IV get-up clips can be added separately by putting `getup.txt` in the export folder configured by `nm=`.

## Manual installation

Use this procedure for a dedicated server, Fabric, or an SDK without the in-game export function.

## What you need

- **Windows x64**, **Minecraft 1.20.1** with **Forge** 47.2+ (recommended: new features land here first; TACZ
  optional), or **Fabric Loader** 0.15+ and **Fabric API**
- **Your own GTA IV: The Complete Edition for PC** (Steam, version 1.2.0.59, or downgraded to 1.0.8.0). Everything
  Delirium needs is read or exported from your copy, on your computer. The Xbox 360 disc works for the export too.
- From this mod's [Releases](../../../releases): the mod jar for your loader (`active-ragdoll-forge-<version>.jar`
  for Forge, `active-ragdoll-<version>.jar` for Fabric) and `delirium_physics.dll`
- From [Delirium's releases](https://github.com/PVCPC/delirium-physics/releases): `delirium-room-<version>-windows.zip`
  (only to export your files; you don't need it afterwards)

Below, `<game>` is your Minecraft game folder: `.minecraft`, or `.minecraft\versions\<name>` if your launcher keeps
each version apart.

## Install

1. Put the mod jar for your loader in `<game>\mods`.
2. Make the folder `<game>\config\activeragdoll` and put `delirium_physics.dll` in it.
3. **Export your files from GTA IV.** Unzip `delirium-room` and, in its folder, run (give it the folder with
   `GTAIV.exe` in it, not the one above):

   ```
   delirium-room --game "C:\...\Grand Theft Auto IV\GTAIV" --export mod-files
   ```

   It writes `character.xrt`, `build.txt` and `taskparams.txt` into `mod-files`. Copy the three into
   `<game>\config\activeragdoll\nm`.
4. In `<game>\config\activeragdoll`, make `activeragdoll.properties` (the release has an example) with your GTA IV
   folder:

   ```properties
   gta=C:\\...\\Grand Theft Auto IV\\GTAIV
   ```

   Write each `\` twice. Avoid non-ASCII letters in this file (Java reads it as Latin-1): if your folder has any,
   use the numbers file below instead.
5. Start Minecraft. `logs\latest.log` says `Delirium Physics ... ready` when it works. Try `/ragdoll`.

### GTA IV's get-up animations (optional)

Without them, bodies get up with the mod's own simple keyframes. With them, they use GTA IV's. Making them needs Rust
and Delirium's source next to this repository: see [dev.md](dev.md#get-up-clips). The result is
`<game>\config\activeragdoll\nm\getup.txt`.

## Running without GTA IV afterwards

On the first start with `gta=` pointing at your game, the mod writes `nm\numbers.kv` (about 13 KB): Delirium's numbers
from your `GTAIV.exe`. From then on you can set

```properties
gta=nm/numbers.kv
```

(a path relative to the config folder) or leave `gta=` empty, and GTA IV isn't read any more. With the numbers file,
`character.xrt`, `build.txt`, `taskparams.txt` and `getup.txt` the mod has everything it needs.

- This needs this mod's `delirium_physics.dll`: it's Delirium's SDK with a small patch that adds the numbers file
  ([source](../THIRD_PARTY.md#delirium)). Delirium's own library only reads `GTAIV.exe`; the mod tells you so if
  you mix them.
- **Back these files up before you uninstall GTA IV.** To make them again you'd need the game again.
- **Never share them**, not even the numbers file: they are GTA IV's data from your copy.

## Forge settings

Open Active Ragdoll's mod settings to control ground blood, body blood, armor blood and wound textures on your client.
The **Blood style** setting also appears as `bloodStyle` in `config/activeragdoll-client.toml`.
`DETAILED` is the default. `PIXEL` uses blocky stains and droplets. Fresh wounds spread quickly at first, then
some leave a short trail down the body's surface according to world gravity.
The server controls whether sprays can stain nearby entities through `nearbySplashes` in the world's
`serverconfig/activeragdoll-server.toml`. It defaults to off.

Experimental animated locomotion defaults to off. In a singleplayer world, use the mod settings to enable it.
This mode synchronizes the walk cycle and body yaw for the animated pose used by projectile hit detection.
Unarmed zombies within six blocks of their target use the physical rig to reach with both arms.
The world setting `turnStyle` in `serverconfig/activeragdoll-animation-server.toml` selects how physical walkers
turn. `PHYSICAL` uses the balance task and `COORDINATED` (default) rotates the pose together.
On a dedicated server, set `animatedLocomotion` in `serverconfig/activeragdoll-animation-server.toml`.
It uses the animated gait for ordinary movement and hands off to physics on impact.

In a singleplayer world, use the mod menu to toggle dismemberment from explosions, blades, and extreme impacts
independently. On a dedicated server, set `explosionDismemberment`, `bladeDismemberment`, and
`impactDismemberment` in `serverconfig/activeragdoll-dismemberment-server.toml` to `ON` or `OFF`.
`DEFAULT` inherits the legacy setting for explosions and blades and disables impact cuts.
New cuts from explosions, swords, axes, and extreme collisions require the matching Delirium SDK.
Existing cuts are restored in all modes. [SDK build and patches](../native-patches/README.md)

**Ragdoll physics distance** defaults to 64 blocks. In `config/activeragdoll-common.toml` this is
`physics.simulationDistance`. Set it to `0` for unlimited range within ticking chunks. Distant corpses
keep their pose, motion, and remaining lifetime until a player approaches.

`heldItemReleaseChance` in `serverconfig/activeragdoll-equipment-server.toml` controls the independent
chance for each hand to drop its held stack on death. New configurations default to `0.92`.
Right-click a corpse to loot its equipment. `continuousBleeding` defaults to enabled in new worlds
and uses the saved value in existing worlds.

In a singleplayer world, use **Dropped Item Settings** to choose which items use physics and how to
pick them up. On a dedicated server, set `physicalDrops` to `RAGDOLL` (default) or `ALL`, and `pickup`
to `AUTOMATIC` (default) or `RIGHT_CLICK` in the world equipment config.

**Walk Through Corpses** is off by default and is stored as `physics.walkThroughCorpses` in
`config/activeragdoll-common.toml`. **Hurt Red Tint** is on by default and is a client-side setting
in the mod menu.

Use matching Forge builds on the server and its modded clients for the pose, blood and wound packets.

## FAQ

**`In-game export needs the Delirium SDK with GTA IV export support`.** When setting up physics for the first time,
use the Windows x64 SDK matching Forge v0.3.7 or later. Close Minecraft before replacing an existing DLL.

**`nm_unlock ... isn't a version the numbers are read from`.** Point `gta=` at the folder with `GTAIV.exe` in it
(`...\Grand Theft Auto IV\GTAIV`), not the one above. Only the Steam 1.2.0.59 (or 1.0.8.0) `GTAIV.exe` is read.

**`a numbers file needs the Delirium SDK built with nm_export_numbers`.** You have Delirium's own
`delirium_physics.dll` with `gta=nm/numbers.kv`. Use the one from this mod's release, or point `gta=` at your game.

**Can I get the exported files from someone else?** No. They're GTA IV's data; everyone exports their own.

**macOS / Linux?** Not yet: the release only has the Windows library.
