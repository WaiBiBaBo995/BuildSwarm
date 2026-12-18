# BuildSwarm

**English** · [简体中文](README.zh-CN.md)

![Minecraft Java Edition 1.12.2](https://img.shields.io/badge/Minecraft-1.12.2-56852B)
![Forge 14.23.5.2847+](https://img.shields.io/badge/Forge-14.23.5.2847%2B-D86729)
![Java 8](https://img.shields.io/badge/Java-8-376F9B)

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

Use **Minecraft Java Edition 1.12.2**, **Java 8**, and **Forge 14.23.5.2847+** for that game version.
Put the BuildSwarm JAR in your instance’s `mods/` folder. For multiplayer, install the **same JAR**
on the server and every client. Update both sides to [1.1.1](CHANGELOG.md) together.
Compare the SHA-256 checksums to verify that the files match.

No other mods are required. [JEI, Applied Energistics 2, Immersive Engineering, Mekanism and Mekanism Generators](#integrations) are optional.

## First build

### Make a 5×5 platform

Craft one **Constructor Ray** at a crafting table using this layout.
In Creative, take it from the **BuildSwarm** tab and skip the material requirements.

| Row | Left | Center | Right |
| --- | --- | --- | --- |
| Top | Iron ingot | Gold or copper ingot | Iron ingot |
| Middle | Redstone dust | Glass | Redstone dust |
| Bottom | Iron ingot | Gold or copper ingot | Iron ingot |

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

1. Craft **4 Swarm Drones** from 2 iron ingots, 1 gold or copper ingot, and 1 redstone dust in any order.
   Drag the drones onto the Ray in your inventory. Hover over the Ray to manage its slots. You can also hold drones in your offhand and right-click with the Ray. Copper uses the `ingotCopper` ore dictionary entry.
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
**Options → Controls → BuildSwarm**.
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
| Right-click (default) | Load offhand drones first in build mode. Clear a projection or leave selection or demolition mode. Open the menu when idle. |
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


**Sharing across game versions.** The same `BuildSwarm:1:` envelope works for designs with equivalent states. The 1.12.2 port maps common flattened blocks such as wool, planks, stone bricks and logs to their legacy metadata. Catalog IDs and geometry must match. Missing blocks or unsupported states can prevent import. The receiving world calculates its own bill.

Start a fresh world for each game version. The share code transfers a design. Items, jobs and player libraries stay in the original world.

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
or browse for a file. If your launcher cannot open the native file picker, put the file in that folder and click **Refresh**.

| Source | How to import |
| --- | --- |
| Litematica | Open a `.litematic` in format versions 4–7. You can select individual regions. |
| Building Gadgets 2 | Open a Template Manager `.json`, or copy the template JSON and press **Ctrl + V** on the file list. |
| Create Schematic Table | Open an exported local `.nbt` structure file. |

Select the regions, crop the XYZ bounds if needed (zero-based, both ends included), then choose
**Check blocks and preview**. Deselect conflicting regions if blocks overlap. Hover over a missing
or restricted type to highlight its positions in red. Replace or skip each type, or apply the same
choice to the remaining types. Once the server checks the materials, project directly or save to
**My blueprints**. The Ray’s own blueprint stays intact.

- Files can be up to **8 MiB**, with a **64 MiB** budget for decoded NBT. The cropped selection
  can span **512 blocks per axis** and contain up to **500,000 blocks**. Saving and sharing still
  use the library limits. If a design is too large to save, project it directly or crop it further.
- Large designs split automatically into sections sharing a single anchor and one set of drones.
  The largest section determines the drone count. A job allows up to 512 sections and 500,000 blocks across all copies. Load the worksite chunks before starting. The server collects the full material bill in advance.
- Keep paired blocks and machines intact. Imports discard inventories and machine settings. Create support is limited to local files. Offhand items, glue and Copycat materials require a newer game version.

### Machine presets

Install the corresponding optional mod on both sides to see its presets.

- **Immersive Engineering 0.12-98** provides the following 21 presets. BuildSwarm bills their component blocks, then uses IE to form the machine. Include the entire machine when copying. The complete Excavator forms the wheel first. Building the body alone pauses if it would also assemble an unclaimed wheel.
  - Coke Oven, Crude Blast Furnace, Improved Blast Furnace, Alloy Kiln, Arc Furnace and Crusher
  - Item Silo, Sheetmetal Tank, Lightning Rod and Diesel Generator
  - Industrial Squeezer, Industrial Fermenter, Refinery and Mixer
  - Assembler, Automated Engineer’s Workbench, Bottling Machine and Metal Press
  - Excavator Body, Bucket Wheel and Excavator with Bucket Wheel
- **Mekanism 9.8.3.390** supplies the Dynamic Tank, Induction Matrix, Thermoelectric Boiler and Thermal Evaporation Plant. Configure the dimensions, component tiers and ports available for each machine.
- **Mekanism Generators 9.8.3.390**, installed with Mekanism, adds the Industrial Turbine and Fusion Reactor. Each turbine rotor uses two blades. Undo returns the actual materials spent. The reactor starts empty and unpowered.
- Include the whole footprint of a Garden Cloche, Sample Drill, Blast Furnace Preheater, Fluid Pump, Gun Turret or Chemical Thrower Turret when copying. Each costs and refunds one item. Empty and disconnect machines before dismantling.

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

- **JEI 4.16.1.1013** can open recipes from the material list and drag ingredients into the editor.
- **Applied Energistics 2 rv6-stable-7** can supply materials through a linked, powered wireless terminal in your inventory or offhand. Network range and permissions apply. With JEI installed you can transfer bills to a pattern terminal.
- For Immersive Engineering and Mekanism see [Machine presets](#machine-presets). This branch has no Curios accessory slot, native Create integration or the newer Fission Reactor and Supercritical Phase Shifter.

## Server settings

Edit `config/buildswarm.cfg` and restart the game or server. The server enforces material costs, permissions, range and construction speed.

**On shared servers**, the default `PROTECTED` policy blocks ordinary breaking.
Any player with permission to break the affected blocks can still use the Ray
to dismantle a structure and receive the refund. Set `B:ownerOrAdminOnly=true` under
`demolition` to restrict that action to the builder and administrators.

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
`data/buildswarm_blueprints_<UUID>.dat` and `data/buildswarm_quick_slots_<UUID>.dat` files together with chunks, player data, and custom structure files.
The client file `config/buildswarm-client.cfg` controls menu blur (`uiShader`), sound effects
(`constructionSounds`), and volume (`soundVolume`).

</details>

## Custom structures

With permission level 2 or higher, bind **Developer mode** in Controls and press the key
to enable it for the current session.

- **Add a design.** Open the Ray’s blueprint with **Ctrl + V** and click the gear.
  Enter a unique ID such as `example:town/workshop` and optionally choose a category.
- **Edit a recipe.** Click the pencil beside a catalog entry’s materials. Drag items
  from your inventory or JEI to set the cost, or turn on **Auto materials**.
  Confirming an empty manual list waives the material cost. Drone requirements still apply.

**Save to world** writes to `<world>/buildswarm/` and reloads server data.
Editing an existing entry writes a recipe override and leaves its original template intact.


For manual edits, put the following files under the world's `buildswarm/` directory. Reopen the world to apply changes.

| Resource | Example |
| --- | --- |
| Structure NBT | `structures/example/town/workshop.nbt` |
| Recipe | `recipes/example/town/workshop.json` |
| Category | `categories/example/workshops.json` |

To charge 25 stone bricks for a platform, write the following to `recipes/buildswarm/platform.json`. Use `data` for item metadata or a `tag` such as `ingotCopper` for an ore dictionary ingredient. Set `auto_materials` to generate a bill from the template.

```json
{"type":"buildswarm:structure","category":"buildings","materials":[{"item":"minecraft:stonebrick","data":0,"count":25}]}
```

## Development

Launch Gradle with **JDK 25**. RetroFuturaGradle 2.0.3 uses MCP stable_39 and the resolver provisions a Java 8 toolchain. Players run the mod on Java 8 and Forge. The first build downloads and decompiles Minecraft.

```powershell
.\gradlew.bat build
.\gradlew.bat runClient -Psmoke
.\gradlew.bat runClient -Psmoke -PwithMachines -PwithJei -PwithAe2 -PwithGenerators
```

Install `build/libs/buildswarm-1.12.2-forge-1.1.1.jar`. The `-dev.jar` is for development. The smoke harness creates a new singleplayer world and exits automatically. Check the console for `BUILDSWARM_SMOKE_OK` and `BUILDSWARM_CLIENT_OK`. Optional flags include `-PwithJei`, `-PwithAe2`, `-PwithImmersiveEngineering`, `-PwithMekanism` and `-PwithGenerators`. The last flag includes the base Mekanism mod. Logs and screenshots are under `run-smoke/`.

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
