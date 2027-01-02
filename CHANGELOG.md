# Changelog / 更新记录

## Forge 1.20.1 v0.4.3

[Download / 下载 JAR](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) · [Installation / 安装说明](docs/install.md) · [SHA-256](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/SHA256SUMS.txt)

- Adult cows can lose their footing and recover. Humanoids choose from six get-up motions and can stagger through a light hit as they rise. Moving targets keep their arrow knockback.
- Grab a limb with the gravity gun. Slash marks follow the swing, and wounds on the side or back of the head can leave trails down the shirt.
- Preview the model from the pause menu. Tune Better Combat, Hundred Years War and TaCZ separately. Experimental melee contact is off by default.
- Updated physics scheduling and pose synchronization. Replace the old JAR on every client and the server. Keep existing settings.

- 成年牛也能失衡倒地、重新站起。人形生物根据倒姿选择六段起身动作之一，起身时受到轻击可以踉跄稳住。修复移动中箭后突然回到原位的问题。
- 重力枪可抓住准星所指的肢体。挥砍会留下有方向的伤痕，侧头和后脑的血迹能顺着肩颈流到衣服上。
- 暂停菜单新增模型预览和分类设置。Better Combat、《百年战争》和 TaCZ 可分别调整，实验性近战接触判定默认关闭。
- 优化物理任务调度和姿态同步。升级时保留配置，同步更换服务端和所有客户端的 JAR。

### Development history / 开发记录

### Forge 1.20.1 v0.4.2.8

- Wait for all native physics jobs before releasing a body after an error or interruption. Retain a corpse pose that arrives before the entity spawns.
- Share client pose interpolation and reuse per-body scratch memory for contacts, turns and ropes. Simulation frequency, contact resolution and packet layout are unchanged.
- Separate get-up motion, navigation recovery and terrain damage. Add a Windows physics test command and a build check for loader-independent code.

- 修复并行物理任务异常或中断时可能提前释放物理体的问题。尸体姿态包先于实体抵达时，保留最新姿态。
- 活体和尸体共用姿态插值，碰撞、转身和绳索计算复用各自物理体的临时内存。模拟频率、碰撞精度和网络格式保持不变。
- 分离起身动作、寻路恢复和地形伤害逻辑。新增 Windows 物理测试命令和共享核心独立编译检查。

### Forge 1.20.1 v0.4.2.7

- Only Hundred Years War soldiers use the soldier gaze option. Zombies, skeletons and other mobs keep their physical head movement.
- Head wounds can now leave a thin trail on the chest, sleeve or back even if the head tilts during a hit. A wet wound can resume flowing once the head comes back over the collar. Ground stains and blood mist are unchanged.
- Living humanoids can return to physical balance before the final straight stance of the get-up animation. The transition uses the current pose and checks for support under a foot.

- “士兵视线”只作用于百年战争士兵。僵尸、骷髅等生物的头部继续随物理姿势运动。
- 头部伤口的细血迹可以流到前胸、肩袖或后背。受击时歪头导致血流中断，回正后仍可继续流到衣服上。地面血迹和血雾保持原样。
- 人形生物起身接近尾声、脚下有支撑时，从当前姿势直接恢复物理平衡，跳过最后的立正动作。

### Forge 1.20.1 v0.4.2.6

- Humanoid limbs now share joint rotations across identical poses and transform each distinct point once per layer. Skin, clothing, armor and shadows keep their full geometry. Physics runs at the same rate.
- Hundred Years War soldiers using Better Combat spear or pike thrusts can hit only their selected target in front of them. They must turn before hitting someone beside or behind them. Swing attacks retain their existing area of effect.

- 人形生物四肢在姿势相同时复用关节旋转，每层模型的同一位置只计算一次。保留皮肤、衣物、护甲和阴影的完整细节，物理模拟频率不变。
- 修复百年战争士兵用 Better Combat 长矛突刺时能同时刺中四周敌人的问题。每次突刺只判定正前方的锁定目标，攻击侧后方敌人需要先转身。普通挥砍保留原有范围。

### Forge 1.20.1 v0.4.2.5

