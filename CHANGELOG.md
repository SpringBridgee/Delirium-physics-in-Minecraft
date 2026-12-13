# Changelog / 更新记录

## Forge v0.3.9

**Minecraft 1.20.1 · Forge 47.2+ · Windows x64**

- Swimming mobs use a shared stroke animation and resume navigation after a physical hit reaction. Surface swimming and deep riverbeds now use the same movement rules.
- Arm injuries affect melee, item use and shields. Soldiers can drop built-in equipment when they lose their grip. Long items get a small initial spin if released upright and motionless.
- Unclaimed equipment now disappears with the corpse by default. Choose `DROP` in the equipment settings to drop it instead. Newly released ragdoll equipment lasts up to one minute. Ordinary items keep their normal lifetimes even with global physics enabled.
- Water blood spreads, drifts with the current and fades. The new client toggle requires ground blood.

**Updating from 0.3.8** — Replace the JAR in `mods`. For a new install or an older SDK, put the [matching Windows x64 SDK](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.3.8/delirium_physics.dll) in `config/activeragdoll`. Existing GTA IV exports work with this release.

## Forge v0.3.9 更新

- 游泳时增加划水动作，改善水面和深水河床上的移动。生物在水中受击后可以恢复自主移动。
- 手臂受伤会影响近战、物品使用和盾牌格挡。士兵失去抓握能力时可掉落自带装备。竖直松手且没有旋转的长物品会获得轻微初始旋转。
- 尸体消失时默认清除未取走的装备，可在装备设置中选择 `DROP` 恢复到期掉落。新脱手的布娃娃装备最多保留一分钟。开启全局物理后，普通掉落物仍按原有时长保留。
- 新增水面血迹，随水流扩散并逐渐消散。血液菜单中可单独关闭，显示时需要同时开启地面血迹。

**从 0.3.8 升级**只需替换 `mods` 中的 JAR。首次安装或 SDK 较旧时，请把[配套 Windows x64 SDK](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.3.8/delirium_physics.dll) 放入 `config/activeragdoll`。已有 GTA IV 数据可继续使用。

