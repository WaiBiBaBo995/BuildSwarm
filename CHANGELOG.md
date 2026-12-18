# BuildSwarm 1.1.1

## 中文

- 「取消当前操作」默认绑定**鼠标右键**，可在按键设置中改为键盘或其他鼠标按键。改绑后，投影、框选和拆除都只用新按键取消。左侧提示会同步更新，解绑后隐藏。
- 空闲时仍可右键打开建造终端。框选时 **Shift + 右键** 仍用于标记第二个角点。退出框选后会恢复之前的投影。
- 蓝图保存成功后自动结束框选。只查看预览、取消覆盖或保存失败时会保留选区。
- 在世界中按 **Esc** 打开原版暂停菜单并保留当前操作。在菜单和快捷轮盘内仍可按 **Esc** 返回或取消。

联机时请将服务端和客户端一起更新至 1.1.1。

## English

- **Cancel current action** defaults to the **right mouse button**. Rebind it to a key or another mouse button to clear projections or leave selection and demolition modes. Only the new binding cancels the action. The on-screen hint updates when you rebind and disappears when you unbind.
- Right-click still opens the construction menu while idle. **Shift + right-click** still marks the second corner. Leaving selection mode restores your previous projection.
- Saving a blueprint ends selection mode automatically. Previewing, declining an overwrite, or failing to save keeps your selection.
- **Esc** opens the vanilla pause menu without cancelling your current action. It still backs out of menus and cancels the structure wheel.

For multiplayer, update the server and all clients to 1.1.1 together.

# BuildSwarm 1.1.0 · Forge 1.12.2

## 中文

- 将构造射线枪、无人机、投影、批量建造、撤销拆除、个人蓝图和 32 槽轮盘移植到 Forge 1.12.2 与 Java 8。
- 兼容金锭与矿辞铜锭合成。物品用料区分元数据和 NBT。世界自定义结构存放在 `<world>/buildswarm/`。
- 支持 `BuildSwarm:1:` 分享码中的等价方块，以及 Litematica、建筑小帮手 2 和机械动力本地结构文件。
- 按需安装 JEI、应用能源 2、沉浸工程、通用机械和通用机械发电机。新增 21 项沉浸工程预设、6 种单物品设备和 6 类通用机械多方块。可用机型与旧版限制见[安装说明](README.zh-CN.md)。

## English

- Ported the Constructor Ray, drones, projection, batch construction, undo, demolition, personal library and 32 wheel slots to Forge 1.12.2 and Java 8.
- Added gold and ore dictionary copper recipes, metadata-aware material billing and per-world structures in `<world>/buildswarm/`.
- Supports equivalent blocks in `BuildSwarm:1:` share codes and local Litematica, Building Gadgets 2 and Create structure files.
- Optional integrations cover JEI, Applied Energistics 2, Immersive Engineering, Mekanism and Mekanism Generators. Includes 21 IE presets, six single-item devices and six Mekanism machine families. See the [installation guide](README.md) for machine coverage and version-specific limits.
