# Install Active Ragdoll

[简体中文](#中文安装说明) · [Forge 0.4.3 release](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/delirium-physics)

For Minecraft 1.21.1, use the [NeoForge installation guide](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/1.21.1/docs/install.md).

## Forge 0.4.3

**Minecraft Java 1.20.1 · Forge 47.2+ · 64-bit Java 17 · Windows x64 · x86-64-v3 CPU (including AVX2 and FMA)**

1. Close Minecraft or stop the server. Open the `mods/` folder for the Forge instance you actually play. If you use separate folders for each version, choose the 1.20.1 Forge folder.
2. Remove any older Active Ragdoll JAR. Put [**active-ragdoll-forge-0.4.3.jar**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) in `mods/`. Leave the JAR intact.
3. Start Forge and enter a world. Try hitting a humanoid mob or use `/ragdoll` to spawn a dummy if you have command permissions.

**Multiplayer** requires the same JAR on the server and every client. Each installation includes its own physics engine.

A fresh install needs no extra files or settings. The mod unpacks the engine from the JAR offline, verifies its SHA-256 and caches it at `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll`. It restores a missing or corrupted copy from the JAR at startup.

### Upgrading and profiles

Replace just the mod JAR. Keep your settings and any local exports. The public Forge build ignores the old `library=` setting and leaves any manually installed DLL in `config/activeragdoll/` untouched.

The [optional properties file](activeragdoll.properties.example) goes at `config/activeragdoll/activeragdoll.properties`. Restart Minecraft or the server after switching profiles.

| Setting | Physics data |
| --- | --- |
| `profile=auto` (default) | Uses a complete local export at the configured `nm=` path if present. Otherwise uses the standalone profile. |
| `profile=standalone` | Always uses the [open replacement data](../native-patches/standalone/README.md) and built-in get-up poses. Keeps existing exports on disk. |
| `profile=gta` | Requires a complete local export. Missing files prevent physics from starting. |

Each profile keeps its own tuning cache. Body proportions, hit reactions and recovery can differ between profiles.

### Forge settings

Open the mod’s settings in a world to adjust gameplay. Forge stores common and client options in the instance’s `config/` folder and server options in the world’s `serverconfig/` folder. Physics profiles are separate from these gameplay settings.

### Optional local export on Forge

To create a local profile, run `/ragdoll-export` in singleplayer followed by the full path to your own folder containing `GTAIV.exe`. The command creates an `nm-export-…` folder and selects it with `profile=auto`. Restart Minecraft. See [local data](data-setup.md) for supported versions, files and optional get-up clips. Keep exports and personal settings on your own machine.

### Troubleshooting

- **Check startup.** On a fresh install, look for `Delirium Physics 100 ready (standalone`, `Rig check: 0 problem(s)` and `Get-up: CMU 140 (six takes)` in `logs/latest.log`.
- **No physics after upgrading.** Check that only one Active Ragdoll JAR is in the instance’s `mods/` folder. Set `profile=standalone` and restart to rule out a damaged local export.
- **Engine failed to load.** Check the operating system, Java architecture and CPU requirements above. Make sure the game or server can write to `config/activeragdoll/`.
- **Checksum error.** In PowerShell, run `Get-FileHash -Algorithm SHA256 .\active-ragdoll-forge-0.4.3.jar` in the JAR’s folder and compare the result with [SHA256SUMS.txt](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/SHA256SUMS.txt). Download a fresh copy from the release if it differs.

## Older versions

[Forge 0.4.0](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.0/docs/install.md) uses a separate Windows DLL and supports standalone physics. Forge 0.3.x and [Fabric 0.3.1](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.3.1) require a matching SDK and [local data](data-setup.md#manual-export). Fabric also requires Fabric Loader 0.15+ and Fabric API. Keep Forge and Fabric instances separate.

## 中文安装说明

Minecraft 1.21.1 请看 [NeoForge 安装说明](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/1.21.1/docs/install.md#中文安装说明)。

**Forge 0.4.3 只需安装一个 JAR。** 适用于 Minecraft Java 1.20.1、Forge 47.2+、64 位 Java 17 和 Windows x64，处理器需支持 x86-64-v3（含 AVX2 和 FMA）。

1. 完全退出游戏或关闭服务端。打开实际游玩实例的 `mods/` 文件夹。若开启了版本隔离，请选 1.20.1 Forge 对应的目录。
2. 移走旧版 Active Ragdoll JAR。把 [**active-ragdoll-forge-0.4.3.jar**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) 放进 `mods/`，无需解压。
3. 启动 Forge 并进入世界。攻击人形生物观察受击反应，或在有命令权限时输入 `/ragdoll` 生成假人。

**联机时，服务端和每位玩家都安装同一版本的 JAR。** 新装无需配置。模组启动时会从 JAR 离线解压并校验物理引擎，自动缓存到 `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll`。缓存文件丢失或损坏时会从 JAR 恢复。

### 升级和设置

升级只需更换模组 JAR，保留已有配置和本机导出即可。Forge 公开版会忽略旧的 `library=` 设置，也不会覆盖之前手动放入 `config/activeragdoll/` 的 DLL。

游戏内可打开模组设置调整玩法。若要切换物理模式，请编辑 `config/activeragdoll/activeragdoll.properties`（[示例](activeragdoll.properties.example)），然后完全重启游戏或服务端。

- `profile=auto` 默认优先使用 `nm=` 指向的完整本机导出，文件不全时使用独立模式。
- `profile=standalone` 始终使用[开源替代数据](../native-patches/standalone/README.md)和内置起身动作，保留旧导出。
- `profile=gta` 要求完整的本机导出，文件缺失时物理引擎无法启动。需要导出时，在单人世界输入 `/ragdoll-export`，加空格和自有游戏目录的完整路径，成功后重启。详见[本机数据说明](data-setup.md)。请勿分享导出文件或个人配置。

独立模式和本机模式分别保存调参缓存，体型、受击反应和起身动作可能会有差别。

### 常见问题

- **如何确认启动成功？** 新装后在 `logs/latest.log` 中查找 `Delirium Physics 100 ready (standalone`、`Rig check: 0 problem(s)` 和 `Get-up: CMU 140 (six takes)`。
- **升级后没有物理效果？** 确认实例中只保留一个 Active Ragdoll JAR，尝试设置 `profile=standalone` 后重启，排除旧导出损坏的影响。
- **引擎加载或校验失败？** 检查系统、Java 位数、处理器和 `config/activeragdoll/` 的写入权限。在 JAR 所在目录用 PowerShell 运行 `Get-FileHash -Algorithm SHA256 .\active-ragdoll-forge-0.4.3.jar`，与[发布页校验值](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/SHA256SUMS.txt)比对。有差异时重新下载。

[Forge 0.4.0](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.0/docs/install.md#中文安装说明) 支持独立模式，需另装配套 DLL。Forge 0.3.x 和 Fabric 0.3.1 仍需配套 SDK 和[本机数据](data-setup.md#manual-export)。请将 Forge 与 Fabric 分开安装。
