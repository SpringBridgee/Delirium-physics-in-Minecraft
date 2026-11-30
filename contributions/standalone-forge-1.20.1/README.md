# Active Ragdoll Forge 1.20.1 开发项目

本项目从用户提供的 `私人-active-ragdoll-forge-0.2.1.jar` 反编译还原，用于继续开发。原始模组由 SpringBridgee 创作，许可证为 GPL-3.0-only。还原的代码可能与作者原始源码在变量名、注释和部分结构上不同。

## 环境

- Minecraft 1.20.1 / Forge 47.4.10
- JDK 17 或更高版本
- Windows x64（Delirium Physics 的本地库为 Windows DLL）

## 构建

在本目录运行：

```powershell
.\gradlew.bat build
```

构建结果在 `build/libs/`。`src/main/resources/assets/activeragdoll/lang/` 已补齐英文和简体中文实体名称。

## 物理运行依赖（本贡献不包含私人数据）

此源码快照不包含 GTA IV 导出数据、Delirium DLL、私人配置或已构建的模组 JAR。
本地开发版本支持从 `src/main/resources/private-config/` 打包个人依赖；该目录被忽略，不在此贡献中。
从公开源码构建出的 JAR 仍需要用户依据上游文档提供合法的个人运行依赖，不能视为免依赖发行版。

## 验证范围

源码已在 ForgeGradle 下编译。尚未验证实际游戏启动、Mixin 注入或 TACZ 联动。由于源码由字节码反编译还原，修改功能后需要做游戏内回归测试。

## 物理反应调整

- 默认摸伤口动作已恢复原有时序；头部与颈部命中单独使用 `NO_NECK_REACH` 反应集，避免反复抓脖子。旧版内置 `taskparams.txt` 会在未被手动修改时自动升级。
- 玩家与活体布娃娃或尸体相撞时，碰撞盒施加的速度受到限制，玩家会有短促反冲。
- 活体僵尸会对擦身而过的投射物产生 SDK 的近失弹反应；高处坠落、落地保护、载具撞击和 TACZ 多弹丸命中沿用现有路径。
- `src/test/java/dev/ragdoll/nm/NmBodyTest.java` 包含 SDK 无头测试；执行 `./gradlew.bat test` 可运行。已放宽受伤站立测试过于狭窄的 15 帧步幅判定窗口。

物理动作效果仍需在 Minecraft 里验证。玩家反冲由 Minecraft 自身的速度处理实现，目前没有把玩家变成主动布娃娃。

## 渲染调整

弯曲皮肤网格的法线改为随骨骼旋转，避免关节折叠时因重新计算四边形法线导致亮暗突然反转；弯曲区间也适当加宽。`LimbMeshNormalsTest` 检查连续弯曲时的法线稳定性。复杂光影和 Embeddium 下的实际画面仍需游戏内验证。

## 添加布娃娃实体类型

`dev.ragdoll.forge.body.HostTypes` 是统一支持表。其他模组可以在公共初始化期间注册 `EntityType` 和 `Profile`，例如 `HostTypes.register(type, new HostTypes.Profile(0.0, false))`。`hitArmPitch` 是受击接管时的初始手臂角度；`autoWalkingTakeover` 控制是否自动接管正常行走中的实体。跌落、受击、死亡、渲染图层和实体发现都查询同一支持表。新增类型需要使用兼容当前人形骨架和皮肤映射的模型。

注册尸体纹理时，可传入实体纹理函数：`HostTypes.register(type, profile, mob -> new ResourceLocation("mymod", "textures/entity/my_creature.png"))`。函数可根据实体变种或自定义名称返回不同纹理；尸体生成时会把资源位置同步给客户端。只调用基础注册方法的类型会使用僵尸皮肤作为后备纹理。