Thanks to @Jurckz-ctrl for [#43](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/pull/43). 感谢 @Jurckz-ctrl 的贡献。

[Installation / 安装说明](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.3.9/docs/install.md) · [Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.8...v0.3.9)

## Forge v0.3.8

**Minecraft 1.20.1 · Forge 47.2+ · Windows x64**

- **Dropped item physics.** Gear carries the hand's orientation and momentum when it falls. Physical items tumble, bounce, and slide. Compatible nearby stacks merge across simulation regions and show more copies as the stack grows. Only drops released by ragdolls use physics by default. The Dropped Item Settings screen can enable physics for all drops and switch automatic pickup to aim-and-right-click pickup.
- **Corpse equipment and mod compatibility.** Held items can slip free as the body falls. New configurations default to a 92% release chance per hand, up from 80%. Existing saved values are retained. Fixed immediate TACZ rearming after arm injuries in Hundred Years War and corrected the transfer of stowed weapons to the corpse.
- **Terrain collision and recovery.** Improved walking on consecutive slabs, movement along walls, and getting up in currents. Fixed false suffocation from head clipping while downed and snapback after cliff knockback. Resting corpses resume simulation when their support is removed.
- **New settings.** Walk Through Corpses lets living ragdolls pass through corpses. It is off by default, and players can still interact with corpses when it is enabled. Hurt Red Tint lets players turn off the red damage flash for supported mobs and ragdolls. The tint is on by default. The options menu now groups related controls into pages.
- **Sound and performance.** Added material-based dropped item impact sounds, water-entry sounds, and sounds for looting corpse equipment. Independent ragdoll simulations can step in parallel, and embedded-arrow rendering reuses its render entity.

**Updating.** Replace the Forge JAR in `mods` and the matching Windows x64 `delirium_physics.dll` in `config/activeragdoll`. The new drop physics needs this SDK. Keep your existing configuration and locally exported GTA IV data. Use matching mod versions on the server and modded clients. For a fresh install, place both files in their respective folders and run `/ragdoll-export <path>` in singleplayer with the directory that directly contains `GTAIV.exe`.

## Forge v0.3.8 更新

- **掉落物物理。** 武器和工具脱手时保留手部朝向与惯性，可翻滚、反弹和滑动。附近可堆叠的同类物品能跨物理分区合堆，堆叠外观随数量变化。默认仅布娃娃释放的掉落物启用物理，可在「掉落物设置」中扩展到所有掉落物，也可把靠近自动拾取改为瞄准后右键拾取。
- **尸体装备与联动。** 手持物会随身体倒下而脱手。新配置中，每只手的默认脱手概率从 80% 提高到 92%，已有存档的设置保留原值。修复《百年战争》士兵手臂受伤后立即重新拿出 TACZ 枪械的问题，并修正暂时收起的武器在死亡时转移到尸体的处理。
- **地形碰撞与起身。** 改进连续半砖上的步态、贴墙移动和水流中的起身。修复倒地时因头部擦进墙面而误判窒息，以及生物被击落悬崖后弹回崖顶。支撑方块移除后，静止尸体会恢复物理并继续下落。
- **新增选项。** 「穿越尸体」默认关闭，开启后活体布娃娃可以直接走过尸体，玩家仍可正常与尸体交互。「受伤变红」默认开启，可以关闭适配生物和布娃娃受击时的红色闪烁。模组设置菜单也按功能重新分组。
- **音效与性能。** 新增按材质区分的掉落物撞击、入水和拾取尸体装备的音效。多个独立布娃娃的物理步进可并行执行，渲染插在身上的箭矢时会复用渲染实体。

**升级方式。** 同时替换 `mods` 中的 Forge JAR 和 `config/activeragdoll` 中的 Windows x64 `delirium_physics.dll`。新版掉落物物理需要配套 SDK。已有配置和本机导出的 GTA IV 数据可继续使用。联机时服务器和装有本模组的客户端请使用相同版本。首次安装时，把两个文件放入对应目录，进入单人世界后运行 `/ragdoll-export <路径>`，路径填写直接包含 `GTAIV.exe` 的文件夹。

Thanks to @Jurckz-ctrl for the slab, current recovery, and wall movement improvements. 感谢 @Jurckz-ctrl 带来的半砖步态、水流起身和贴墙移动改进。[#41](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/pull/41) · [#42](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/pull/42)

[Installation / 安装说明](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.3.8/docs/install.md) · [Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.7...v0.3.8)

## Forge v0.3.7

- Publish the Forge mod as a JAR containing Java code and game resources. The Windows x64 Delirium SDK is a separate GitHub release asset. Fresh installations put it in `config/activeragdoll`.
- `/ragdoll-export` now calls a function in the locally installed SDK. Existing working installations can continue to use their configuration and exported data.
- The public build checks the JAR for executables, scripts, native libraries and GTA IV data before release.

## Forge v0.3.7 更新

- Forge JAR 只包含 Java 代码和游戏资源。Windows x64 的 Delirium SDK 在 GitHub Release 中单独提供，首次安装时放进 `config/activeragdoll`。
- `/ragdoll-export` 现在调用本机安装的 SDK 导出数据。已有的可用安装可以继续使用原配置和本机导出文件。
- 公开构建会检查 JAR 内的可执行文件、脚本、原生库和 GTA IV 数据。

## Forge v0.3.6

- Improve foot placement on stairs, slabs and carpets. Physically walking mobs follow the lower tread when descending and route around glass panes.
- Injured or severed arms affect grip. Mobs can use a one-handed weapon in the remaining usable hand, but bows, crossbows and tagged two-handed weapons require both hands.
- Improve Hundred Years War soldier aiming and full-block ascent. Released weapons pick up momentum from strong impacts, and the living model is hidden once the server confirms corpse creation.
- Restore blood runoff across the waist onto the legs. Gun hits can stain armor without repeatedly playing the equip sound.
- Allow JYVR builds that report `tacz` as 0.3.1beta to pass Forge's dependency check.

## Forge v0.3.6 更新

- 改进楼梯、半砖和地毯上的落脚。物理行走时下楼梯会跟随较低的踏面，遇到玻璃板会绕行。
- 重伤或断臂会影响武器握持。只剩一只手可用时，生物可以用它拿单手武器。弓、弩和标为双手武器的物品需要两只手。
- 改善《百年战争》士兵的瞄准和跨整格方块。武器脱手时会带上强冲击的惯性，服务端确认尸体生成后会隐藏原生物模型。
- 修复血迹从腰部流向腿部，以及枪伤染到护甲时反复播放穿衣音效的问题。
- 放宽 Forge 对可选 `tacz` 依赖的版本限制，允许报为 `0.3.1beta` 的 JYVR 通过启动检查。

感谢 @Jurckz-ctrl 提交 #38、#39 和 #40。实机测试主要集中在普通僵尸和骷髅，其他受支持生物的客户端验证仍较少。

## Forge v0.3.5

For Minecraft 1.20.1 Forge on Windows x64. Put the release JAR in `mods` and enter a singleplayer world.

- If ragdoll physics is inactive, open chat and click `/ragdoll-export`. Paste the full path of the folder that directly contains `GTAIV.exe` and press Enter. Use GTA IV 1.2.0.59 (Steam) or 1.0.8.0.
- The JAR includes the exporter and Delirium DLL. Export runs locally in the background and reports errors or activates physics in the current session. GTA IV files come from the player's installation and stay on their computer.
- Dedicated servers can follow the manual setup in the installation guide. Existing working installations can update the JAR directly.

## Forge v0.3.5 更新

适用于 Windows x64 的 Minecraft 1.20.1 Forge。把发布的 JAR 放进 `mods`，再进入单人世界。

- 物理尚未启用时，按 T 打开聊天，点击 `/ragdoll-export`，粘贴**直接包含 `GTAIV.exe` 的文件夹**的完整路径并回车。支持 Steam 版 GTA IV 1.2.0.59 和 GTA IV 1.0.8.0。
- JAR 自带导出器和 Delirium DLL。导出在后台执行，成功后可在当前游戏进程启用物理，出错时聊天栏会提示原因。GTA IV 数据从玩家自己的安装中导出，留在本机。
- 独立服务器可按文档手动配置。已正常启用物理的玩家可直接更新 JAR。

[Installation guide / 安装说明](docs/install.md) · [Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.4...v0.3.5)

## Forge v0.3.4

For Minecraft 1.20.1 Forge on Windows x64. Update both the mod JAR and the Delirium DLL from the ZIP. Use matching builds on the server and its modded clients.

- The gravity gun grabs the targeted limb up to 24 blocks away. Hold use to pull it toward the crosshair, release during a swing to throw, or click attack while holding to launch it.
- High-speed collisions with terrain can injure ragdolls. Explosions, impacts, and landings leave marks whose size and density depend on damage. Explosion, sword and axe, and extreme impact dismemberment have independent settings. Impact dismemberment defaults to off.
- Ragdoll physics distance defaults to 64 blocks and can be adjusted in the mod menu. Distant corpses keep their pose, velocity, equipment, and remaining lifetime until a player approaches. Far-flung detached limbs no longer expand corpse queries without a bound.
- Attach vanilla leads to individual corpse limbs to drag them or tie them to fence posts. Multiple attachment points and fence ties survive a reload.
- Corpses retain equipment and can be looted by right-clicking. Held stacks can drop as collectible models on death, with an independent 80% default chance per hand. Corpses retain unclaimed stacks if the drop is rejected.
- Continuous bleeding follows the body surface, stains clothing and armour, and leaves bounded ground pools. Wounds, embedded arrows, and runoff have higher retention limits, and nearby blood deposits can accumulate. Skeletons, strays, and wither skeletons default to dark damage marks and bone fragments. The normal blood style can be switched back on.
- Improved running pace, physical turning, and stride-driven arm swing. Optional BetterWorld integration adds work, carrying, reading, and eating poses.

## Forge v0.3.4 更新

适用于 Windows x64 上的 Minecraft 1.20.1 Forge。请同时更新 ZIP 内的模组 JAR 和 Delirium DLL，联机双方使用匹配的构建。

- 重力枪最远 24 格抓取准星指向的肢体。按住使用键牵引，摆动后松手可甩出，抓持时按攻击键可强推。
- 布娃娃高速撞墙或砸地会受伤。爆炸、撞击和坠落留下的伤痕随伤害量增大。爆炸断肢、剑斧断肢、高速撞击和坠落断肢可分别开关。撞击断肢默认关闭。
- 「布娃娃物理距离」默认 64 格，可在模组菜单调整。远处尸体保留姿态、速度、装备和剩余寿命，玩家靠近后恢复。飞远的断肢对尸体查询范围的影响已限制。
- 可用原版拴绳拖拽尸体，或把不同肢体分别拴到栅栏上。多点系绳和栅栏连接会随存档保留。
- 尸体保留装备，右键可拾取。每只手的物品默认各有 80% 概率在死亡时脱手，落地后可捡起。掉落被拦截时，装备会留在尸体上。
- 持续出血会沿体表下流，浸染衣物和护甲，并在地面形成有限大小的血泊。提高了伤口、嵌入箭矢和下流血迹的保留上限，附近血迹可以叠加。骷髅、流浪者和凋零骷髅默认使用深色伤痕和骨屑，也可以切回通用血液效果。
- 改进跑步节奏、物理转向和随步态摆臂。可选的 BetterWorld 联动加入工作、搬运、阅读和进食姿势。

普通僵尸和骷髅仍是主要实机测试对象。其他生物和 BetterWorld 的实际客户端表现验证较少。

Thanks to Jurckz-ctrl for the Forge contributions in #33–#37.

[Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.3...v0.3.4)

## Forge v0.3.3

For Minecraft 1.20.1 Forge on Windows x64. Install the JAR and the included Delirium DLL together, and use matching builds on the server and its modded clients.

### Gameplay and physics

- Expanded the shared humanoid rig to husks, drowned, strays, wither skeletons, zombified piglins, pillagers, vindicators, and evokers. Piglins and piglin brutes are also supported. Mob-specific proportions, skin layers, and corpse appearances are retained. Drowned use vanilla swimming between physical reactions.
- Melee by players and mobs targets physical limbs on active ragdolls. Exposed limbs outside the old upright box can be hit within reach and in line of sight. In singleplayer, arrow prediction no longer suppresses server-side hits on standing or fallen bodies. Crossbow fireworks trigger the release pose when they spawn.
- Experimental animated locomotion is available in settings and defaults to off. It synchronizes gait and body yaw, improves walk and run cadence, arm swing and knee bends, and hands off to physics on impact. Unarmed zombies reach with both arms under physical control in close combat. The turning setting offers physical stepping or coordinated body rotation, with coordinated rotation as the default. Sharp turns wait until the body faces the route before accelerating.
- Stair steps and low corpse crossings use foot contact feedback. Ice has less grip and slime blocks have more bounce. Resting corpses pause physics and wake on impact or when their surroundings change. Corpses and fallen mobs can float, and a hit on a stationary floating mob preserves buoyancy.

### Blood, dismemberment, and persistence

- Added impact wounds, brief bleeding, and separate settings for blood on bodies, armour, and the ground. Nearby splashes onto other mobs are optional and off by default.
- The default detailed blood style and the optional vanilla-style pixel mode both let blood cross the waist onto the legs on Steve-proportioned models. New stains layer over existing ones. Pixel stains spread quickly at first and slow down. About 30% leave no trail, and most others run 2–4 pixels down the body in world space.
- Restored dark-red impact mist with Off, Normal, and Subtle settings. Normal is the default. Blood droplets and fresh ground stains use world lighting from the first frame.
- Dismemberment can be Off, Explosions only, or On, with Off as the default. Explosions include TNT and supported TACZ rockets and grenades. On also allows sword and axe cuts. New cuts require a compatible native library. Existing severed parts persist in all modes.
- Forge corpses save their pose, appearance, equipment, severed parts, and remaining lifetime across chunk unloads and world restarts. Failed restores preserve the saved snapshot. Native upgrades validate the rollback copy before replacing the DLL.

In-game testing has focused on regular zombies and skeletons. Other supported mobs have had limited in-game testing and their ragdoll support is experimental. Automated checks cover selected cases, including body takeover and corpse reload, buoyancy after an arrow hit, and stair and corpse crossings.

## Forge v0.3.3 更新

适用于 Windows x64 上的 Minecraft 1.20.1 Forge。请同时更新 JAR 和发布包内的 Delirium DLL。联机时，服务器和装有本模组的客户端需使用匹配的构建。

### 生物、战斗与物理

- 通用人型骨架扩展到尸壳、溺尸、流浪者、凋零骷髅、僵尸猪灵、掠夺者、卫道士和唤魔者。猪灵及猪灵蛮兵也已支持。保留各生物的体型、皮肤外层和尸体外观。溺尸平时沿用原版游泳，受击时可以进入物理反应。
- 玩家和生物的近战按布娃娃的实际肢体判定。只要在攻击范围内且没有遮挡，伸出旧直立碰撞框的肢体也能打中。修复单人模式下弓箭穿过站立或倒地布娃娃的问题。弩发射烟花时也会触发释放动作。
- 「实验性动画行走」可在设置中开启，默认关闭。新版同步步态与身体朝向，改进走跑步频、摆臂与屈膝，受击时切入物理。空手僵尸近距离会用物理双臂伸向目标。「转体方式」可选物理迈步或整体旋转，默认整体旋转。急转和掉头时会先朝向路线再加速。
- 上台阶、跨低矮尸体时参考脚部接触反馈。冰面更滑，黏液块回弹更强。静止尸体会暂停物理步进，遇到受击、碰撞或支撑变化时可唤醒。尸体和倒地生物可以漂浮，也修复了静止漂浮的生物受击后突然失去浮力的问题。

### 伤口、血迹与存档

- 命中部位会留下伤口并短暂流血。身体血迹、护甲血迹、地面血迹和伤口贴图可分别开关。溅到周围其他生物的效果默认关闭。
- 血迹可在默认高清风格和原版像素风格之间切换。史蒂夫比例模型上的两种血迹都能从躯干跨过腰线流到腿上。新旧血迹可以叠加。像素血先快后慢地扩散，约 30% 不下流，其余大多沿世界重力方向在体表延伸 2–4 个像素。
- 恢复受击时的暗红血雾，菜单有关闭、普通、轻淡三档，默认普通。血滴和新鲜地面血迹从出现的第一帧起就受环境光照影响。
- 断肢可设为关闭、仅爆炸或开启，默认关闭。爆炸模式支持原版 TNT 和受支持的 TACZ 火箭弹、榴弹。开启档也允许剑和斧造成断肢。产生新断肢需要配套的原生库，已有断肢会随存档恢复。
- Forge 尸体跨区块卸载和世界重启时保存姿态、外观、装备、断肢和剩余寿命。恢复失败时保留快照。更新原生库前会校验用于回退的 DLL 备份。

**实机测试主要集中在普通僵尸和骷髅。** 其他已适配生物的实机测试较少，布娃娃支持仍属实验性。已有自动化测试覆盖部分场景，包括物理接管、尸体重载、水中中箭后保持浮力，以及台阶和跨尸体。

[Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.2...v0.3.3) · [Settings / 设置说明](docs/install.md#forge-settings)
