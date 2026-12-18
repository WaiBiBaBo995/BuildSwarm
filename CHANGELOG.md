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

# BuildSwarm 1.1.0 · Fabric 26.3

## 中文

- 适配 Minecraft 26.3、Fabric API 和 Java 25。客户端和服务器请安装相同版本。
- 保留构造射线枪、蜂群施工、个人蓝图、分享码、快捷轮盘、三种外部蓝图导入、结构编辑、撤销与拆除。
- 支持 JEI 材料查询和结构配方。AE2、Curios、机器预设和机械动力副手读取未在本分支提供。
- 服务端配置改用 `config/buildswarm-server.properties`，客户端配置改用 `config/buildswarm-client.properties`。

## English

- Ported to Minecraft 26.3 with Fabric API and Java 25. Install the same version on both sides.
- Includes the Constructor Ray, drones, personal blueprints, share codes, quick wheel, three external file importers, structure editing, undo and dismantling.
- JEI supports material lookup and structure recipes. AE2, Curios, machine presets and Create offhand import are unavailable in this branch.
- Server and client settings use `config/buildswarm-server.properties` and `config/buildswarm-client.properties`.
