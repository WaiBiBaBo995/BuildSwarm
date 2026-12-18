# 复制多方块机器与巨构压测

**Minecraft 26.3 · Fabric**　[返回使用说明](../README.zh-CN.md)

本版提供通用多方块接口。通过测试适配器验证建造、撤销、目录和持久化，没有内置沉浸工程或机械动力适配。本版的测试数据只代表通用功能。

## 玩家和整合包作者

- 框选要包含一台机器的所有占位。只选到一部分时，预览列出跳过的名称和数量，选区内其他建筑照常保留。若整片区域只能跳过，枪内原蓝图保持不变。
- 在枪内复制、保存到个人库、导出分享码或批量粘贴时，独立机器各有一条计费和拆除记录。整次施工只占一次撤销。个人蓝图的 512 个部件上限包含批量副本。
- 公开目录中的厂房使用整座建筑的配方。开发者可在编辑器里选择自动统计或填入一份自定义价格。结构 NBT 附带机器描述，更新数据包后必须保持描述与结构匹配。整座厂房一起拆除，按建造时的实付物品返还一次。
- 开工前校验所有占位，施工时再次检查放置权限、生物和障碍。成型被否决时，已付材料仍归该任务。解除阻碍后自动重试，也可以在施工列表取消。取消和撤销要求已建部分完整、无储存内容并且可拆。已改动或已有内容的机器应先检查再处理。
- 超过 32,768 格、单条记录且全部由普通基础方块构成的建筑，按一次撤销后会先完整检查，再分多刻清场。检查未通过时整座保留。若清场过程中权限或方块发生变化、玩家离开或区块卸载，进度保留，恢复条件后继续。请留在目标 64 格内。清完才返还材料。机器、容器和多条记录的整批撤销仍同时处理。
- 导入缺失模组、无效方向、被篡改的形状或不合法的外观时会报错。安装模组或更新数据包后，先在副本中测试。若旧蓝图没有记录机器关系，请从世界里的完整机器重新框选。安装时请给两端换上同一份 JAR。

## 接入另一种多方块

实现 [AssemblyAdapter](../src/main/java/com/pureneko/buildswarm/compat/AssemblyAdapter.java)，在模组初始化期间调用 `Assemblies.register(adapter)`。在客户端和服务端安装同样的适配。注册返回的句柄可用于测试结束时注销，正在运行的机器仍需要对应适配器。

1. `accepts(Identifier)` 只接受实现支持的模板。用 `owns` 声明成品方块，再通过 `locate` 从任一部件还原同一个 [Assembly](../src/main/java/com/pureneko/buildswarm/data/Assembly.java)。描述只包括类型、模板原点、方向、镜像和可选外观。未接入的模组不会自动获得成型逻辑。
2. `layout` 用本地可信模板生成完整占位，包含真实用料或由核心物品生成的从属方块。不要传入方块实体 NBT。对方向、镜像、材质和模板版本做校验。服务器拒绝重复、越界、额外或缺失的占位，不接受从普通调色板伪造的机器。
3. 一件物品会生成多个方块时，用 `charge` 排除无需另计的从属方块，同一方块状态的计费应保持一致，用 `deferred` 推迟实际写入。其他结构会按层搭建原材料。`matches` 逐格验证最终结构、主从关系和朝向，忽略新环境决定的运行状态。
4. 领地保护可注册 `WorldSafety.PERMISSIONS`，用 `place` 检查每格拟放置的方块，用 `destroy` 检查拆除。拆除还会调用 Fabric 的 `PlayerBlockBreakEvents.BEFORE`。`form` 应先触发目标模组的可取消事件，并将原生写入限制在 `WorldSafety.assemble(level, layout, action)` 内。失败会暂停并重试。会尝试附带组装邻机的类型可用 `formsNeighbors` 延后成型。用 `afterAssembly` 复核相邻结构关系。每个任务每刻最多完成 16 台，约 6 毫秒后让出，单台成型不拆开。实际进度随存档保存。
5. 通过 `hasContents` 检查原版容器和 Fabric Transfer API 无法看到的内部物资，包括独立能源缓存。拆除时 `collectDrops` 只处理机器内容，`prepareRemoval` 防止模组原本的拆解流程重复返还结构材料。普通物品、运行 NBT 或回调都不应来自分享码。
6. 参考 [通用测试](../src/main/java/com/pureneko/buildswarm/server/AssemblyGameTests.java) 验证部分成型失败、重载、重试、旋转、缺失适配器、独立拆除和整次撤销。目录测试在 [EditorGameTests](../src/main/java/com/pureneko/buildswarm/server/EditorGameTests.java)。

## 在隔离世界复测

使用 JDK 25 和本仓库的 Gradle Wrapper。以下命令在独立目录中启动服务端或客户端测试，客户端需要图形环境。

```powershell
.\gradlew.bat build
.\gradlew.bat runGameTest
.\gradlew.bat runClientTest
.\gradlew.bat runClientTest -PwithJei
```

- 服务端报告位于 `run-gametest/reports/buildswarm-tests.xml`。使用 `runGameTest -PfreshGameTest` 会改在 `run-integration/<时间戳>/gameTestServer/` 下新建世界并生成报告。
- 客户端测试脚本位于 [tools/clienttest](../tools/clienttest)，覆盖终端、投影、建造、撤销、批量施工和两个轮盘。安装 JEI 时还会检查配方跳转。截图位于 `run-client-test/screenshots/`。
- [旧版压测记录](https://github.com/WaiBiBaBo995/BuildSwarm/blob/neoforge-26.1.2/docs/benchmark-results.md) 和 `tools/benchmark.gradle` 等压测工具仅适用于原 NeoForge 26.1.2 分支。Fabric 26.3 的验证范围见 [VALIDATION.json](../VALIDATION.json)。
