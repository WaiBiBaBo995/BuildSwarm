# Forge 1.12.2 联动与实机验证

[返回使用说明](../README.zh-CN.md) · [验证记录](benchmark-results.md)

## 复测

使用 JDK 25 启动 Gradle。游戏和模组使用 Java 8 工具链。实机测试需要可用的图形环境。下面三条命令分别构建发行包、验证基础功能、验证五个联动模组同时安装的情形。

```powershell
.\gradlew.bat build --console=plain
.\gradlew.bat -Psmoke runClient --console=plain
.\gradlew.bat -Psmoke -PwithMachines -PwithGenerators -PwithAe2 -PwithJei runClient --console=plain
```

`-PwithMachines` 启用沉浸工程和通用机械，`-PwithGenerators` 启用通用机械及其发电机附属。测试单个联动时，可独立使用 `-PwithImmersiveEngineering`、`-PwithMekanism`、`-PwithAe2` 或 `-PwithJei`。首次启动会下载游戏资源。客户端自动创建名为 `BuildSwarmSmoke-<UUID>` 的超平坦单人世界，等待玩家进入后执行检查，再退出游戏。每次运行都使用新存档。截图位于 `run-smoke/smoke-*.png`，日志在 `run-smoke/logs/latest.log`。

检查日志中是否出现 `BUILDSWARM_SMOKE_OK` 和 `BUILDSWARM_CLIENT_OK`。同装时还应看到 IE、Mek、AE2 和合成配方的通过记录。出现 `BUILDSWARM_SMOKE_FAILED` 表示检查失败，请从紧随其后的异常定位问题。Gradle 会在游戏退出后检查基本标志。

## 测试入口

- [生存施工与图纸](../tools/smoke/SwarmSmoke.java) 验证施工预检、用料和无人机、占位、取消、撤销、整座退料、库与快捷栏、图纸 v1、世界结构编辑器，以及通用机械原生成型。
- [外部机器导入](../tools/smoke/ExternalMachineSmoke.java) 将通用机械布局旋转后，以仅含方块和调色板的外部格式重新识别并核对完整材料清单。
- [发电机附属](../tools/smoke/GeneratorSmoke.java) 验证涡轮叶片数量、材料清单、重复掉落防护，以及聚变反应堆内有水时的撤销保护。
- [沉浸工程](../tools/smoke/MachineSmoke.java) 逐台验证本机注册的多方块和单物品设备，检查旋转、原生结构与撤销。
- [AE2](../tools/smoke/AeSmoke.java) 在单人世界架设小型能源与存储网络，验证安全终端、无线取料、取消任务和样板终端转移。
- [客户端](../tools/smoke/ClientSmoke.java) 实际打开构造终端、快捷轮盘编辑器、文件选择器和分享码导入界面，并检查投影和快捷轮盘的绘制状态。
- [合成与方块映射](../tools/smoke/CraftingSmoke.java) 检查合成表、矿物词典和现代方块名转换。
- [账本单测](../src/test/java/com/pureneko/buildswarm/server/LedgerTest.java) 校验存档读写、任务占位冲突、退款数据和蓝图库。

本分支的 1.12.2 环境使用集成服务器。测试代码仅由 `-Psmoke` 加入开发版，发行构建使用普通 `build`。本页不提供其他 Minecraft 版本的巨构性能数据。
