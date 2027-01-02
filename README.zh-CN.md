<h1 align="center">Delirium Physics in Minecraft</h1>

<p align="center">
  <b>Minecraft 人形生物的主动布娃娃物理</b><br>
  <sub>生物受击后会踉跄、撑墙、抓住边缘。支持 NeoForge 1.21.1 和 Forge 1.20.1，按版本选择一个 JAR 即可。</sub>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases"><img src="https://img.shields.io/github/v/release/SpringBridgee/Delirium-physics-in-Minecraft?label=release&color=2ea44f" alt="最新版本"></a>
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3-neoforge-1.21.1"><img src="https://img.shields.io/badge/NeoForge-1.21.1-e04e14" alt="NeoForge 1.21.1"></a>
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3"><img src="https://img.shields.io/badge/Forge-1.20.1-40597d" alt="Forge 1.20.1"></a>
  <img src="https://img.shields.io/badge/Windows-x64-0078d4" alt="Windows x64">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/SpringBridgee/Delirium-physics-in-Minecraft?color=blue" alt="许可证"></a>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar"><b>下载 NeoForge 1.21.1 版</b></a>
  &nbsp;·&nbsp; <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar"><b>下载 Forge 1.20.1 版</b></a>
  &nbsp;·&nbsp; <a href="https://www.curseforge.com/minecraft/mc-mods/delirium-physics">CurseForge</a>
  &nbsp;·&nbsp; <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/1.21.1/docs/install.md#中文安装说明"><b>NeoForge 安装说明</b></a>
  &nbsp;·&nbsp; <a href="docs/install.md#中文安装说明"><b>Forge 安装说明</b></a>
  &nbsp;·&nbsp; <a href="#当前进度">当前进度</a>
  &nbsp;·&nbsp; <a href="README.md">English</a>
</p>

> **0.4.3** 加入成年牛物理和六段动捕起身动作。打开暂停菜单里的僵尸图标，可以预览模型并分别调整各模组的联动选项。

| Minecraft | 加载器 | Java | 源码分支 | Windows x64 下载 |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.262+ | 21 | [`1.21.1`](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/1.21.1) | [NeoForge 0.4.3 JAR](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar) |
| 1.20.1 | Forge 47.2+ | 17 | [`main`](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/main) | [Forge 0.4.3 JAR](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) |

<p align="center">
  <img src="docs/media/hero.gif" width="640" alt="僵尸被推下墙，伸手抓住边缘挂住，然后松手落地">
  <br>
  <sub>被推下墙时，它伸手抓住边缘、挂住、再松手。全程没有一帧动画。</sub>
</p>

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/arrows.gif" width="100%" alt="僵尸中箭后踉跄，努力站稳">
      <br><b>打哪儿疼哪儿</b>
      <br><sub>每一箭都推动它射中的部位。它会踉跄、拼命站稳，箭也留在身上。</sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/stairs.gif" width="100%" alt="僵尸在楼梯口中箭，一路滚下楼梯">
      <br><b>滚下楼梯</b>
      <br><sub>在楼梯口中箭，脚下一空，顺着台阶一路滚下去。</sub>
    </td>
  </tr>
</table>

<h3 align="center">枪械</h3>

<p align="center"><sub>配合 <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero">TACZ（永恒枪械工坊：零）</a>（可选），不同枪种有各自的受击反应，倒地后仍可按身体部位命中。</sub></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><img src="docs/media/shotgun.gif" width="100%" alt="霰弹枪"><br><sub><b>霰弹枪</b></sub></td>
    <td width="33%" align="center" valign="top"><img src="docs/media/rifle.gif" width="100%" alt="步枪"><br><sub><b>步枪</b></sub></td>
    <td width="33%" align="center" valign="top"><img src="docs/media/pistol.gif" width="100%" alt="手枪"><br><sub><b>手枪</b></sub></td>
  </tr>
</table>

<p align="center"><sub><b>更多</b></sub></p>

<table>
  <tr>
    <td width="25%" align="center" valign="top"><img src="docs/media/shove.gif" width="100%" alt="推搡"><br><sub>推搡</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/fire.gif" width="100%" alt="着火"><br><sub>着火</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/tnt.gif" width="100%" alt="TNT"><br><sub>TNT</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/golem.gif" width="100%" alt="铁傀儡"><br><sub>铁傀儡</sub></td>
  </tr>
</table>

<p align="center"><sub>以上均为游戏内实录，只做了剪辑和缩小。</sub></p>

---

