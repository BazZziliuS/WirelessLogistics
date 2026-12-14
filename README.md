<div align="center">

# Wireless Logistics

**Logistics without pipes: move items, fluids, energy and chemicals with a visual node graph.**

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=for-the-badge)](https://www.minecraft.net/)
[![NeoForge](https://img.shields.io/badge/NeoForge-21.1.256-E36A2E?style=for-the-badge)](https://neoforged.net/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Java](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net/)

![Version](https://img.shields.io/badge/version-1.0.0-blue?style=flat-square)
![Environment](https://img.shields.io/badge/environment-client%20%2B%20server-informational?style=flat-square)
![Languages](https://img.shields.io/badge/lang-English%20%7C%20Русский-success?style=flat-square)
[![License: MIT](https://img.shields.io/badge/license-MIT-yellow?style=flat-square)](LICENSE)

[![Modrinth](https://img.shields.io/modrinth/dt/1quvaCig?style=for-the-badge&logo=modrinth&label=Modrinth&color=00AF5C)](https://modrinth.com/mod/wireless-logistics)
[![CurseForge](https://img.shields.io/curseforge/dt/1872219?style=for-the-badge&logo=curseforge&label=CurseForge&color=F16436)](https://www.curseforge.com/minecraft/mc-mods/wireless-logistics)

![Mekanism](https://img.shields.io/badge/Mekanism-supported-3A7BD5?style=flat-square)
![AE2](https://img.shields.io/badge/Applied%20Energistics%202-supported-8C7CE0?style=flat-square)
![Refined Storage](https://img.shields.io/badge/Refined%20Storage-supported-4FA3A0?style=flat-square)
![Create](https://img.shields.io/badge/Create-supported-C98A4B?style=flat-square)
![CC: Tweaked](https://img.shields.io/badge/CC%3A%20Tweaked-supported-C9A15A?style=flat-square)
![JEI](https://img.shields.io/badge/JEI-supported-4CAF50?style=flat-square)
![Jade](https://img.shields.io/badge/Jade-supported-4CAF50?style=flat-square)
![GuideME](https://img.shields.io/badge/GuideME-guide-4CAF50?style=flat-square)

<img src="docs/images/editor.png" alt="The node editor of the Logistics Controller" width="820">

</div>

---

## About

Instead of pipes and cables there is one block: the **Logistics Controller**. Inside it you build a graph of
nodes, such as "every 20 ticks, take iron out of this chest, pass it through a filter and put it over there". The
graph runs on the server, keeps working while nobody is around, and stays with the controller when you break it.

<div align="center">
<img src="docs/images/controller.png" alt="The Logistics Controller: a rack two blocks tall with a drive bay for items, energy, fluids and chemicals, a screen showing its graph and a wireless emitter on top" width="640">
</div>

## Features

- 🧩 **Visual editor** in the style of an IDE, with a searchable node palette, a properties panel, a minimap,
  zoom and keyboard shortcuts. Works on 4K displays, and on small screens through a compact mode.
- 📦 **Items, fluids, energy** and **Mekanism chemicals**: extract and insert with rates and limits.
- 🔎 **Filters** by name, ID or tag, as a whitelist or a blacklist.
- 🔴 **Logic and redstone**: sensors, comparisons, redstone output, and a tick node with redstone modes.
- 🧠 **Functions**: reusable parts of a graph, with parameters.
- 🎯 **Pick blocks in the world**, with the chosen side highlighted.
- 👁 **Show in world**: linked blocks and the controller's range light up, also through walls.
- 🛡 **Owner permissions**: a controller only works with blocks its owner may use themselves, so claims
  (FTB Chunks, Open Parties and Claims, ...) are respected.
- ⚙️ **Server limits** on nodes, links, range, events and transfer amounts, to keep servers lag-free and fair.
- 📖 **In-game guide** (GuideME) in English and Russian.

<div align="center">
<img src="docs/images/show_in_world.png" alt="Linked blocks highlighted in the world" width="640">
</div>

## Installation

1. Install [NeoForge](https://neoforged.net/) **21.1.x** for Minecraft **1.21.1**.
2. Install [Kotlin for Forge](https://modrinth.com/mod/kotlin-for-forge), because the mod is written in Kotlin.
3. Install [GeckoLib](https://modrinth.com/mod/geckolib), which draws and animates the controller.
4. Put the mod jar into your `mods` folder. The mod is needed on both the client and the server.

All integrations are optional. Each one turns itself on when its mod is installed.

## Quick start

1. Craft and place a **Logistics Controller** (it is two blocks tall), then **right click** it.
2. Press **Space** on the canvas and add a *Tick* node, two *Block Link* nodes, an *Extract* node and an *Insert* node.
3. In each *Block Link* node press **Select** and click a chest in the world.
4. Link Tick → Extract → Insert, and link each block to the *block in* pin of its node.
5. Close the editor and the items start moving. **Sneak + right click** the controller to see what it is linked to.

The in-game guide has the details: press **G** while looking at the controller, or use the 📖 button in the editor.

## Nodes

| Category | Nodes |
|----------|-------|
| World | Block Link (pick a block and a side in the world), Time & Weather |
| Items | Extract, Insert (with a limit), Filter (name / ID / tag, whitelist or blacklist) |
| Fluids | Extract Fluid, Insert Fluid |
| Power | Extract Power, Insert Power |
| Mekanism | Extract Chemical, Insert Chemical *(Mekanism)*; Fission Reactor, Fission Control *(Mekanism Generators)* |
| ME Network | ME Count, ME Extract, ME Insert, ME Craft *(AE2)* |
| Refined Storage | RS Count, RS Extract, RS Insert, RS Craft *(Refined Storage 2)* |
| Create | Kinetics, Set Speed *(Create)* |
| Computers | Computer Event *(CC: Tweaked)* |
| Logic | Redstone, Sensor, Compare, Math, Redstone Output, Notify |
| Utilities | Variable, Tick (redstone modes), Buffer |
| Functions | Function, Call |

## Integrations

| Mod | Adds |
|-----|------|
| **Mekanism** | Chemical nodes for gases, infusion types, pigments and slurries |
| **Mekanism Generators** | Fission reactor: read it, SCRAM, activate, set the burn rate |
| **Applied Energistics 2** | ME network nodes: count by ID or tag, extract, insert, autocraft |
| **Refined Storage 2** | The same four nodes for an RS network: count, extract, insert, autocraft |
| **Create** | Kinetics reads the speed, stress and capacity of a kinetic block; Set Speed drives a speed controller or a creative motor |
| **CC: Tweaked** | The controller is a `wireless_logistics` peripheral (status, nodes, values, calling functions), plus a *Computer Event* node |
| **Draconic Evolution** | OP nodes beyond the int limit of FE (energy core level, Move OP) and reactor monitoring and control |
| **Jade** | Controller status when you look at it |
| **JEI** | R / U on items in the editor, and an info page for the controller |
| **GuideME** | The in-game guide |
| **Claim mods** | Owner permission checks through the standard NeoForge events |

The classes of these mods are only loaded when the mod is installed. Thermal, Powah and other FE mods need no
nodes of their own: their machines and cells work with the item, fluid and power nodes.

## Configuration

Both files can be edited in game: **Mods → Wireless Logistics → Config**.

**Server**: `serverconfig/wirelesslogistics-server.toml` in the world folder.

| Setting | Default | Description |
|---------|:-------:|-------------|
| `maxNodes` | 128 | Nodes per controller |
| `maxLinks` | 512 | Links per controller |
| `maxGraphKiB` | 2048 | Largest graph a player may upload |
| `disabledNodes` | — | Node types nobody can place |
| `maxEditDistance` | 64 | How far a player may be from the controller to edit it |
| `maxLinkDistance` | 64 | Range of block links, 0 for no limit |
| `permissionCheck` | `interact` | What the owner must be allowed to do with a linked block: `interact`, `break` or `none` |
| `minTickInterval` | 5 | Fastest tick rate (ticks between events); one event moves up to `maxItemsPerOperation` |
| `maxEventsPerTick` | 1024 | Events per controller and game tick |
| `maxEventDepth` | 64 | Longest event chain |
| `maxItemsPerOperation` | 1024 | Items per node and event |
| `maxFluidPerOperation` | 64000 | Fluid or chemical (mB) per node and event |
| `maxEnergyPerOperation` | 1000000 | FE per node and event |
| `maxOpPerOperation` | 1000000000 | Draconic OP per Move OP node and event |

**Client**: `config/wirelesslogistics-client.toml` holds the UI scale, the width below which the editor
switches to compact mode, the editor layout, and whether the signal waves above the controller are drawn.

## Development

### Source layout

```
src/main/kotlin/org/cloudea/wirelesslogistics/
├── WirelessLogistics.kt     @Mod entry point: registration, networking, events
├── registry/                DeferredRegisters for blocks, items, block entities; the node catalog (ModNodes)
├── block/                   ControllerBlock, the block entity holding the graph, and its ticker
├── item/                    ControllerBlockItem
├── graph/                   the graph model (common code): Graph, nodes in node/*, pins in pin/*, events
├── network/                 packets (packet/*), registration and server handlers
├── selection/               server side of block selection
├── access/                  owner permission checks
├── config/                  ServerConfig and ClientConfig (ModConfigSpec)
├── integration/             mekanism, ae2, computercraft, jade, jei, guideme
├── util/                    NBT serialization, checked transfers (Transfers), logging
└── client/                  client only
    ├── editor/              the graph editor: node rendering, properties panel, translations (EditorLang)
    ├── imgui/               imgui setup, UI scale (HiDPI / 4K), font, theme
    ├── screen/              the controller screen
    ├── selection/           block selection in the world, highlights
    ├── renderer/            BlockEntityRenderer of the controller
    └── network/             client packet handlers

src/gametest/                tests (a separate source set, not part of the mod jar)
```

Common code (`graph`, `network`, `block`, ...) never references client classes, except for side-checked
calls through `client.ClientHooks`.

Translations live in `assets/wirelesslogistics/lang/{en_us,ru_ru}.json`, with editor keys under `gui.wirelesslogistics.*`.
The UI font, JetBrains Mono, is bundled for Cyrillic support.

### Building and testing

Requires **JDK 21** (Gradle 8.14 does not run on JDK 25):

```
gradlew build                # the mod jar, with imgui bundled through jarJar
gradlew runGameTestServer    # server GameTests: graph behaviour in a real world
gradlew runClientAutoTest    # a client walks through the editor, screenshots go to run-autotest/screenshots
gradlew runLoadTestServer    # load test: hundreds of busy controllers, spark report and a JFR profile in build/loadtest.jfr
```

The GameTests also cover the integrations with the real mods loaded: items and fluids through an ME network,
ME extraction by tag, ME nodes without a network, items through a Refined Storage network and RS Count by tag,
Create speed set and read on a creative motor, the CC: Tweaked peripheral and its Lua functions, Mekanism
chemicals, Jade's data and claim permissions. The client autotest checks that JEI and the GuideME guide are
connected, that every example graph loads whole, and takes the screenshots of this README.

`runClientAutoTest` uses its own `run-autotest` folder and world, and never touches the worlds in `run`.
The client autotest needs a real window, so it is run locally only; GitHub Actions runs the server GameTests on every push.

## License

Wireless Logistics is released under the [MIT License](LICENSE).
The bundled JetBrains Mono font is licensed under the SIL Open Font License 1.1.
