<h1 align="center">Delirium Physics in Minecraft</h1>

<p align="center">
  <b>把 GTA IV 的 Euphoria 物理搬进 Minecraft。</b><br>
  <sub>身体靠肌肉驱动，而不是动画：它会自己保持平衡、踉跄、抓住边缘、摔倒。</sub>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/latest"><img src="https://img.shields.io/github/v/release/SpringBridgee/Delirium-physics-in-Minecraft?label=release&color=2ea44f" alt="最新版本"></a>
  <img src="https://img.shields.io/badge/Minecraft-1.20.1-62b47a" alt="Minecraft 1.20.1">
  <img src="https://img.shields.io/badge/Forge-47.2%2B-e04e14" alt="Forge 47.2+">
  <img src="https://img.shields.io/badge/Windows-x64-0078d4" alt="Windows x64">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/SpringBridgee/Delirium-physics-in-Minecraft?color=blue" alt="许可证"></a>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/latest"><b>下载</b></a>
  &nbsp;·&nbsp; <a href="docs/install.md"><b>安装说明</b></a>
  &nbsp;·&nbsp; <a href="#当前进度">当前进度</a>
  &nbsp;·&nbsp; <a href="README.md">English</a>
</p>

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

<p align="center"><sub>配合 <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero">TACZ（永恒枪械工坊：零）</a>（可选附属）：按枪种使用 GTA IV 原版中弹反应，爆头打在头上，倒地的身体也能被打中。</sub></p>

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