[Delirium Physics](https://github.com/PVCPC/delirium-physics) 将 Euphoria 风格的角色物理带到 Minecraft。推挤、箭矢和爆炸会让生物尝试踏步稳住身体，失足时还会伸手抓住边沿。Forge 也支持在平时使用动画，受击时切换到物理模拟。

> [!IMPORTANT]
> **把 [active-ragdoll-forge-0.4.3.jar](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) 放进游戏实例的 `mods/` 文件夹，启动 Forge 即可。** 模组会离线解压并校验内置物理引擎。升级时先移走旧版 Active Ragdoll JAR，保留已有配置和本机数据。联机时，服务端和所有客户端都装同一版本的 JAR。

> [!NOTE]
> **本项目几乎 100% 由 AI 编写**（[Claude Code](https://claude.com/claude-code) 和 Codex）。作者本人不会编程，只负责提需求、进游戏测试和反馈问题。难免有粗糙的地方。
> 会写代码的朋友非常欢迎来帮忙：修 bug、整理代码、加新功能，都欢迎直接提 PR。

## 当前进度

[Forge 0.4.3 更新记录](CHANGELOG.md#forge-1201-v043) · [安装、升级和配置](docs/install.md#中文安装说明) · [所有版本](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases)

Minecraft Java 1.20.1 · Forge 47.2+ · 64 位 Java 17 · Windows x64 · 支持 x86-64-v3（含 AVX2 和 FMA）的处理器。本页下方介绍 Forge 1.20.1 版，主要通过无头测试验证。[NeoForge 1.21.1 说明](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/1.21.1/README.zh-CN.md)

- **物理掉落物**由 Rapier 模拟碰撞、滚动和堆叠。默认接管布娃娃掉落的物品，可在设置中扩展到全部掉落物。支持自动拾取或对准物品右键拾取。
- **游泳与涉水**根据水深和体型选择姿势。游泳时保留转头、攻击和用弩动作，水面血迹会逐渐扩散消退。
- **死亡与装备**在新配置下，双手各有 92% 概率在死亡后稍延迟松手，物品从手部带着惯性落下。护甲和未松手的装备可以右键逐件取下，保留耐久、附魔与血迹。消失诅咒仍生效。尸体自然到期默认清除剩余装备，可将存档 `serverconfig/activeragdoll-equipment-server.toml` 中的 `expiredEquipment` 改为 `"DROP"`。手动执行 `/ragdoll clear` 会释放装备。

- 站立平衡和踉跄；被推、被撞；玩家走进布娃娃时会用身体推开它
- 按命中部位做受击反应（空手、武器）；箭会留在身上并出血；爆炸
- Forge 持续出血在新配置中默认开启。可在单人世界内的模组菜单关闭，服务器可在存档的 `serverconfig/activeragdoll-server.toml` 设置 `continuousBleeding = false`。开启后，普通伤口滴血约 10–30 秒，断肢切口最长约 45 秒。血液随当前姿态沿体表向低处流动，路径最长一格，可浸染衣物和护甲，并在地面形成有限大小的血泊。出血计时和体表血迹随实体保存，地面血迹沿用客户端清理规则。
- 骷髅、流浪者和凋零骷髅默认使用黑色伤痕和各自材质颜色的骨屑。打开单人世界设置里的「骷髅通用出血」，或在同一服务器配置文件中设置 `skeletonBlood = true`，可为新伤口恢复通用出血效果。
- [六段 CMU 动捕](docs/dev.md#get-up-clips)覆盖俯卧、仰卧和左右侧卧。起身途中受到轻击时，生物可以迈步稳住身体。
- 使用原版拴绳拖拽尸体，可将不同肢体分别拴到栅栏上。栅栏拴绳会随尸体存档。[操作说明](docs/corpse-leads.md)
- Forge 内置的 [Delirium SDK](native-patches/README.md) 支持撞击伤害。活体布娃娃高速撞墙或砸地时会受伤，同一次落地只扣一次血。
- Forge 的爆炸、锐器和高速撞击断肢可以分别开关。撞击和爆炸血迹按伤害量改变范围和密度，撞击痕迹集中在接触部位。
- Forge 重力枪按住使用键可抓住最远 24 格内准星所指的肢体，抓取点会随瞄准方向移动。摆动视角后松手可顺势甩出，抓持时按攻击键可强力推射。可在创造物品栏的工具与实用物品中找到，也可用 `/give @s activeragdoll:gravity_gun` 获取。
- 踉跄时伸手撑住方块，坠落时抓住并挂在边缘上
- 假人、活僵尸、尸体之间按身体部位互相碰撞
- 小僵尸使用 Delirium 单独拟合的身体，保留原版的大头和短四肢
- 物理步态能随寻路转向，并在小落差处调整落脚高度
- 四肢渲染成可平滑弯曲的网格；手持物品和盔甲跟着物理身体走
- 装了 [永恒枪械工坊：零](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero)（TACZ，可选）时，枪械命中会按枪种（手枪、冲锋枪、步枪、狙击枪）触发不同的中弹反应；霰弹枪的弹丸合成一次冲击；爆头会打在头上；倒在地上的身体也能被打中
- **骷髅**也有同样的物理身体（用骷髅自己的贴图和细四肢），并且用物理方式拉弓：双臂举向目标、两手在身前碰在一起，躯干交给平衡器，没有动画
- 站在地上的生物能主动面向目标，持弓生物能边侧移边瞄准

## 已知限制

- 开源替代参数和本机导出在体型、受击和起身等细节上有差异。大角度转身有时需要多迈几步。
- 支持僵尸、骷髅及变体、猪灵、掠夺者等人形生物，以及成年牛。部分生物与《百年战争》联动的实机测试较少。枪械回归使用 TACZ 1.2.0。
- Fabric 0.3.1 的功能较少，不支持 Forge 版的独立启动、骷髅和 TACZ。

## 游玩

新装后进入世界，在 `logs/latest.log` 中可看到 `Delirium Physics 100 ready (standalone`。独立模式使用开源 [no-game 0.9.3](native-patches/standalone/README.md) 参数和模组自带的起身动作。已有完整本机导出的玩家默认会沿用旧数据，切换方式见[安装说明](docs/install.md#中文安装说明)。

有命令权限时，输入 `/ragdoll` 生成假人，`/ragdoll shove [力度]` 推开附近的身体，`/ragdoll clear` 清理已加载的布娃娃并释放剩余装备。

## 开发

- [开发指南](docs/dev.md)介绍编译、测试、代码结构和项目约定。
- [可选的本机数据](docs/data-setup.md)介绍本机模式使用的文件及其用途。

## 许可证

代码采用 [GPL-3.0-only](LICENSE)。CMU 动捕数据的单独授权条款和其他第三方声明见 [THIRD_PARTY.md](THIRD_PARTY.md)。
本项目与 Rockstar Games、Take-Two Interactive、NaturalMotion、Mojang、Microsoft 均无关联，也未获得其认可。
