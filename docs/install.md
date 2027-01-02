# Install Active Ragdoll

[简体中文](#中文安装说明) · [NeoForge 1.21.1 release](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3-neoforge-1.21.1) · [Forge 1.20.1 installation](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/main/docs/install.md)

## NeoForge 0.4.3

**Minecraft Java 1.21.1 · NeoForge 21.1.262 or later in the 21.1 series · 64-bit Java 21 · Windows x64 · x86-64-v3 CPU (including AVX2 and FMA)**

1. Create a separate 1.21.1 instance with NeoForge. This build was tested on 21.1.262. Keep a backup of any existing world before changing Minecraft versions. Cross-version world conversion is untested.
2. Close Minecraft or stop the server. Put [**active-ragdoll-neoforge-1.21.1-0.4.3.jar**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar) in this instance’s `mods/` folder. Leave the JAR intact and keep only one Active Ragdoll JAR in that folder.
3. Start NeoForge and enter a world. Hit a humanoid mob or use `/ragdoll` to spawn a dummy with commands enabled. TaCZ and Hundred Years War are optional.

Supported humanoids such as zombies, skeletons and pillagers carry a main-hand TaCZ gun low, raise it to aim and recoil when firing. While swimming they carry the gun beside the shoulder and paddle with the free arm. A separate mod such as Mobs TaCZ supplies the shooting AI. With `limbInjuries` enabled, a damaging hit to the hand or wrist can disarm a living mob. Hit the trigger hand for pistols or either hand for other guns. Severe arm injuries still use the normal equipment rules.

For multiplayer, use the same JAR and a supported platform on the server and every client. Tests cover singleplayer and a separate client connected to a local GameTest server over TCP. Multiplayer across separate machines is unverified.

The JAR contains the physics engine. It verifies and caches its DLL offline at `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll`. It restores a missing or damaged copy at startup. No extra installation or configuration is needed.

### Settings and startup checks

- In a world, open the Active Ragdoll settings from the Mods screen. NeoForge writes its default TOML files under `config/`. Server settings include `activeragdoll-equipment-server.toml` and `activeragdoll-server.toml`.
- Check `logs/latest.log` for `Delirium Physics 100 ready (standalone`, `Rig check: 0 problem(s)` and `Get-up: CMU 140 (six takes)` on a fresh install.
- If the engine fails to start, check the Java version, the CPU requirements and write access to `config/activeragdoll/`. Compare the result of `Get-FileHash -Algorithm SHA256 .\active-ragdoll-neoforge-1.21.1-0.4.3.jar` in PowerShell with [SHA256SUMS.txt](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/SHA256SUMS.txt).

### Optional local data

The [optional settings file](activeragdoll.properties.example) goes at `config/activeragdoll/activeragdoll.properties`. The default `profile=auto` uses a complete local export if present, otherwise standalone physics. `profile=standalone` forces open data and built-in get-up poses. `profile=gta` requires a complete export. Restart the game or server to switch. This build ignores `library=` and leaves manually installed DLLs untouched.

In singleplayer, `/ragdoll-export` followed by the full path to your own supported installation creates an optional local export. Keep the files private. See [physics profiles](data-setup.md) for details.

## 中文安装说明

**适用于 Minecraft Java 1.21.1、NeoForge 21.1.262 或更新的 21.1 系列、64 位 Java 21 和 Windows x64。处理器须支持 x86-64-v3（含 AVX2、FMA）。**

1. 新建独立的 NeoForge 1.21.1 实例，实测版本为 21.1.262。跨版本迁移存档未经验证，升级前请先备份。使用 1.20.1 的玩家请看 [Forge 安装说明](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/main/docs/install.md#中文安装说明)。
2. 完全退出游戏或关闭服务端，把 [**active-ragdoll-neoforge-1.21.1-0.4.3.jar**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar) 放进该实例的 `mods/` 文件夹，无需解压。同一实例只保留一份 Active Ragdoll。
3. 启动游戏进入世界，攻击人形生物观察反应。有命令权限时可输入 `/ragdoll` 生成假人。TaCZ 和《百年战争》均为可选联动。

僵尸、骷髅、掠夺者等受支持的人形生物在主手装备 TaCZ 枪械时会低姿持枪，瞄准时举枪，开火时有后坐动作。游泳时将枪托在肩侧，另一只手划水。射击 AI 由 Mobs TaCZ 等模组提供。启用 `limbInjuries` 后，击伤手或手腕即可让存活的生物松手掉枪。手枪需要击中握枪手，其他枪械击中任一只手都能触发。手臂重伤仍按原有规则处理。

联机时，服务端和所有客户端都要满足平台要求并安装相同的 JAR。已验证单人世界和客户端通过本机 TCP 连接 GameTest 测试服，尚未验证跨机器联机。

新装无需额外文件或设置。模组会离线解压并校验内置引擎，缓存丢失或损坏时会自动修复。首次进世界后，可在 `logs/latest.log` 中查找 `Delirium Physics 100 ready (standalone`、`Rig check: 0 problem(s)` 和 `Get-up: CMU 140 (six takes)`。

- 进入世界后可从模组菜单打开设置。NeoForge 默认将配置写入实例的 `config/` 目录。
- 如需强制使用开源物理参数，可在 `config/activeragdoll/activeragdoll.properties` 中设置 `profile=standalone` 并重启。默认的 `profile=auto` 会优先使用已有的完整本机导出。详见[可选数据说明](data-setup.md)。
- 加载失败时请检查 Java 版本、CPU 指令集及 `config/activeragdoll/` 的写入权限。在 JAR 所在目录用 PowerShell 执行 `Get-FileHash -Algorithm SHA256 .\active-ragdoll-neoforge-1.21.1-0.4.3.jar`，与[发布页校验值](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/SHA256SUMS.txt)比对。
