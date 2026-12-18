# BuildSwarm

**English** · [简体中文](README.zh-CN.md)

![Minecraft Java Edition 1.20.1](https://img.shields.io/badge/Minecraft-1.20.1-56852B)
![Forge 47.1.3+](https://img.shields.io/badge/Forge-47.1.3%2B-D86729)
![Java 17](https://img.shields.io/badge/Java-17-376F9B)

Build one span of a bridge by hand. Save it as a blueprint, snap the next span to its edge,
and preview a whole row across the river. The **Constructor Ray** places the blocks layer by
layer. **Swarm Drones** fly out to help on larger jobs and return when the work is done.

[Installation](#installation) · [First build](#first-build) ·
[Controls](#controls) · [Blueprints](#blueprints) ·
[Importing schematics](#importing-schematics) · [Machine presets](#machine-presets) ·
[Undo and demolition](#undo-and-demolition) · [Integrations](#integrations) ·
[Server settings](#server-settings) · [Custom structures](#custom-structures) ·
[Development](#development) · [Licensing](#licensing)

## Installation

Use **Minecraft Java Edition 1.20.1**, **Java 17**, and **Forge 47.1.3+** for that game version.
Put the BuildSwarm JAR in your instance’s `mods/` folder. For multiplayer, install the **same JAR**
on the server and every client. Update both sides to [1.1.1](CHANGELOG.md) together.
Compare the SHA-256 checksums to verify that the files match.

No other mods are required. [JEI, Applied Energistics 2 and Curios](#integrations) are optional.

## First build

### Make a 5×5 platform

Craft one **Constructor Ray** at a crafting table using this layout.
In Creative, take it from the **BuildSwarm** tab and skip the material requirements.

| Row | Left | Center | Right |
| --- | --- | --- | --- |
| Top | Iron ingot | Copper ingot | Iron ingot |
| Middle | Redstone dust | Glass | Redstone dust |
| Bottom | Iron ingot | Copper ingot | Iron ingot |

1. Carry **25 cobblestone** and hold the Ray in your main hand.
2. **Shift + right-click** to open the construction menu. Pick **Basic structures → Platform**,
   then click **Project structure**.
3. Stand outside a clear 5×5 area. Aim at the top of the center block and **left-click**.
   The Ray sweeps across the ground and lays **25 stone bricks**. No drone is needed.

The recipe sets what you pay. The template sets which blocks appear. You can try two more
built-in designs in **Special examples**.

- **Calibration Station** takes 4 iron ingots and 1 sheet of paper renamed `Calibration Card`
  at an anvil.
- **Reflecting Pool** fills a 7×7 footprint. Bring two water buckets and the
  [materials for the basin](src/main/resources/data/buildswarm/recipes/water_basin.json).

### Send out your first drone

1. Craft **4 Swarm Drones** from 2 iron ingots, 1 copper ingot, and 1 redstone dust in any order.
   Drag the drones onto the Ray in your inventory. Hover over the Ray to manage its slots.
2. Bring **75 more cobblestone**. Middle-click the finished platform to pick its design.
   Hold **R**, point down at **Batch**, and release.
3. Left-click to set the first new platform. Aim along a clear stretch until the preview shows
   **3 structures, 75 blocks, 1 drone**. Left-click again to build a 5×15 strip.

By default, a regular job of up to **64 non-air blocks** needs no drones. Each additional group of
up to **256 blocks** needs one. Three separate platforms need no drones, but a single batch
of three sends one out. In Creative, the drones still fly even with empty slots.

![Three drones scanning a roof as materials fly into place](docs/images/swarm.png)

*Three drones working on a custom 646-block hall in Creative.*

## Controls

Hold the Ray in your main hand. The on-screen hints change with the current action.
To rebind **Cancel current action**, H, R, movement keys, or Ctrl + letter shortcuts, open
**Options → Controls → Key Binds → BuildSwarm**.
**Cancel current action** defaults to the right mouse button. After rebinding, only the new key or button cancels the action.
The on-screen hint follows the binding. Unbinding hides the hint and disables the shortcut until you bind it again.

| Input | Action |
| --- | --- |
| Shift + right-click | Open the construction menu. Search by name, category, or resource ID. |
| Hold Alt and scroll | Open the [structure wheel](#structure-wheel). Release Alt to project your choice. |
| Left-click / Alt + left-click | Build once / keep the projection ready for another placement. |
| Middle-click | Pick a completed catalog structure in its current orientation. |
| Hold Ctrl | Snap to a face, edge, or corner before locking or setting a batch start. |
| Scroll up / down | Rotate the projection 90° counterclockwise / clockwise. |
| H | Lock or unlock the position. |
| Arrow keys / Page Up / Page Down | Move a locked projection one block horizontally / up / down. |
| Hold R, aim, release | Select **Single** above or **Batch** below. |
| Ctrl + C / Ctrl + V | Select or save an area / preview the Ray’s [blueprint](#blueprints). |
| Ctrl + Z / Ctrl + X | [Undo the last job / enter demolition mode](#undo-and-demolition). |
| Right-click (default) | Clear a projection or leave selection or demolition mode. Open the menu when idle. |
| Esc | Open the pause menu without cancelling the current action. |

**Extending a floor?** Hold Ctrl and aim just past the edge into open air. The cyan line
shows the edge you’re snapping to. After the first click in Batch mode, the row stays level
and follows one horizontal axis, even when you aim into empty space.

**Reading the preview.** Blue marks space that looks clear. Red marks occupied blocks.
The server also checks chunks, permissions, collisions, and supplies before work begins.
In a model preview, drag with the left button to rotate, right-drag to pan, and scroll to zoom.

### Structure wheel

The title bar holds **Save**, **Share code**, **Files** and **Wheel**. Narrow windows show
icons only. Hover over an icon to see its name and instructions.

1. Open **Wheel** in the construction menu. Drag a catalog structure or an entry from **My blueprints**
   to one of **8 slots** on each of **4 pages**. Drag slots to swap them, right-click to clear a slot,
   or clear the page. Right-clicking a structure in the main menu adds it to the first empty slot on the current page.
2. In build mode, hold **Alt** and scroll once to open the wheel. Keep scrolling to cycle through
   available slots on the page, or point at a thumbnail. Press **1–4** or click a tab to change pages.
3. Release **Alt** to switch projections, then left-click to build. Switching keeps the rotation and
   Single or Batch mode, unlocks the position and resets the batch start. **Esc** cancels.
   Releasing Alt without a valid selection also leaves your previous projection in place.

The world saves your slots and last page per player, across Ray changes and logins.
Clearing shortcuts leaves the underlying blueprints intact.

## Blueprints

1. Press **Ctrl + C**. Mark opposite corners with **Shift + left-click** and **Shift + right-click**.
2. Press **Ctrl + C** again to save the selection to the Ray. A successful save ends selection mode and opens the preview.
   Each Ray holds one blueprint. Declining an overwrite or failing to save keeps both corners selected.
3. In the preview, choose **Paste blueprint** to project the design, then left-click to build.
   **Ctrl + V** reopens the preview. Closing it leaves your previous projection in place.

**Keep more than one design.** In the preview, click **Save blueprint** and give it a name.
You can access **My blueprints** with any Ray in the same world, even across dimensions
and after logging back in. Only you see your entries. Project, rename, or delete designs
from the menu. Deleting an entry leaves existing builds in the world.

**Share a design.** Select an entry and click **Export**. Send the entire `BuildSwarm:1:`
code. In the construction menu title bar, click **Share code** and type the code or paste it using
**Ctrl + V** or **Paste**. Press **Enter** or click **Import** to review the model and
materials before saving. Press **Esc** to cancel. An invalid code stays in the field for editing.
Importing leaves the blueprint on the Ray untouched.

**Sharing across game versions.** Forge 1.20.1, NeoForge 1.21.1 and NeoForge 26.1.2 use the same `BuildSwarm:1:` format.

The destination needs the same blocks and block states. Catalog entries must have matching IDs and geometry. Missing blocks, unavailable states, or changed, hidden or disabled templates cause the import to fail. The receiving world calculates material costs from its own recipes.

Use a new world for each port and follow its data pack format below. The code transfers a design. Player inventories, jobs and full blueprint libraries stay in their original world.

<details>
<summary>What gets copied, what can fail, and library limits</summary>

- A fully selected catalog structure keeps its recipe. When you select only part of one,
  the blocks inside the selection count toward the ordinary block materials.
  A clipped door, bed, double plant or double chest is skipped. The other blocks still count.
  Air, loose fluids and entities are skipped. Copying the entire Reflecting Pool keeps its water sources.
- In a mixed blueprint, each catalog structure can still be dismantled separately.
  Ordinary blocks captured together form one additional structure.
- Saving a selection from the Ray to your library strips block entity NBT, including container contents,
  machine settings, and sign text. Imports fail if a block is unsupported or a referenced
  template is missing, hidden, disabled, or has a different shape.
- Per player and world, the library holds up to 256 entries and 16 MiB of compressed data.
  Names can have up to 48 characters. A saved design or share code is limited to 1 MiB compressed.
  A job using a personal blueprint can contain up to 512 parts across all copies.

</details>

### Importing schematics

Open **Files** in the construction menu. Search the client instance’s `schematics/` folder,
browse for a file, or drop one onto the file list.

| Source | How to import |
| --- | --- |
| Litematica | Open a `.litematic` in format versions 4–7. You can select individual regions. |
| Building Gadgets 2 | Open a Template Manager `.json`, or copy the template JSON and press **Ctrl + V** on the file list. |
| Create Schematic Table | Open the `.nbt` structure file. Alternatively, hold a written schematic in your offhand and the Ray in your main hand, then choose **Read offhand** to keep rotation and mirroring. If the server file is missing, upload it again at the table or select a local file. |

Select the regions, crop the XYZ bounds if needed (zero-based, both ends included), then choose
**Check blocks and preview**. Deselect conflicting regions if blocks overlap. Hover over a missing
or restricted type to highlight its positions in red. Replace or skip each type, or apply the same
choice to the remaining types. Once the server checks the materials, project directly or save to
**My blueprints**. The Ray’s own blueprint stays intact.

- Files can be up to **8 MiB**, with a **64 MiB** budget for decoded NBT. The cropped selection
  can span **512 blocks per axis** and contain up to **500,000 blocks**. Saving and sharing still
  use the library limits. If a design is too large to save, project it directly or crop it further.
- Large designs split automatically into sections sharing a single anchor and one set of drones.
  The largest section determines the drone count. A sectioned job can include up to 512 sections
  and 500,000 blocks across all copies. Load all worksite chunks before starting. In Survival,
  the entire material bill is taken up front.
- Complete machines can match supported Immersive Engineering templates, Mekanism layouts
  and Create large water wheels. Cropping through machines or paired blocks can fail validation.
  Imports can restore plain sign text and banner patterns. They skip loose water, lava and ordinary
  entities, remove waterlogging and discard inventory contents, machine settings, interactive
  commands and arbitrary block entity NBT.
- With Create installed, each complete, validated glue area uses native **Super Glue** and costs
  **one durability point** in Survival. Carry glue in your inventory or offhand. The import screen
  flags unavailable or clipped areas for skipping.
- Create Copycat Panels and Steps can retain validated materials. Each costs one additional
  block of the applied material. If you remove or swap it, restore the original material
  before undoing the build or dismantling the structure.

### Machine presets

Install the corresponding mods on both client and server to see their categories in the construction menu.

- **Immersive Engineering** supplies supported local templates such as the Coke Oven, Arc Furnace
  and Crusher. The Excavator Body, Bucket Wheel and combined machine are separate choices.
- **Mekanism** adds the Dynamic Tank, Induction Matrix, Thermoelectric Boiler, Thermal Evaporation
  Plant and Supercritical Phase Shifter. **Mekanism Generators** adds the Industrial Turbine,
  Fission Reactor and Fusion Reactor.

Select a Mekanism entry and click **Configure**. Start with **S**, **M**, **L** or **Max**.
Adjust the available dimensions, component tier and port layout (A front, B sides, C rear).
Review the model and materials, then choose **Project structure** or **Add to wheel**.
The **Batch gap** ranges from **1 to 16 blocks**. Projecting from this screen applies it to
Mekanism presets for the session. The wheel remembers the machine layout. The gap resets
to **1 block** when you reconnect.

### Copying multiblock machines

Install the corresponding optional mods on both sides. Tested with Forge 47.4.10, Immersive Engineering 10.2.0-183 and Create 6.0.8.

- **Immersive Engineering** machines use the ingredients in the local multiblock template. The swarm builds the ingredients and requests native formation. Neither game mode needs a hammer. Placement permissions and formation events still apply. Rotation preserves mirroring. The new machine starts with empty inventory, tanks, energy storage and processing state.
- **Garden Cloches and 12 other Immersive Engineering devices** take one item each. Include the entire device in the selection, such as all three blocks of a cloche or all 21 blocks of a watermill. Complete older blueprints work too. Existing builds stay untouched. Disconnect wires before removal. A loaded cloche blocks undo. Confirm demolition with the Ray to drop the contents of all seven slots and discard water and energy.
- A **Create** large water wheel reserves all nine cells and costs one wheel. It retains the axis and validated plank finish. The new location determines flow, rotation speed and connections.

Select the whole machine. Preview details list skipped machines and counts. Other blocks are still copied. An empty selection of clipped machines leaves the previous blueprint intact. Previews show static models or the materials used for assembly. The server checks machine parameters, footprint and the local template on import.

Player blueprints keep each machine independently removable. **Ctrl + Z** undoes the entire job. A catalog entry retains one recipe and one demolition record for the entire structure. A blocked assembly pauses and retries automatically. You can cancel it from the job list. Empty a machine before undoing it. Before dismantling a Mekanism multiblock, shut it down and remove items, energy, fluids and chemicals.

## Undo and demolition

| Situation | What to do |
| --- | --- |
| Work is still in progress | Open **Construction tasks** and choose **Cancel**. The placed blocks must be intact and empty. |
| You just finished a job | **Ctrl + Z** undoes your last completed job, including a whole batch or paste. All parts must be intact, empty, and within 64 blocks in your dimension. |
| You want to remove one structure | Press **Ctrl + X** in build mode, aim at the completed structure, and hold left-click. |
| You want to remove several | In demolition mode, hold **Left Ctrl + left-click** and sweep over targets. Release both, then hold left-click to confirm. |

On servers with higher limits, undoing one plain-block structure larger than 32,768 blocks
takes several ticks. Press the shortcut once and stay within 64 blocks. The swarm checks
the whole build before removing anything and refunds the bill when the site is clear.
Machines and containers keep their original single-operation undo.

Refunds return the items actually spent to the player performing the action. Excess items
drop at their feet. Creative builds have no paid materials to refund.

> **Empty storage first.** If the Ray detects items, energy, or fluids, release and hold
> left-click again within 10 seconds to confirm demolition. Items drop at their blocks.
> Energy and fluids may be lost.

**Job paused?** Return to the same dimension, load the work area, clear obstructions, and
check build permissions. Jobs survive server restarts. In Survival, the Ray stays busy
until the drones return. If they couldn’t return to the original Ray, hold one with space
and choose **Construction tasks → Claim returned supplies**.

## Integrations

These are the minimum versions BuildSwarm accepts for each optional mod.
Check the requirements of the files you install. Newer releases may require a newer Forge,
GuideME for AE2, or MezzConfig for JEI.

- **JEI 15.20.0.100+** (client). Click an ingredient in the construction, blueprint, or
  import preview to see its recipes. Esc takes you back to the preview.
- **Applied Energistics 2 15.0.10+** (client and server). Enable **Use ME materials**.
  Carry a linked, charged Wireless Terminal or Wireless Crafting Terminal within range.
  BuildSwarm checks the offhand and inventory first. It draws from ME storage
  first and uses your inventory for the rest. Refunds go to the player.
- **Curios 5.2.0+** (client and server). With AE2 installed, BuildSwarm also checks accessory slots for a wireless terminal.
- **JEI with AE2.** Transfer a structure recipe in the Pattern Encoding Terminal to set
  the processing inputs. This replaces the input list and keeps the outputs and physical
  pattern. For a tag, the most plentiful matching item in the network takes priority.

## Server settings

Edit `<world>/serverconfig/buildswarm-server.toml`. To supply defaults for new worlds, copy it to `defaultconfigs/buildswarm-server.toml`.

**On shared servers**, the default `PROTECTED` policy blocks ordinary breaking.
Any player with permission to break the affected blocks can still use the Ray
to dismantle a structure and receive the refund. Set `ownerOrAdminOnly = true` under
`[demolition]` to restrict that action to the builder and administrators.

<details>
<summary>Configuration defaults, protection, and backups</summary>

| Section | Setting | Default |
| --- | --- | --- |
| `construction` | `droneSlots` | 1 slot of 64 drones |
| | `freeBlocks` / `blocksPerDrone` | 64 / 256 |
| | `maxStructureAxis` / `maxStructureBlocks` | 64 / 32,768 |
| | `maxBuildBatch` | 64 copies |
| | `interactionRange` / `highlightRange` | 32 / 64 blocks |
| | `baseBlocksPerSecond` / `additionalBlocksPerDronePerSecond` | 64 / 64 |
| | `maxBlocksPerSecond` | 1,024 |
| `demolition` | `baseSeconds` / `durationMultiplier` | 2.0 / 0.25 |
| | `maxSelected` | 16 structures |
| | `ownerOrAdminOnly` / `externalBreakPolicy` | `false` / `PROTECTED` |

`WHOLE_REFUND` dismantles the structure on an allowed external break. `VANILLA` allows
individual drops and ends whole-structure refunds. Test claim and machine mods with your
server’s settings before relying on them.

Back up each dimension’s `data/buildswarm.dat` and the Overworld’s
`data/buildswarm_blueprints_<UUID>.dat` and `data/buildswarm_quick_slots_<UUID>.dat` files together with chunks, player data, and data packs.
The client file `config/buildswarm-client.toml` controls menu blur (`uiShader`), sound effects
(`constructionSounds`), and volume (`soundVolume`).

</details>

## Custom structures

With permission level 2 or higher, bind **Developer mode** in Key Binds and press the key
to enable it for the current session.

- **Add a design.** Open the Ray’s blueprint with **Ctrl + V** and click the gear.
  Enter a unique ID such as `example:town/workshop` and optionally choose a category.
- **Edit a recipe.** Click the pencil beside a catalog entry’s materials. Drag items
  from your inventory or JEI to set the cost, or turn on **Auto materials**.
  Confirming an empty manual list waives the material cost. Drone requirements still apply.

**Save to world** writes to `<world>/datapacks/buildswarm_editor/` and reloads server data.
Editing an existing entry writes a recipe override and leaves its original template intact.

<details>
<summary>Data pack example — charge stone bricks for the Platform</summary>

Create `<world>/datapacks/stone-platform/` with these two files.
The recipe path matches the [built-in recipe](src/main/resources/data/buildswarm/recipes/platform.json)
so the pack overrides its cost without adding another structure.

**`pack.mcmeta`**

```json
{
  "pack": {
    "pack_format": 15,
    "description": "BuildSwarm stone brick platform"
  }
}
```

**`data/buildswarm/recipes/platform.json`**

```json
{
  "type": "buildswarm:structure",
  "auto_materials": true
}
```

Enable the pack and run `/reload`. The Platform now costs **25 stone bricks**.
Automatic costs count a complete door or bed once and a double slab twice. Use a manual
list for blocks without an item form, such as water sources.

</details>

<details>
<summary>Template paths, recipe fields, and legacy examples</summary>

```text
data/<namespace>/buildswarm/structures/<path>.nbt
data/<namespace>/recipes/<path>.json
data/<namespace>/buildswarm/categories/<group>.json
```

- Use gzip-compressed vanilla structure NBT with `palette`, `blocks`, and `size`.
  Entities and air are ignored. A recipe targets its own ID unless `structure` names another.
  Missing or conflicting recipes leave the template visible but unbuildable.
- Set `auto_materials` to `true` to derive the cost from the template. Otherwise supply
  `materials`. Each entry needs `count` and either `item` or `tag`. See the
  [Calibration Station recipe](src/main/resources/data/buildswarm/recipes/calibration_station.json)
  for a custom name stored in the `nbt` field as an SNBT string. Only the requested NBT fields are checked. Replace newer `components` requirements with equivalent 1.20.1 NBT, such as `"nbt": "{CustomModelData:1}"`. A recipe containing `components` or invalid SNBT is rejected.
- `hidden` hides a design from regular players and JEI. Set `enabled` to `false` and reload
  to prevent new placements. Existing jobs and refunds remain valid. Keep `allow_special_blocks`
  off unless you intend to allow special blocks and raw block entity data.
- [Categories](src/main/resources/data/buildswarm/buildswarm/categories/workstations.json)
  list structure IDs in `structures` and sort by ascending `order`. Unlisted designs fall
  back to their recipe’s `category`. For `example:town/workshop`, use the translation key
  `example.structure.town.workshop` in `assets/example/lang/<locale>.json`.
- For a legacy Hut or Watchtower reference, install a data pack for this game version containing the matching template and recipe, then run `/reload`.

</details>

## Development

[Assembly adapters and isolated benchmarks](docs/assemblies-and-benchmarks.md)

Use **JDK 17** and the included Gradle wrapper. On macOS or Linux, use `./gradlew`.

```powershell
.\gradlew.bat build
.\gradlew.bat runClient
.\gradlew.bat runGameTestServer
.\gradlew.bat runGameTestServer -PwithoutJei
.\gradlew.bat runGameTestServer -PwithAe2 -PwithCurios
```

Find the JAR in `build/libs/buildswarm-1.20.1-forge-1.1.1.jar`.

Use `-PwithAe2` to load AE2. Add `-PwithCurios` to test accessory slots.
The default versions match the minimums above. To test other builds, pass Modrinth version IDs
with `-PjeiVersion`, `-Pae2Version`, and `-PcuriosVersion`. Add `-PwithGuideMe` or `-PwithMezzConfig`
when the selected builds require them.

To regenerate just the sample structures and recipes,
run `node tools/generate-assets.mjs --examples-only`. A normal build does not require Node.js.

When distributing a build, use `-PsourceUrl=<URL>` to link to the corresponding source
commit from the in-game mod list. The default link points to this branch.

[Build configuration](build.gradle) · [Port validation](VALIDATION.json) ·
[Mod metadata](src/main/resources/META-INF/mods.toml)

## Licensing

You can include the original BuildSwarm JAR in a modpack. Keep the notices in
`META-INF/` intact so players can find the licenses, credits and source code.

- **Code and data** use the [Mozilla Public License 2.0](LICENSE). When distributing
  a JAR, tell recipients where to get the corresponding source of the covered files
  under MPL-2.0. Include your changes to those files if you distribute a modified build.
- **Models and textures** in `assets/buildswarm/models/` and `assets/buildswarm/textures/`
  use [CC BY 4.0](LICENSES/CC-BY-4.0.txt). When sharing them, credit
  [BuildSwarm by PureNeko](https://github.com/WaiBiBaBo995/BuildSwarm),
  include the [license link](https://creativecommons.org/licenses/by/4.0/) and indicate any changes.

See [NOTICE](NOTICE) for the file paths and attribution details. Third-party works keep their own licenses.