- Standalone physics now picks from six CMU motion captures for getting up face down, face up or on either side. A humanoid with a foot under its weight can keep pushing up through a light hit, then stagger and regain balance. Heavy hits can still knock it down.
- Fixed a sudden forward jump when a pursuing humanoid resumed walking after an arrow hit, including hits from bows with Punch.
- Wet wounds on the sides and back of the head now leave visible trails on the shoulders or back. Ground stains and blood mist are unchanged.

- 独立版接入六段 CMU 起身动捕。人形生物会根据俯卧、仰卧或左右侧卧姿势选择动作。起身途中脚下有支撑时，受到轻击可以继续蹬地、踉跄找回平衡。重击仍能将其打倒。
- 修复追击中的人形生物中箭后，恢复行走时突然向前跳回的问题，包括带「冲击」附魔的弓射出的箭。
- 头部左右两侧和后脑的新鲜伤口会在肩头或后背留下可见的流痕。地面血迹和血雾保持不变。

### Forge 1.20.1 v0.4.2.4

- Bleeding out now takes 15 seconds, up from 6. The health threshold and chance stay the same. The drain remains silent and causes no hurt flash.
- A wet head wound can leave a thin trail across the collar and onto the chest, shoulder or back. Once on the torso, the stain stays in place as the head turns.
- With limb injuries enabled, wounded arms and legs lose some physical joint strength and regain it as they heal. This causes no extra damage.

- 倒地挣扎的失血时间从 6 秒延长到 15 秒。触发血量和概率不变，持续失血仍然没有受伤音效和红闪。
- 头部伤口的血迹可以沿着下巴或脸侧流过领口，延伸到前胸、肩侧或后背。转头时，已经留在躯干上的血迹会留在原处。
- 开启「肢体受伤」后，受伤侧的手臂和腿会暂时失去部分关节力量，随后逐渐恢复。这个效果不会额外扣血。

### Forge 1.20.1 v0.4.2.3

- Grounded arrow hits now carry the body backwards through its first balance step. An approaching zombie can step back and cover the wound without bouncing upwards.
- When a hit drops a living humanoid below 25% health, it has a 35% chance to collapse, reach for the wound and bleed out over six seconds. Skeletons are excluded. The drain causes no hurt sound or red flash. A totem can still save the mob.
- Native upper-body physics now guides reaching, pursuit, weapon stances and aiming while the legs balance. Hard collisions can trigger a stumble, a wall reaction or a fall over a low edge.

- 修复站姿重置抵消箭矢击退的问题。迎面走来的僵尸中箭后也能后退、捂住伤口，避免额外向上弹起。
- 受支持的非骷髅人形生物受创后，血量从至少 25% 降至 25% 以下时，有 35% 概率倒地捂伤，在 6 秒内失血死亡。每次跨过阈值只判定一次。持续失血不会产生受伤音效或红闪，不死图腾仍可生效。
- 追击、伸手、持械备战和瞄准时引入原生半身物理，双腿继续自主平衡。强烈碰撞可能引发踉跄、撞墙防护或沿矮墙翻跌。

### Forge 1.20.1 v0.4.2.2

- The **Mods** tab now groups seven switches by integration. All seven default to on. Each client controls weapon poses and melee blending. The server controls the other five settings.
- The new **Mob gun poses** switch controls how humanoids carry, aim and swim with TaCZ guns. Turning it off restores the regular grip. Mobs can still fire, take damage and drop a gun when a hand is injured. TaCZ supplies the guns. Mobs Use Gun TACZ can teach mobs to use them.
- Standing humanoids can reach for a torso wound again after an arrow hit. They keep horizontal knockback without the extra upward bounce, including with Punch.

- 「模组兼容」按 Better Combat 与 Better Mob Combat、百年战争、TaCZ 与 Mobs Use Gun TACZ、通用设置分为四组。七项开关默认开启。各客户端可调整「武器动作」和「近战动作平滑」，其余五项由服务端控制。
- 新增「人形生物持枪动作」，控制持枪、瞄准和游泳时的托枪姿势。关闭后使用普通持物动作，保留开火、枪伤和手部受伤掉枪。TaCZ 提供枪械，搭配 Mobs Use Gun TACZ 可让生物主动开火。
- 站稳的人形生物被箭射中躯干后，能再次伸手捂住伤口。普通箭和带「冲击」附魔的弓射出的箭都保留水平击退，避免额外向上弹起。

