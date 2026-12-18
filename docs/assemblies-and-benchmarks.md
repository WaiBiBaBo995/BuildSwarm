# 复制多方块机器与巨构压测

**Minecraft 1.21.1 · NeoForge**　[返回使用说明](../README.zh-CN.md)

沉浸工程与机械动力均为可选模组。本次原生联动测试使用 NeoForge 21.1.248、沉浸工程 12.4.2-194、机械动力 6.0.10。单独安装 BuildSwarm 也可以使用普通蓝图。

## 玩家和整合包作者

- 框选要包含一台机器的所有占位。只选到一部分时，预览列出跳过的名称和数量，选区内其他建筑照常保留。若整片区域只能跳过，枪内原蓝图保持不变。
- 在枪内复制、保存到个人库、导出分享码或批量粘贴时，独立机器各有一条计费和拆除记录。整次施工只占一次撤销。个人蓝图的 512 个部件上限包含批量副本。
- 公开目录中的厂房使用整座建筑的配方。开发者可在编辑器里选择自动统计或填入一份自定义价格。结构 NBT 附带机器描述，更新数据包后必须保持描述与结构匹配。整座厂房一起拆除，按建造时的实付物品返还一次。
- 开工前校验所有占位，施工时再次检查放置权限、生物和障碍。成型被否决时，已付材料仍归该任务。解除阻碍后自动重试，也可以在施工列表取消。取消和撤销要求已建部分完整、无储存内容并且可拆。已改动或已有内容的机器应先检查再处理。
- 超过 32,768 格、单条记录且全部由普通基础方块构成的建筑，按一次撤销后会先完整检查，再分多刻清场。检查未通过时整座保留。若清场过程中权限或方块发生变化、玩家离开或区块卸载，进度保留，恢复条件后继续。请留在目标 64 格内。清完才返还材料。机器、容器和多条记录的整批撤销仍同时处理。
- 导入缺失模组、无效方向、被篡改的形状或不合法的外观时会报错。安装模组或更新数据包后，先在副本中测试。若旧蓝图没有记录机器关系，请从世界里的完整机器重新框选。安装时请给两端换上同一份 JAR。

### 已接入的两种机器

