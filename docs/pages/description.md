<div align="center">

![The node editor of the Logistics Controller](https://raw.githubusercontent.com/BazZziliuS/WirelessLogistics/main/docs/images/editor.png)

**Logistics without pipes: move items, fluids, energy and chemicals with a visual node graph.**

</div>

## What it is

Instead of pipes and cables there is one block: the **Logistics Controller**. Inside it you build a graph of
nodes, like *"every 20 ticks, take iron out of this chest, pass it through a filter and put it into that
furnace"*. The graph runs on the server, keeps working while nobody is around, and stays with the controller
when you break it.

![The Logistics Controller](https://raw.githubusercontent.com/BazZziliuS/WirelessLogistics/main/docs/images/controller.png)

## Features

- 🧩 **Visual editor** in the style of an IDE: a searchable node palette (click or drag nodes onto the canvas),
  a properties panel, a minimap, zoom, grid snapping with Shift and keyboard shortcuts. Sharp on 4K screens,
  with a compact layout for small ones.
- 📦 **Items, fluids, energy and Mekanism chemicals**: extract and insert with rates and limits. Extract only
  takes what the target can accept right now, so nothing piles up when a machine is full.
- 🔎 **Filters** by name, ID, tag, or an item with its data (NBT), as a whitelist or a blacklist, with an item
  search that lists every item with its icon.
- 🔴 **Logic and redstone**: sensors, comparisons, math, redstone output, and a tick node with redstone modes.
  A redstone signal can switch the whole controller off.
- 🧠 **Functions**: reusable parts of a graph, with parameters.
- 📋 **Copy and paste** nodes between controllers, and **save graphs** to files to load them anywhere.
  Everything pasted or loaded is validated.
- 🎯 **Pick blocks in the world** with the chosen side highlighted, and **show in world** what a controller is
  linked to, even through walls.
- 🛡 **Owner permissions**: a controller only works with blocks its owner may use, so claim mods
  (FTB Chunks, Open Parties and Claims, ...) are respected.
- ⚙️ **Server limits** on nodes, links, range, events and transfer amounts keep servers lag-free and fair.
- 📖 **In-game guide** (GuideME) in English and Russian, with pictures, and **ready-made example graphs** in
  the load menu: a furnace with auto fuel, sorting by tags, a Draconic reactor regulator.
- 🌦 **Time & Weather** node: do things only at night, while it rains, or once a day.

![Linked blocks highlighted in the world](https://raw.githubusercontent.com/BazZziliuS/WirelessLogistics/main/docs/images/show_in_world.png)

## Integrations

All of them are optional: each one turns itself on when its mod is installed.

| Mod | Adds |
|-----|------|
| **Mekanism** | Chemical nodes for gases, infusion types, pigments and slurries |
| **Applied Energistics 2** | ME nodes: count, extract, insert and autocraft by ID or tag; the item search lists what the network holds and can craft |
| **Refined Storage 2** | RS nodes: count, extract, insert and autocraft by ID or tag |
| **Create** | Kinetics (speed, stress, capacity) and Set Speed for a speed controller or a creative motor |
| **Draconic Evolution** | Energy Core and Move OP nodes (OP beyond the FE limit), Reactor and Reactor Control nodes: a graph can run a reactor (tested on a real one) |
| **CC: Tweaked** | The controller is a `wireless_logistics` peripheral, plus a *Computer Event* node |
| **Jade** | Controller status when you look at it |
| **JEI** | R / U on items in the editor, and an info page for the controller |
| **GuideME** | The in-game guide |

## Quick start

1. Craft and place a **Logistics Controller**, then **right click** it.
2. Press **Space** on the canvas (or drag from the palette) and add *Tick*, two *Block Link*, *Extract* and *Insert*.
3. In each *Block Link* press **Select** and click a chest in the world.
4. Link Tick → Extract → Insert, and link each block to the *block in* pin of its node.
5. Close the editor and the items start moving.

Press **G** while looking at the controller (with GuideME installed) or the 📖 button in the editor for the guide.

## Requirements

- Minecraft **1.21.1** with **NeoForge 21.1**
- [Kotlin for Forge](https://modrinth.com/mod/kotlin-for-forge)
- Needed on **both the client and the server**

## Links

- Source code and issues: [GitHub](https://github.com/BazZziliuS/WirelessLogistics)
- License: MIT

---

### 🇷🇺 Коротко по-русски

Логистика без труб: один блок, **Логистический контроллер**, и граф узлов внутри него. Узлы двигают предметы,
жидкости, энергию и химикаты Mekanism, фильтруют (по названию, ID, тегу или NBT), считают, реагируют на
редстоун и работают с AE2, Refined Storage, Create, Draconic Evolution и CC: Tweaked. Интерфейс и встроенное руководство переведены на
русский.
