# 蜂群建造（BuildSwarm）

[English](README.md) · **简体中文**

![Minecraft Java 版 26.1.2](https://img.shields.io/badge/Minecraft-26.1.2-56852B)
![NeoForge 26.1.2.71+](https://img.shields.io/badge/NeoForge-26.1.2.71%2B-D86729)
![Java 25](https://img.shields.io/badge/Java-25-376F9B)

搭好一段桥，连同栏杆和灯笼一起存成蓝图。把投影对齐桥头，朝对岸拉出一整排桥段。
确认位置后，**构造射线枪**会从下往上逐层施工。工程量大时，**蜂群无人机**会飞到各自的工位帮忙，完工后自动返航。

[安装](#安装) · [第一次建造](#第一次建造) · [操作速查](#操作速查) · [蓝图与分享](#蓝图与分享) ·
[撤销与拆除](#撤销与拆除) · [可选联动](#可选联动) · [服务器设置](#服务器设置) ·
[自定义结构](#自定义结构) · [构建与测试](#构建与测试) · [开源协议](#开源协议)

## 安装

使用 **Minecraft Java 版 26.1.2** 和 **Java 25**，安装适配该游戏版本的 **NeoForge 26.1.2.71 或更高版本**。
将模组 JAR 放进实例的 `mods/` 文件夹。联机时，服务端和所有客户端都要使用**同一个 JAR 文件**。
本项目有多个构建沿用 `1.0.0` 版本号。请比对 SHA-256 校验值，确认文件一致。

无需安装其他前置模组。[JEI、应用能源 2 和 Curios](#可选联动) 均为可选联动。

## 第一次建造

### 铺一座 5×5 的小平台

在工作台按下表摆放材料，合成一把**构造射线枪**。创造模式可直接从「蜂群建造」物品栏取出工具，跳过备料步骤。

| 工作台 | 左 | 中 | 右 |
| --- | --- | --- | --- |
| 上排 | 铁锭 | 铜锭 | 铁锭 |
| 中排 | 红石粉 | 玻璃 | 红石粉 |
| 下排 | 铁锭 | 铜锭 | 铁锭 |

1. 在背包里准备 **25 个圆石**，主手持构造射线枪。
2. 按 **Shift + 右键**打开建造终端，在「基础建筑」中选中「小平台」，点击「投影所选结构」。
3. 找一块平整的 5×5 空地，站在范围外，瞄准正中间那格地面的顶面，按**左键**。
   光幕扫过后，地面上会铺好 **25 块石砖**。这一步无需无人机。

建造配方决定消耗哪些材料，结构模板决定放置哪些方块。「特殊示例」里还有两种内置结构。

- **校准台**需要 4 个铁锭和 1 张用铁砧命名为 `Calibration Card` 的纸。
- **静水池**占地 7×7，需要 2 桶水和[池体建材](src/main/resources/data/buildswarm/recipe/water_basin.json)。

### 让第一架无人机出动

1. 将 2 个铁锭、1 个铜锭和 1 份红石粉无序合成，得到 **4 架蜂群无人机**。
   在背包里把无人机拖到射线枪上即可装入。将鼠标悬停在射线枪上可展开无人机槽。
2. 再准备 **75 个圆石**。对准刚建好的小平台按中键，选取它的设计。
   按住 **R**，将鼠标移向下方的「批量建造」，然后松开。
3. 在空地上按左键定下第一座新平台的位置。沿直线移动准星，等预览显示 **3 座结构、75 个方块、1 架无人机**，
   再按一次左键。无人机会飞出来，铺出一条 5×15 的石砖路面。

默认按整次任务的非空气方块数计算出动架数。**64 格以内**由射线枪独立完成，超出部分**每 256 格**需要一架无人机，不足 256 格也算一架。
同样是三座小平台，分三次建造用不到无人机，一次批量建造就会出动一架。创造模式下，无人机槽为空也能看到完整施工过程。

![三架无人机分区扫描屋顶，建材正飞向放置位置](docs/images/swarm.png)

*创造模式实拍，三架无人机正在建造一座由 646 个方块组成的自定义展厅。*

## 操作速查

主手持构造射线枪时，屏幕左侧会按当前操作显示按键提示。
可在「选项 → 控制 → 按键设置 → BuildSwarm 建造蜂群」中修改 H、R、投影移动键和 Ctrl 与字母的组合键。

| 默认操作 | 效果 |
| --- | --- |
| Shift + 右键 | 打开建造终端，可按名称、分类或资源 ID 搜索 |
| 左键 / Alt + 左键 | 建造一次 / 建造后保留投影，方便继续放置 |
| 中键 | 选取已建成且有对应模板的结构，沿用原朝向 |
| 按住 Ctrl | 吸附到面、边缘或拐角，在锁定位置或确定批量起点前生效 |
| 滚轮上 / 下 | 逆时针 / 顺时针旋转投影 90° |
| H | 锁定或解锁投影位置 |
| 方向键 / Page Up / Page Down | 锁定后水平移动 / 上移 / 下移，每次一格 |
| 按住 R，移动鼠标后松开 | 上方为「单个建造」，下方为「批量建造」 |
| Ctrl + C / Ctrl + V | 框选或保存选区 / 预览[枪内蓝图](#蓝图与分享) |
| Ctrl + Z / Ctrl + X | [撤销上次建造 / 进入拆除模式](#撤销与拆除) |
| 右键 | 清除投影，无投影时打开终端，在拆除模式下返回建造 |
| Esc | 退出当前投影、框选或拆除操作 |

**沿边扩建**时，按住 Ctrl，瞄准平台边缘外的空气，亮青色棱线会标出吸附的边。批量建造定好起点后，即使准星指向空中，也能沿东、南、西、北任一方向等高延伸。

**查看投影**时，蓝色表示预计可放置，红色表示已有方块占位。开工前，服务端还会检查区块、权限、生物占位和物资。
在菜单的模型预览区，左键拖动可旋转，右键拖动可平移，滚轮可缩放。

## 蓝图与分享

1. 按 **Ctrl + C** 进入框选模式，分别用 **Shift + 左键**和 **Shift + 右键**标记选区的两个对角。
2. 再按一次 **Ctrl + C**，将选区保存到枪内并打开预览。每把枪只能存一份蓝图，覆盖前会要求确认。
3. 点击「粘贴蓝图」进入投影状态，按左键建造。以后可用 **Ctrl + V** 重新预览枪内蓝图。
   直接关闭预览会保留之前的投影。

**保存多份设计**时，在预览里点击「保存到我的蓝图」并命名。
「我的蓝图」只对你可见。在同一世界中，换枪、跨维度或重登后仍可使用。可以直接投影、重命名或删除条目，删除不会移除已经建好的建筑。

**分享设计**时，在「我的蓝图」中选中条目，点击「导出」，将以 `BuildSwarm:1:` 开头的完整分享码发给对方。
接收方在建造终端点击「导入」，在弹出的输入框中按 **Ctrl + V** 或点击「粘贴」，也可以手动输入分享码。
按 **Enter** 或点击「导入」查看模型和所需材料，确认后再保存。按 **Esc** 可取消，输入有误时可以直接修改。
导入不会覆盖枪内蓝图。

**跨版本分享**支持 Forge 1.20.1、NeoForge 1.21.1 和 NeoForge 26.1.2。三个版本使用同一套分享码。

目标世界必须具备相同的方块和方块状态。引用目录结构时，结构 ID 与形状也必须一致。若缺少模组方块，或模板已变更、被隐藏或被禁用，接收端会拒绝导入。材料按接收端当前配方计算。

两个移植版面向各自版本的新世界。分享码只传递设计，玩家物品、施工进度和整份蓝图库仍保存在原世界。请使用目标版本的数据包格式。

<details>
<summary>复制范围、导入限制与个人库容量</summary>

- 完整框入的目录建筑按原配方计费。只框入一部分时，框内的方块与散放的普通方块一起按实际用料计费。
  门、床、双层植物和大型箱子只选到一半时会跳过该组，其余方块照常保存。
  框选会跳过空气、独立流体和实体。完整复制静水池时，模板中的水源会保留。
- 粘贴混合蓝图后，来自公共目录的建筑仍可逐座拆除。同次框选的普通方块合为另一座独立结构。
- 个人蓝图和分享码不保存方块实体 NBT，容器物品、机器设置和告示牌文字不会随之复制。
  方块不受支持，或引用的模板缺失、隐藏、禁用、形状不符时，导入会失败。
- 每人每个世界最多保存 256 份，压缩后合计不超过 16 MiB。名称最长 48 个字符，单份分享码的压缩数据上限为 1 MiB。
  使用个人蓝图时，整次任务最多包含 512 个独立部件，批量建造的所有副本合并计算。

</details>

### 复制多方块机器

本版提供多方块适配接口。只有服务器已注册适配器的机器支持自动组装。本版没有内置沉浸工程和机械动力的适配器。

框选时请覆盖整台机器。预览会列出跳过的残缺机器和数量，其他方块仍可复制。只有残缺机器时，原有枪内蓝图会保留。预览使用静态模型或组装原料。导入个人蓝图时，服务器会检查适配器、朝向、占位、外观和本地模板。

同一份玩家蓝图里的机器可以逐台拆除。**Ctrl + Z** 会一次撤销整项施工。公共目录保留整座建筑的一条配方和一条拆除记录。成型受阻时任务暂停，解除阻碍后自动重试，也可以在施工列表取消。撤销前请清空机器。

## 撤销与拆除

| 场景 | 操作 |
| --- | --- |
| 仍在施工 | 打开「施工任务」并点击「取消」。已放置部分须保持完整，内部无储存物。 |
| 刚建完，想整次撤销 | 按 **Ctrl + Z** 撤销本人最近完成的任务。批量建造或粘贴算一次。各部分都须在同一维度、64 格以内，保持完整且内部无储存物。 |
| 只拆一座 | 在建造模式按 **Ctrl + X**，瞄准已建成的结构并长按左键。 |
| 一次拆多座 | 在拆除模式按住**左 Ctrl + 左键**划过目标，松开两键，再长按左键确认。 |

若服务器放宽了规模上限，撤销一座超过 32,768 格、单独计费的普通方块建筑时，只需按一次快捷键。蜂群会先检查整座建筑，再分多刻清场。请留在 64 格内，清完后一次退料。机器和容器仍随整项一起撤销。

返还的建材以实际扣除的物品为准，进入执行操作的玩家背包，装不下的掉在脚边。创造模式未扣除的物资不会返还。

> **拆除前请先清空容器和机器。** 检测到物品、能量或流体时，需松开左键，在 10 秒内对同一组目标再次长按才会拆除。
> 容器里的物品会掉在原处，能量和流体可能损失。

**施工暂停时**，请回到施工所在维度，让施工区块保持加载，移开阻挡施工的方块或生物，并检查建造权限。
服务器重启会保留任务。生存模式下，要等无人机返航后才能用同一把枪再次开工。
若无人机没能回到原枪，主手拿一把有空位的射线枪，打开「施工任务 → 领取返还物资」。

## 可选联动

以下是 BuildSwarm 允许的最低版本。安装时还要满足各联动模组自身的依赖要求。
例如，JEI 29.54.0.123 需要 NeoForge 26.1.2.99 或更高版本。使用 JEI 29.5.0.26 时，如果进世界后无法查看配方，请先打开一次背包。
安装 AE2 时请一并安装 GuideME。
如果需要使用 `/reload`，建议安装 Curios 15.0.1 或更高版本，以免[重载后丢失槽位数据](https://github.com/TheIllusiveC4/Curios/pull/670)。

- **JEI 29.5.0.26+**（客户端）。在建造终端、蓝图预览或导入预览中，左键点击材料即可查看获取配方。按 Esc 返回原预览。
- **应用能源 2（AE2）26.1.10-beta+**（双端）。携带已绑定、有电且处于连接范围内的无线终端或无线合成终端，在建造终端开启「使用 ME 网络材料」。
  模组依次检查副手和物品栏。优先从 ME 库存取料，缺额由背包补足。返还物资交给玩家。
- **Curios 15.0.0+**（双端）。与 AE2 一起安装后，模组还会在饰品栏中查找无线终端。
- **同时安装 JEI 和 AE2** 时，可在样板编码终端转移结构配方。终端会切换到处理样板模式，替换输入清单，保留输出和实体样板。
  标签材料优先选取网络中库存最多的匹配物品。

## 服务器设置

服务端或单人游戏实例的默认配置位于 `config/buildswarm-server.toml`。
若某个世界有 `<world>/serverconfig/buildswarm-server.toml`，该世界优先使用这份配置。

**多人服请留意拆除权限。** 默认的 `PROTECTED` 会阻止普通破坏。
但只要通过相应方块的破坏权限检查，其他玩家也能用射线枪拆除建筑并获得返还的建材。
如需仅允许建造者和管理员拆除，请在 `[demolition]` 下设置 `ownerOrAdminOnly = true`。

<details>
<summary>配置默认值、保护策略与备份</summary>

| 配置段 | 配置项 | 默认值 |
| --- | --- | --- |
| `construction` | `droneSlots` | 1 槽，每槽 64 架 |
| | `freeBlocks` / `blocksPerDrone` | 64 / 256 |
| | `maxStructureAxis` / `maxStructureBlocks` | 64 / 32,768 |
| | `maxBuildBatch` | 64 份 |
| | `interactionRange` / `highlightRange` | 32 / 64 格 |
| | `baseBlocksPerSecond` / `additionalBlocksPerDronePerSecond` | 64 / 64 |
| | `maxBlocksPerSecond` | 1,024 |
| `demolition` | `baseSeconds` / `durationMultiplier` | 2.0 / 0.25 |
| | `maxSelected` | 16 座 |
| | `ownerOrAdminOnly` / `externalBreakPolicy` | `false` / `PROTECTED` |

将 `externalBreakPolicy` 设为 `WHOLE_REFUND`，允许的外部破坏会触发整座拆除并返还材料。
设为 `VANILLA` 则按普通方块掉落，整座建筑失去配方返还资格。涉及领地保护或机器存储时，请在实际整合包中验证兼容性。

备份时，请将各维度的 `data/buildswarm/buildswarm.dat`、主世界的 `dimensions/minecraft/overworld/data/buildswarm/blueprints/<UUID>.dat` 与区块、玩家数据和数据包一起保存。
客户端文件 `config/buildswarm-client.toml` 可调整菜单背景模糊（`uiShader`）、模组音效（`constructionSounds`）和音量（`soundVolume`）。

</details>

## 自定义结构

权限等级 2 及以上的玩家可在按键设置中为「开发者模式」绑定按键，开启后在本次连接内生效。

- **添加公共结构**时，按 **Ctrl + V** 打开枪内蓝图，点击齿轮。
  填写唯一 ID，例如 `example:town/workshop`，按需选择分类。
- **编辑已有配方**时，点击建造终端中材料清单旁的铅笔。可以从背包或 JEI 拖入物品，手动指定用料，也可开启「自动材料」。
  清空手动清单并确认保存后，生存建造将不消耗建材，仍需满足无人机数量要求。

点击「保存到世界」会写入 `<world>/datapacks/buildswarm_editor/` 并重载全服数据。
编辑已有结构时只写入配方覆盖文件，保留原模板。

<details>
<summary>用数据包把小平台的建材改成石砖</summary>

在 `<world>/datapacks/stone-platform/` 中创建以下两个文件。
配方与[内置配方](src/main/resources/data/buildswarm/recipe/platform.json)路径相同，因此会覆盖原有用料，目录里仍只有一个小平台。

**`pack.mcmeta`**

```json
{
  "pack": {
    "min_format": [101, 1],
    "max_format": [101, 1],
    "description": "BuildSwarm stone brick platform"
  }
}
```

**`data/buildswarm/recipe/platform.json`**

```json
{
  "type": "buildswarm:structure",
  "auto_materials": true
}
```

启用数据包并执行 `/reload`，小平台所需材料会改为 **25 块石砖**。
自动统计时，完整的门或床各计一件，双层台阶计两件。水源等没有对应方块物品的内容需要手动配方。

</details>

<details>
<summary>模板路径、配方字段与经典示例</summary>

```text
data/<namespace>/buildswarm/structures/<path>.nbt
data/<namespace>/recipe/<path>.json
data/<namespace>/buildswarm/categories/<group>.json
```

- 使用经 gzip 压缩、包含 `palette`、`blocks` 和 `size` 的原版结构 NBT。加载时忽略实体和空气。
  配方默认指向同 ID 的结构，也可用 `structure` 指定其他目标。缺少配方或多份配方指向同一结构时，结构可见但无法建造。
- 将 `auto_materials` 设为 `true` 可根据模板统计用料。手动模式需提供 `materials`，每项填写 `count`，并从 `item` 和 `tag` 中任选一种。
  [校准台配方](src/main/resources/data/buildswarm/recipe/calibration_station.json)展示了如何用 `components` 限定物品名称。匹配时只检查配方指定的组件。纯文本名称写成 `"minecraft:custom_name": "Calibration Card"`。
- `hidden` 可向普通玩家和 JEI 隐藏结构。将 `enabled` 设为 `false` 并重载后，会禁止新建，已开始的施工和已建成结构的材料返还不受影响。
  仅在明确需要特殊方块和原始方块实体数据时开启 `allow_special_blocks`。
- [分类文件](src/main/resources/data/buildswarm/buildswarm/categories/workstations.json)用 `structures` 列出结构 ID，按 `order` 升序排列。
  未列出的结构使用配方中的 `category`。结构 `example:town/workshop` 的翻译键为 `example.structure.town.workshop`，写在 `assets/example/lang/<locale>.json` 中。
- 若旧蓝图引用了小屋或瞭望塔，请安装适配当前版本且包含相同模板和配方的数据包，再执行 `/reload`。

</details>

## 构建与测试

[多方块适配接口与隔离压测说明](docs/assemblies-and-benchmarks.md)

使用 **JDK 25** 和项目自带的 Gradle Wrapper。macOS 或 Linux 下使用 `./gradlew`。

```powershell
.\gradlew.bat build
.\gradlew.bat runClient
.\gradlew.bat runGameTestServer
.\gradlew.bat runGameTestServer -PwithoutJei
.\gradlew.bat runGameTestServer -PwithAe2 -PwithCurios
```

成品位于 `build/libs/buildswarm-26.1.2-neoforge-1.0.0.jar`。

启动开发环境时可加 `-PwithAe2` 加载 AE2 和 GuideME，再加 `-PwithCurios` 检查饰品栏联动。
默认使用上面列出的最低版本。测试其他组合时，可用 `-PjeiVersion`、`-Pae2Version`、`-PcuriosVersion` 指定对应的 Modrinth 版本 ID。
用 `-PguideMeVersion` 指定 GuideME 版本，如需加载 MezzConfig，可用 `-PmezzConfigVersion` 指定版本 ID。

仅需重新生成内置示例和配方时，可运行 `node tools/generate-assets.mjs --examples-only`。普通构建无需 Node.js。

分发构建时，可用 `-PsourceUrl=<URL>` 将游戏内模组列表中的链接指向本次构建对应的源码提交。
默认链接指向本分支。

[构建配置](build.gradle) · [本分支验证记录](VALIDATION.json) ·
[模组元数据](src/main/resources/META-INF/neoforge.mods.toml)

## 开源协议

整合包可以直接收录 BuildSwarm 原版 JAR。请保留 `META-INF/` 中的声明，方便玩家查阅协议、署名和源码地址。

- **代码与数据**采用 [Mozilla 公共许可证 2.0](LICENSE)。分发 JAR 时，须按 MPL-2.0 向接收者提供受协议覆盖文件的对应源码，并告知获取方式。分发改版时，源码须包含你对这些文件的修改。
- **模型与贴图**位于 `assets/buildswarm/models/` 和 `assets/buildswarm/textures/`，采用 [CC BY 4.0](LICENSES/CC-BY-4.0.txt)。
  分享这些素材时，请注明出处和作者 [BuildSwarm · PureNeko](https://github.com/WaiBiBaBo995/BuildSwarm)，附上[协议链接](https://creativecommons.org/licenses/by/4.0/)，并标明所做的修改。

各协议的适用范围和署名信息见 [NOTICE](NOTICE)。第三方内容沿用各自的许可。
