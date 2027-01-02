# Physics profiles and local data

## Standalone

The public Forge 0.4.3 JAR includes the Windows x64 SDK with the cow controller. On startup the mod verifies the cached DLL at `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll` and extracts it from the JAR offline if missing or damaged. This build ignores `library=` and leaves a manually installed DLL untouched.

Fresh installations use [open stand-ins](../native-patches/standalone/README.md) and bundled get-up motions. Forge 0.4.3 includes [six CMU captures](dev.md#get-up-clips). Earlier standalone builds use the keyframes in `McRig`. This profile reads no game files. The mod can recreate its local `tune-standalone-v1.txt` balance cache.

[Installation and upgrades](install.md) explains how to switch between `profile=auto`, `profile=standalone` and `profile=gta`. By default, a complete local export takes priority. The SDK stores one profile per process. Restart to switch.

## Optional local profile

Local data is optional on Forge 0.4.0 and later. Fabric 0.3.1 and Forge 0.3.x require a local export. Keep every game-derived file on your computer. Never commit it, put it in a public JAR, share it with a server or include it in a bug report.

Paths below are relative to the folder selected by `nm=` in [activeragdoll.properties](activeragdoll.properties.example). The default folder is `config/activeragdoll/nm`. The singleplayer command writes a new `nm-export-…` folder and updates the setting automatically.

| File | Purpose | Origin |
| --- | --- | --- |
| `numbers.kv` | Local engine numbers for the patched SDK | Created from your own game by the exporter or on first startup with a supported `gta=` source |
| `character.xrt` | Joints, mass, limits and self-collision | Character data in your installation |
| `build.txt` | Shape and weight fitted to the Minecraft rig | Your game's character build |
| `taskparams.txt` | Task and hit reaction tuning | Task settings in your installation |
| `getup.txt` | Optional front/back get-up clips | Your clips retargeted with `tools/getup-export` |

The local profile keeps its balance cache in `config/activeragdoll/tune.txt`. The standalone profile ignores that cache and the optional clips.

## Manual export

For a supported PC copy (Steam 1.2.0.59 or 1.0.8.0), the [Forge singleplayer command](install.md#optional-local-export-on-forge) is the simplest optional setup. A manual installation can use the [Delirium Playroom](https://github.com/PVCPC/delirium-physics/releases) matching the SDK.

1. [Install your version](install.md). The public Forge 0.4.3 JAR supplies its own engine. Forge 0.4.0 and earlier releases need their corresponding external DLL. In the Playroom directory, point the exporter at your own directory containing `GTAIV.exe`.

   ```text
   delirium-room --game "C:\Games\GTAIV" --export mod-files
   ```

2. Put `character.xrt`, `build.txt` and `taskparams.txt` from `mod-files` in `config/activeragdoll/nm`.
3. In `config/activeragdoll/activeragdoll.properties` set `nm=nm` and `gta=C:/Games/GTAIV`, adjusting the path. On Forge 0.4.0 and later, set `profile=gta` to require these files. Use forward slashes or doubled backslashes. Java properties use Latin-1 with Unicode escapes. Relative paths are resolved from the configuration folder.
4. Start the game or server. The patched SDK can save `nm/numbers.kv` on first successful load. Once present, leave `gta=` empty to use that local cache, or give its relative path explicitly. Retain all the other required files.
5. To add the optional clips, see [get-up export](dev.md#get-up-clips). Restart after changing settings.

If an export is incomplete, `auto` can choose standalone. A damaged but present file can still trigger a parse error. To play independently without modifying the old files, select `profile=standalone`.