[沉浸工程适配器](../src/main/java/com/pureneko/buildswarm/compat/ImmersiveAdapter.java) 识别模板式多方块，按本地模板的原材料施工。保留朝向和允许的镜像。成型事件使用虚拟工程师锤，玩家无需携带或消耗工具。新机不接收源机库存、能量、流体或加工进度。预览显示施工材料。上游实现可参考 [IE 的成型事件](https://github.com/BluSunrize/ImmersiveEngineering/blob/12.4.2-194/src/main/java/blusunrize/immersiveengineering/common/items/HammerItem.java#L99-L164) 和 [IE 的模板方块替换](https://github.com/BluSunrize/ImmersiveEngineering/blob/12.4.2-194/src/main/java/blusunrize/immersiveengineering/common/blocks/multiblocks/IETemplateMultiblock.java#L74-L109)。

[机械动力适配器](../src/main/java/com/pureneko/buildswarm/compat/WaterWheelAdapter.java) 从中心或八个支撑格定位大水车。每台占 3×3，收取一件大水车。外观只接受本地木板标签中的方块，水流与转速在新环境重算。预览使用简化静态水车。轴向、支撑格和相邻连接的处理可参考 [Create 大水车原生逻辑](https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/kinetics/waterwheel/LargeWaterWheelBlock.java#L49-L125)。

[原生联动测试](../tools/machines/NativeAssemblyChecks.java) 使用当前加载的模组注册表逐个验证模板。密集厂房另测 128 台焦炉和 128 台大水车，独立计费，整次撤销。另测真实权限否决、无锤生存、带库存焦炉、带电粉碎机、斗轮挖掘机、相邻水车和公共配方整座退款。上游链接展示 1.21.1 的实现，两个版本分别在自己的游戏环境中测试。

## 接入另一种多方块

实现 [AssemblyAdapter](../src/main/java/com/pureneko/buildswarm/compat/AssemblyAdapter.java)，在模组初始化期间调用 `Assemblies.register(adapter)`。在客户端和服务端安装同样的适配。注册返回的句柄可用于测试结束时注销，正在运行的机器仍需要对应适配器。

1. `accepts(ResourceLocation)` 只接受实现支持的模板。用 `owns` 声明成品方块，再通过 `locate` 从任一部件还原同一个 [Assembly](../src/main/java/com/pureneko/buildswarm/data/Assembly.java)。描述只包括类型、模板原点、方向、镜像和可选外观。未接入的模组不会自动获得成型逻辑。
2. `layout` 用本地可信模板生成完整占位，包含真实用料或由核心物品生成的从属方块。不要传入方块实体 NBT。对方向、镜像、材质和模板版本做校验。服务器拒绝重复、越界、额外或缺失的占位，不接受从普通调色板伪造的机器。
3. 一件物品会生成多个方块时，用 `charge` 排除无需另计的从属方块，同一方块状态的计费应保持一致，用 `deferred` 推迟实际写入。其他结构会按层搭建原材料。`matches` 逐格验证最终结构、主从关系和朝向，忽略新环境决定的运行状态。
4. 放置预检事件中的 `getPlacedBlock()` 和 `getState()` 返回拟放置的原料，快照提供原状。`form` 应先触发目标模组的可取消事件，并将原生写入限制在 `WorldSafety.assemble(level, layout, action)` 内。失败会暂停并重试。会尝试附带组装邻机的类型可用 `formsNeighbors` 延后成型。用 `afterAssembly` 复核相邻结构关系。每个任务每刻最多完成 16 台，约 6 毫秒后让出，单台成型不拆开。实际进度随存档保存。
5. 通过 `hasContents` 检查通用容器接口无法看到的内部物资。拆除时 `collectDrops` 只处理机器内容，`prepareRemoval` 防止模组原本的拆解流程重复返还结构材料。普通物品、运行 NBT 或回调都不应来自分享码。
6. 参考 [通用测试](../src/main/java/com/pureneko/buildswarm/server/AssemblyGameTests.java) 验证部分成型失败、重载、重试、旋转、缺失适配器、独立拆除和整次撤销。目录测试在 [EditorGameTests](../src/main/java/com/pureneko/buildswarm/server/EditorGameTests.java)。

## 在隔离世界复测

[本版性能对照和测试结果](benchmark-results.md)

使用 JDK 21。默认加载器为 NeoForge 21.1.169。在项目根目录执行以下 PowerShell 命令。常规构建无需测试参数。测试脚本创建新目录，配置和存档均与玩家实例隔离。

```powershell
.\gradlew.bat build
.\gradlew.bat -I tools/gametest.gradle -PwithoutJei runGameTestServer
.\gradlew.bat -I tools/gametest.gradle -PwithoutJei "-PneoVersion=21.1.248" -PwithMachines -PmachineTests runGameTestServer
.\gradlew.bat -I tools/gametest.gradle -PwithoutJei "-PneoVersion=21.1.248" -PwithMachines -PwithMekanism -PmachineTests runGameTestServer
```

最后一条命令同时加载沉浸工程、机械动力、通用机械及其发电机扩展。加上 `-PwithoutGenerators` 可以验证只装通用机械本体时的预设。检查日志中的 `[PRESETS]` 和 `[IMPORT]`，确认原生成型、相邻管道计费、副手蓝图、强力胶和伪装材质的测试结果。

单独检查某个模组时，保留加载器版本参数，从 `-PwithCreate`、`-PwithImmersiveEngineering` 或 `-PwithMekanism` 选择一个加载参数。仅在同时启用 `-PwithMachines` 时添加 `-PmachineTests`。

用真实客户端复测生存施工和两端同步时，请运行下列命令。脚本在独立的单人世界中建造桦木大水车与镜像粉碎机，再通过框选、分享、旋转粘贴和施工生成副本。撤销后检查客户端和服务端无残留。检查日志中的 `[MACHINES] CLIENT PASS`，三个阶段的截图在本次运行的 `client/screenshots` 目录。

```powershell
.\gradlew.bat -I tools/benchmark.gradle -PwithoutJei "-PneoVersion=21.1.248" -PwithMachines -PbenchMachines runClient
```

### 压测入口

```powershell
.\gradlew.bat -I tools/benchmark.gradle -PwithoutJei runGameTestServer
.\gradlew.bat -I tools/benchmark.gradle -PwithoutJei -PbenchScreens runClient
.\gradlew.bat -I tools/benchmark.gradle -PwithoutJei -PbenchLive runClient
.\gradlew.bat -I tools/benchmark.gradle -PwithoutJei -PbenchGround -PbenchChecks "-PbenchFilter=creative,100k,1m" runClient
```

- 压测脚本将 [测试代码](../tools/benchmark) 加到本次运行，工作区位于 `run-benchmark/<时间戳>`。客户端使用 1280×720 的隐藏窗口，真实渲染需要可用图形环境。`-PbenchScreens` 把截图写入该次测试的 `client/screenshots`。常规构建不带这些参数。
- 计时前预热 4,096 格。空闲客户端先稳定 5 秒，记录约 3 秒。每个预览阶段先稳定 1 秒，再记录至少 3 秒且不少于 40 帧。首帧另列。`-PbenchGround` 将投影底部和相机一起下移 60 格，落在超平坦地表。`-PbenchChecks` 在计时结束后额外检查 4 种旋转、16 种平移下的空洞、内部阻挡和边角。
- 服务端逐例生成结构，计算材料并通过真实施工服务放置。逐格核对后再框选、读取枪内蓝图、压缩和重组数据包、生成个人模板、分享并撤销。另在相同位置临时移除本次测试的施工记录，测量普通手搭建筑的框选，随后恢复记录。撤销后再次检查方块和占位。网络数据是本地编码和重组，不包含广域网传输延迟。`undo_ms` 计到整次撤销完成，`undoTicks` 为调用后的额外刻数，`undoPeakMs` 是撤销调用和后续各清场刻的最大值。`over50WithGc` 表示服务端超过 50 毫秒且 JVM 回收计时同步增加的施工刻数，仅说明二者同时发生。
- `-PbenchLive` 另跑单人实机。和平世界中仍可能有蝙蝠飞进后续场景，因此脚本仅在这个临时世界中关闭自然刷怪，保留正常的碰撞检查。脚本为内置服务器的测试玩家准备枪和材料，再请求预览、确认粘贴、开工和撤销。百万格通过生成的结构启动，用同一套施工逻辑测实际帧时间。单人测试使用固定相机，请与 `-PbenchGround` 分开运行。结束标记为 `LIVE PASS`。`undoMs` 从请求到清账，`undoFrame95` 和 `undoFrameMax` 含清场后 1.2 秒的客户端帧。
- 输出以 `[SWARM_BENCH]` 开头。检查最后的 `SERVER PASS` 或 `CLIENT PASS`。GameTest 服务器尽快推进刻数，吞吐量表示实验环境的处理能力。按正常 20 TPS 游戏时间估算请用施工刻数除以 20。服务端刻耗时不含单独计时的开工和撤销。内存为 JVM 已用堆的采样峰值，采样间隔约 10 毫秒。
- 复测旧版本时可用 `-I <本次工作树>/tools/benchmark.gradle` 并传 `"-PbenchSources=<本次工作树>/tools/benchmark"`。旧版不启用 `-PbenchChecks`。两边使用相同的 JDK、加载器、游戏配置、脚本和场景，串行交替运行以减轻先后次序的影响。

| 场景 | 实际方块 | 边界和用途 |
| --- | ---: | --- |
| `sparse` | 8,192 | 扫过 64³ 的稀疏选区 |
| `survival` | 16,448 | 生存模式 64 架无人机。统计真实材料后以一枚铁锭的固定配方隔离背包容量 |
| `creative` | 32,768 | 默认单份蓝图数量上限 |
| `batch` | 32,768 | 512 格 × 64 份，菜单看单份，投影和施工看整批 |
| `100k` | 100,000 | 50×40×50，在独立测试配置中放宽数量上限后实际框选 |
| `1m` | 1,000,000 | 100³，实际施工。两角距离超限后改用生成数据测读写，单独记录分享限制 |

极限档只在隔离进程中把边长上限设为 100，方块上限设为 100 万，基础与最高速度均设为 32,768 格每秒。正常框选仍要求两角分别距玩家不超过 64 格。压缩分享数据仍限 1 MiB。场景由石砖与磨制安山岩组成，无法据此推断同体积、高密度方块实体或着色器环境的性能。表面剔除只用于显示，碰撞、计费和建造使用完整占位。