### Forge 1.20.1 v0.4.2.1

- **Mods** now has six switches for weapon poses, smooth melee transitions, slash direction, extra spear knockback, soldier gaze and TaCZ hit reactions. All six default to on. Hundred Years War soldiers slow down at melee range and keep stepping through a hit. The attack no longer pushes the attacker’s chest forward.
- 「模组兼容」新增六个独立开关，默认开启，涵盖武器动作、近战动作平滑、挥砍血迹方向、长矛追加击退、士兵视线和 TaCZ 分枪种受击。百年战争士兵接近对手时改用小步，持械命中后能继续调整脚步，减少出手时向前摔倒的情况。

### Forge 1.20.1 v0.4.2

- [#45](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/pull/45) adds experimental weapon contact, parries and counterattacks. Enable **Motion → Melee contact** in a world or set `meleeContact = true` in `serverconfig/activeragdoll-animation-server.toml`. It defaults to off. Grounded mobs keep horizontal arrow knockback without the extra lift in either mode. Update modded clients and servers together.
- [#45](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/pull/45) 新增按武器轨迹判定命中、招架和反击的实验功能，默认关闭。进入存档后在「物理与动作 → 近战接触判定」中开启，专用服务器可在存档的 `serverconfig/activeragdoll-animation-server.toml` 中设置 `meleeContact = true`。两种模式下，站在地面上的生物中箭时都保留水平击退，去掉额外的向上弹跳。联机时请一同更新模组客户端和服务端。

- A damaged suspended pose now falls back to a fresh stance while keeping limb loss. Expired hand injuries no longer make a later elbow graze drop the weapon. A physical item crossing a simulation region advances once per tick in either direction.
- Multiple wounds from the same shot or impact share one mark update. Rendering reuses limb poses within a draw and skips invisible skin marks. Dedicated servers choose item collision shapes independently of player resource packs. Update the server and clients together.
- Better Combat hammers and maces keep their blunt hit effects even when they use a sword animation. A single cow failing to initialize no longer disables all cows. Humanoids slow their final steps on level ground to reduce forward falls when a path ends after climbing.

- 损坏的临时姿态会自动重建，保留已有断肢。过期的手腕伤不再导致之后的轻微肘击缴械。物理掉落物双向跨区时每刻只步进一次。
- 同一批枪击或撞击产生的多处伤口只同步一次。绘制时复用肢体姿态，跳过完全透明的皮肤血迹。专用服务器统一决定掉落物碰撞形状。联机时请一同更新服务端和客户端。
- Better Combat 的锤、钉锤等钝器即使使用挥剑动画，也保留钝击反馈。单头牛初始化失败不再导致所有牛停用物理。人形在平地接近寻路终点时提前收步，减少上完台阶后急停前扑。

### Forge 1.20.1 v0.4.1.8

- Supported humanoids now carry, aim and swim with TaCZ guns. With limb injuries enabled, a wrist or hand hit can disarm a rifle carrier. A pistol only requires the trigger hand. Hundred Years War soldiers keep their rifles level when they stop pursuing but continue aiming.
- 受支持的人形生物持 TaCZ 枪械时会举枪瞄准，游泳时单手托枪。启用肢体受伤后，击伤手腕或手掌可让步枪脱手，手枪则需要击伤握枪手。《百年战争》士兵停追后继续瞄准时，枪口不再下压。
- Recognized Better Combat slashes direct both the mist and the wound on the struck part. Sword thrusts leave a puncture. Custom animations without a known direction keep the default effect.
- Better Combat 的挥砍方向会同时影响血雾和命中部位的划痕。剑的突刺留下刺伤，无法判断方向的自定义招式沿用默认效果。

- Physical cows now push off through their legs. Walking uses staggered steps and faster movement pairs diagonal legs. The visible hooves swing about the actual shoulder and hip pivots. Hits interrupt the stride immediately.
- 修复成年普通牛移动时身体滑行、前腿前伸和四蹄高频抖动的问题。慢走时四蹄错开迈步，跑动时对角交替。蹄子相对各自的肩、髋关节前后摆动，受击时立即中断迈步。

### Forge 1.20.1 v0.4.1.7

- Adult cows use the Delirium Playroom farm cow and its 26-part quadruped controller. Navigation requests a direction and speed. The physical body moves the host and remains interactive after death.
- The client smooths successive poses at render time. Arrows and picking follow the same interpolated limbs. Hard turns and uneven terrain remain experimental.
- Hits leave blood on the struck part. Wounds stay with the carcass, and additional hits can leave new marks. Existing blood settings apply.
- 成年普通牛改用 Delirium Playroom 的 26 部位四足控制器。寻路提供方向和速度，物理身体决定实际位移。重推可以把活牛撞倒，倒地后沿用上游分阶段起身动作，死亡后保留同一具物理身体。
- 客户端平滑显示连续姿势，箭矢和瞄准判定跟随同一套关节。急转和复杂地形仍在测试中。
- 牛的伤口和血迹跟随命中部位，死亡后保留，尸体再次受击也会出血。沿用现有血液设置。

### Forge 1.20.1 v0.4.1.6

- Adult cows keep a physical body in simulation range when animated locomotion is disabled. Hooves seek support on block shapes. Impacts interrupt the stride and reduce traction during recovery.
- Arrows attach to the part they hit and stay through recovery and death. Players can shove cows, strike a corpse, or shoot it with arrows and TACZ rounds.
- 关闭动画行走时，模拟范围内的成年普通牛持续使用四足物理。牛蹄根据方块碰撞形状选择落点，受击时腿部会卸力，再逐步恢复支撑。
- 普通箭矢随命中部位移动，恢复和死亡时保留。玩家可以撞动活牛或尸体，倒地后也可继续近战击打、射箭或用 TACZ 射击。

### Forge 1.20.1 v0.4.1.5

- Adult cows bend their front knees and hind hocks as they walk. Impacts drive a separate four-legged simulation with block contacts, recovery and a temporary physical body on death. Vanilla AI and loot remain in control. Calves and mooshrooms are unchanged.
- 成年普通牛走路时会弯曲前腿腕关节和后腿跗关节。受击后启用独立的四足物理模拟，可与方块碰撞、恢复站姿，死亡后短暂保留物理尸体。保留原版 AI 和掉落，小牛与哞菇不变。

### Forge 1.20.1 v0.4.1.4

- New configurations use automatic pickup again. Right Click applies only to drops under physics simulation. Other items retain vanilla pickup and no longer intercept Use. Existing pickup settings are preserved.
- 新配置恢复默认自动拾取。开启右键拾取后，只有参与物理模拟的掉落物需要右键。普通掉落物沿用原版自动拾取，也不再拦截右键操作。已有拾取设置保持不变。

### Forge 1.20.1 v0.4.1.3

- Armed Hundred Years War and Better Mob Combat humanoids now aim for the exposed upper body. A swing shifts weight once, with less forward impulse when the attacker is already advancing or in close contact.
- Better Combat spear thrusts give upright targets a short horizontal push. Ordinary player melee, damage, and the original reach checks are unchanged.
- Physical walkers look ahead and track opponents during melee. Hits, falls and recovery take priority.
- Corrected the gravity gun's hand transforms. Its pull now attaches to the selected limb so the rest of the body can swing underneath.

- 百年战争和 Better Mob Combat 的持械人形会朝躯干出手，前方手臂仍可先中招。一次横扫只前冲一次，已在前进或贴身时减少额外前冲。
- Better Combat 长矛突刺会让站立目标连续后退几步。保留普通玩家近战、伤害数值和原有距离判定。
- 物理行走时看向前方，近战跟随对手。受击、失衡和起身时交还物理控制。
- 修正重力枪左右手持枪方向。抓取时由准星命中的肢体受力，身体可自然下垂和摆动。

### Forge 1.20.1 v0.4.1.2

- Interrupted melee attacks during physical recovery, including queued Hundred Years War and Better Mob Combat swings. Projectiles already in flight keep their original damage.
- Added optional Player Animator arm and held-item tracks for Better Combat mobs and Hundred Years War soldiers. The rig keeps its segmented elbows and physical lower body.
- Skip color-only blood decals during Oculus/Iris shadow rendering. The main pass keeps the existing ground stains, droplets and mist.

- 倒地和起身期间拦截近战攻击，并取消百年战争和 Better Mob Combat 已排队的挥击。倒地前已发射的箭仍可命中。
- 可选接入 Better Combat 生物和百年战争士兵的手臂与持物动作，保留分段手肘和下肢物理。
- 跳过 Oculus/Iris 阴影通道中的重复血迹绘制，正常画面的地面血迹、血滴和血雾保持原样。

### Forge 1.20.1 v0.4.1.1

- Pixel-style skin wounds use the 0.3.3 pattern and thin trails again, with 25% more base wound pixels on average. Continuous bleeding no longer paints overlapping wet patches on pixel-style skin. Armor, mist, splashes and ground and water effects retain their existing rendering.
- New configurations use the shared PIXEL blood style, slim skeleton projectile hitboxes and right-click pickup. Explosions and severe impacts can sever limbs by default. Blades remain off. Existing settings are preserved.

- 身体像素伤口恢复 0.3.3 的形状和细流痕，基础伤口格数平均增加 25%。持续出血时，皮肤不再反复叠加大片浸染。护甲、血雾、飞溅、地面和水面血迹的绘制逻辑保持不变。
- 新配置默认使用共用的像素血迹风格、细骷髅弹射物判定箱和右键拾取。默认开启爆炸和剧烈撞击断肢，刀斧断肢仍关闭。保留已有设置。

## Forge v0.4.1

**Minecraft Java 1.20.1 · Forge 47.2+ · 64-bit Java 17 · Windows x64 · x86-64-v3 CPU (AVX2 and FMA)**

[**Download Active Ragdoll 0.4.1**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.1/active-ragdoll-forge-0.4.1.jar) · [Installation guide](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.1/docs/install.md)

**One JAR now includes the physics engine.** Close Minecraft or stop the server, remove the old Active Ragdoll JAR and put `active-ragdoll-forge-0.4.1.jar` in `mods/`. Start Forge. For multiplayer, install the same version on the server and every client.

- The JAR includes the Windows x64 SDK from 0.4.0. At startup the mod unpacks it offline, verifies its SHA-256 and restores a missing or corrupted copy from the JAR.
- Keep your existing settings and local exports. The bundled engine ignores the old `library=` override and leaves manually installed DLLs untouched. Fresh installs use standalone physics.
- The release JAR excludes development GameTest classes and structures. Fabric 0.3.1 is unchanged.

### 中文更新说明

[**下载 Active Ragdoll 0.4.1**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.1/active-ragdoll-forge-0.4.1.jar) · [安装与升级](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.1/docs/install.md#中文安装说明)

**物理引擎已内置，只需安装一个 JAR。** 退出游戏或关闭服务端，移走旧版 Active Ragdoll JAR，把 `active-ragdoll-forge-0.4.1.jar` 放进 `mods/` 后启动 Forge。联机时服务端和所有客户端都装同一版本。

- 沿用 0.4.0 的 Windows x64 物理引擎。启动时离线解压并校验 SHA-256，缓存文件丢失或损坏时会从 JAR 恢复。
- 升级可保留已有配置和本机导出。模组会忽略旧的 `library=` 设置，保留手动安装的 DLL。新装默认使用独立模式。
- 发布包移除了开发用的 GameTest 测试类和结构文件。Fabric 0.3.1 保持不变。

[SDK source / 配套 SDK 源码](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-sdk-0.4.0-source.zip) · [SHA-256](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.1/SHA256SUMS.txt) · [Full comparison / 提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.4.0...v0.4.1)

## Forge v0.4.0

**Minecraft 1.20.1 · Forge 47.2+ · Windows x64 · x86-64-v3 (AVX2 and FMA)**

[**Download Active Ragdoll 0.4.0 for Windows x64**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-forge-0.4.0-windows-x64.zip) · [Installation guide](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.0/docs/install.md)

**No GTA IV installation or export is needed, even on first launch.** Close Minecraft, remove the old Active Ragdoll JAR, then extract the Windows ZIP into the instance directory containing `mods` and `config`. **Replace both the JAR and DLL when upgrading.** The separate JAR needs the matching SDK. Existing local exports can stay in place.

- **Standalone physics.** The SDK includes [open replacement data](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.0/native-patches/standalone/README.md) from the no-game 0.9.3 port. The mod supplies front and back get-up poses. By default, a complete local export still takes priority. To force the new profile, set `profile=standalone` in `config/activeragdoll/activeragdoll.properties` and restart. Body fit, movement and recovery can differ between profiles.
- **Equipment.** Injured Hundred Years War soldiers no longer duplicate shields when switching hands. A cancelled weapon drop during death returns the item to the corpse, respecting Vanishing. Manual `/ragdoll clear` releases equipment. Natural expiry still clears it by default. Merging ragdoll gear preserves its remaining lifetime.
- **Swimming.** Rendering, projectile checks and physics handoff use the synchronized stroke phase. Shallow water allows standing. Surface swimmers sit in the water and can look around, swing weapons and use crossbows. Wounds keep bleeding after navigation resumes, and invisible water stains skip mesh generation.
- **Movement.** Improved turning, ledge release, recovery from non-lethal head hits and foot placement near obstacles and resting bodies.

Headless testing covered both physics profiles, TACZ 1.2.0 and Hundred Years War 0.8.0r-fix4 and 0.8.2. Visual behavior and live multiplayer still need in-game verification. Fabric 0.3.1 keeps its original setup. Thanks to PVCPC, ronokopl and lihogloglo for Delirium Physics and the standalone replacements.

### 中文更新说明

[**下载 Windows x64 整合包**](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-forge-0.4.0-windows-x64.zip) · [安装与升级](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/v0.4.0/docs/install.md#中文安装说明)

**Forge 0.4.0 首次启动就能使用物理功能，无需安装或导出 GTA IV。** 适用于 Minecraft 1.20.1、Forge 47.2+ 和支持 x86-64-v3（含 AVX2、FMA）的 Windows x64 电脑。关闭游戏，移走旧版 Active Ragdoll JAR，将整合包解压到含有 `mods` 和 `config` 的游戏实例根目录。**升级请同时更换 JAR 和 DLL**，单独的 JAR 仍需配套 SDK。

- **独立物理**使用社区 no-game 0.9.3 的开源替代参数和模组自带的正反面起身动作。默认优先沿用完整的本机导出。保留旧文件时，可在 `config/activeragdoll/activeragdoll.properties` 里设置 `profile=standalone`，重启后切换。两种模式的体型、动作和恢复细节会有差别。
- **装备**修复了《百年战争》士兵换手复制盾牌、死亡时掉落被取消导致武器丢失，以及合堆刷新装备寿命的问题。手动 `/ragdoll clear` 会释放剩余装备，自然到期仍默认清除，消失诅咒继续生效。
- **游泳**统一了划水动画、命中判定和物理接管的相位。修复浅滩误游泳、水面悬空、游泳时缺少转头和攻击动作。游泳恢复后伤口继续计时，水面血迹淡至不可见后停止生成网格。
- **移动**改善了转身、松开攀挂、非致命头部受击后的平衡，以及绕过窄障碍和跨越静止尸体时的落脚。

无头测试覆盖了两种物理模式、TACZ 1.2.0 和《百年战争》0.8.0r-fix4、0.8.2。尚未在图形客户端和真实多人环境中实测。Fabric 0.3.1 沿用原安装方式。感谢 PVCPC、ronokopl 和 lihogloglo 的开源工作。

[SDK source / 配套 SDK 源码](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-sdk-0.4.0-source.zip) · [SHA-256](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/SHA256SUMS.txt) · [Full comparison / 提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.9...v0.4.0)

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