给 Minecraft 的人形生物加上主动布娃娃物理，由 [Delirium Physics](https://github.com/PVCPC/delirium-physics) 驱动。Delirium 是 GTA IV 里 Euphoria 角色物理的移植版。身体不靠动画，而是靠肌肉站着：推它、打它、用箭射它、炸它时，僵尸会自己保持平衡、踉跄、伸手撑、抓住边缘、摔倒，然后再爬起来。

> [!IMPORTANT]
> **需要你自己有一份 PC 版《侠盗猎车手 IV：完整版》**（Steam，1.2.0.59 版本）。Delirium 会从你的游戏里读取数值和角色数据。本模组不附带任何 GTA IV 的内容；你从自己的游戏里导出的文件只能在自己电脑上用，不要分享给别人。

> [!NOTE]
> **本项目几乎 100% 由 AI 编写**（[Claude Code](https://claude.com/claude-code) 和 Codex）。作者本人不会编程，只负责提需求、进游戏测试和反馈问题。难免有粗糙的地方。
> 会写代码的朋友非常欢迎来帮忙：修 bug、整理代码、加新功能，都欢迎直接提 PR。

## 当前进度

[Forge v0.3.9 更新记录](CHANGELOG.md#forge-v039-更新)

早期实验版本。支持 Minecraft 1.20.1 的 Forge（已发布 0.3.9）和 Fabric（已发布 0.3.1），仅限 Windows x64。

已经能用的（通过了无头测试，游戏内的实际手感还在试）：

- 站立平衡和踉跄；被推、被撞；玩家走进布娃娃时会用身体推开它
- 按命中部位做受击反应（空手、武器）；箭会留在身上并出血；爆炸
- Forge 持续出血在新配置中默认开启。可在单人世界内的模组菜单关闭，服务器可在存档的 `serverconfig/activeragdoll-server.toml` 设置 `continuousBleeding = false`。开启后，普通伤口滴血约 10–30 秒，断肢切口最长约 45 秒。血液随当前姿态沿体表向低处流动，路径最长一格，可浸染衣物和护甲，并在地面形成有限大小的血泊。出血计时和体表血迹随实体保存，地面血迹沿用客户端清理规则。
- Forge 尸体装备：护甲和双手物品在死亡时保留于布娃娃，右键优先取下命中部位的装备，再依次取出其他装备；每次一件，保留耐久、附魔和血迹。背包满时落在玩家脚边，尸体到期清理时释放剩余装备；消失诅咒仍生效。持拴绳与副手交互不触发取装备。
- 骷髅、流浪者和凋零骷髅默认使用黑色伤痕和各自材质颜色的骨屑。打开单人世界设置里的「骷髅通用出血」，或在同一服务器配置文件中设置 `skeletonBlood = true`，可为新伤口恢复通用出血效果。
- 死亡后变成布娃娃尸体；用 GTA IV 原版动画从趴着或仰面的姿势起身
- 使用原版拴绳拖拽尸体，可将不同肢体分别拴到栅栏上。栅栏拴绳会随尸体存档。[操作说明](docs/corpse-leads.md)
- Forge 的活体布娃娃高速撞墙或砸地时会受伤，同一次落地只扣一次血。该功能需要配套的 [Delirium SDK](native-patches/README.md)。
- Forge 的爆炸、锐器和高速撞击断肢可以分别开关。撞击和爆炸血迹按伤害量改变范围和密度，撞击痕迹集中在接触部位。
- Forge 重力枪按住使用键可抓住最远 24 格内准星所指的肢体，抓取点会随瞄准方向移动。摆动视角后松手可顺势甩出，抓持时按攻击键可强力推射。可在创造物品栏的工具与实用物品中找到，也可用 `/give @s activeragdoll:gravity_gun` 获取。
- 踉跄时伸手撑住方块，坠落时抓住并挂在边缘上
- 假人、活僵尸、尸体之间按身体部位互相碰撞
- 小僵尸使用 Delirium 单独拟合的身体，保留原版的大头和短四肢
- 物理步态能随寻路转向，并在小落差处调整落脚高度
- 四肢渲染成可平滑弯曲的网格；手持物品和盔甲跟着物理身体走
- 导出一次数值文件后，就可以不再依赖 GTA IV 本体运行（见 [docs/install.md](docs/install.md)）
- 仅 Forge：装了 [永恒枪械工坊：零](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero)（TACZ，可选）时，枪械命中会按枪种（手枪、冲锋枪、步枪、狙击枪）使用 GTA IV 原版的中弹反应；霰弹枪的弹丸合成一次冲击；爆头会打在头上；倒在地上的身体也能被打中
- 仅 Forge：**骷髅**也有同样的物理身体（用骷髅自己的贴图和细四肢），并且用物理方式拉弓：双臂举向目标、两手在身前碰在一起，躯干交给平衡器，没有动画
- 仅 Forge：站在地上的生物能主动面向目标，持弓生物能边侧移边瞄准

还没做好 / 已知问题：

- 大角度转身仍可能需要迈好几步，尤其是目标在背后时
- Forge 版还支持尸壳、溺尸、流浪者、凋零骷髅、猪灵、猪灵蛮兵、僵尸猪灵、掠夺者、卫道士和唤魔者。目前游戏内测试主要集中在普通僵尸和骷髅，其余所列生物的实机测试较少，布娃娃适配仍属实验性。
- Fabric 版落后于 Forge：没有骷髅，也没有 TACZ；新功能先做 Forge
- 僵尸被打后经常用手捂脖子（GTA IV 的“捂伤口”反应），之后可能会减弱
- 顶着布娃娃一直走，会像推土机一样推着它走
- TACZ 的中弹反应只做了无头调参，也只用 TACZ 1.2.0 测过，游戏内手感还在试
- SDK 里已有但还没接进来的：摔倒时撑地、高处坠落、受惊缩身、扑倒、被载具撞（矿车、船）、玩家自己被撞的反应
- 有一个无头测试（`standingWoundedZombieCanStepAfterAHeadHit`）在用 release 配置编译的 SDK 跑整套测试时偶尔失败；dev 配置编译的版本能通过

## 游玩

Windows x64 的 Forge 版本支持在单人世界内导出。把发布的 JAR 放入 `mods`，将[配套 SDK](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.3.8/delirium_physics.dll) 放入 `config/activeragdoll`。进入世界后按 T 打开聊天栏，点击 `/ragdoll-export`，粘贴**直接包含 `GTAIV.exe` 的文件夹**的完整路径，再按回车。导出和启用状态会显示在聊天栏。

从 [Releases](../../releases) 下载模组。独立服务器、Fabric 和旧版 Forge 请按 [安装文档](docs/install.md) 手动配置。

成功导出后，模组可以直接使用本机的导出文件运行。请把从自己的 GTA IV 导出的文件留在本机。

游戏内命令：`/ragdoll` 在面前生成一个测试假人，`/ragdoll shove [力度]` 推开附近的身体，`/ragdoll clear` 清除它们。

## 开发

- [docs/dev.md](docs/dev.md)：编译、测试、代码结构、踩过的坑
- [docs/data-setup.md](docs/data-setup.md)：从 GTA IV 读了什么、每个文件做什么用

## 许可证

GPL-3.0-only，见 [LICENSE](LICENSE)。Delirium、Fabric、Forge、JNA 及相关游戏的说明见 [THIRD_PARTY.md](THIRD_PARTY.md)。
本项目与 Rockstar Games、Take-Two Interactive、NaturalMotion、Mojang、Microsoft 均无关联，也未获得其认可。

- 死亡脱手：新配置中，双手物品分别有 92% 概率在死亡后短暂延迟，从实际手部位置带惯性落下，否则仍握在手中，可右键取下；护甲保留。可在世界 serverconfig 的 `activeragdoll-equipment-server.toml` 中调整 `heldItemReleaseChance`（0–1）。
