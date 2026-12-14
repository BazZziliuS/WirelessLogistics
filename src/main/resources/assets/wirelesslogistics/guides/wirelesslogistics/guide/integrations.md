---
navigation:
  title: Other mods
  parent: index.md
  position: 55
---

# Other mods

Every integration is optional: its nodes and features only appear when the mod is installed.

## Applied Energistics 2

The *ME Network* nodes take a **Block Link to any block of a network** (cable, drive, interface...). The network
has to be powered. *item* is an id (`minecraft:iron_ingot`, `minecraft:water`) or a tag (`#c:ingots`).

* **ME Count**: how many items (or mB) the network holds, like a level emitter.
* **ME Extract**: takes items or fluid out of the network into linked Insert / Insert Fluid nodes.
* **ME Insert**: puts what it receives into the network; with an item set, only matching things.
* **ME Craft**: requests an amount from the crafting CPUs, unless that item is already being crafted.

The search button next to *item* first lists what the linked network holds, with the amount (fluids in mB) and
whether it can be crafted, then every item and fluid of the game. Enter picks the first one.

![ME item search](me_search.png)

Keep 100 iron ingots in stock: Tick → ME Count (`minecraft:iron_ingot`) → Compare (*value* < 100) → *true* → ME Craft.

## Refined Storage

The nodes of the *Refined Storage* category work like the ME ones, for a Refined Storage 2 network: link **any
block of the network** (cable, disk drive, interface...), the network has to be powered. *Item* is an id or a
`#tag`.

* **RS Count**: how many items (or mB) the network holds, like a detector.
* **RS Extract**: takes items or fluid out of the network into the linked Insert and Insert Fluid nodes.
* **RS Insert**: puts what it receives into the network; with an item set, only what matches.
* **RS Craft**: asks the autocrafters for an amount, unless a task for that item is already running.

## Create

* **Kinetics** reads the linked kinetic block (a shaft, a cog, a machine): its *speed* in RPM, the *stress* of its
  network against the *capacity* in stress units, and whether it is *overstressed*, like the engineer's goggles.
* **Set Speed** sets a **Rotational Speed Controller** or a **Creative Motor** to a speed, -256 to 256 RPM.

Slow a line down before it stalls: Tick → Kinetics → Compare (*a* = *stress*, `>`, *b* = *capacity*) → *true* →
Set Speed (32).

## Thermal, Powah and other FE mods

They need no nodes of their own: their machines, cells and tanks work with Extract / Insert, the fluid nodes and
Extract Power / Insert Power, and Sensor reads their energy.

## Draconic Evolution

Draconic energy (OP) is a long: an energy core holds far more than an int of FE. These nodes work with OP directly.

* **Energy Core**: how full the linked blocks are, in percent and in OP. Link an **energy pylon** of the core.
* **Move OP**: moves OP from the *from* blocks to the *to* blocks, up to billions per event (server limit
  `maxOpPerOperation`). Pylons, cores, reactor stabilizers and injectors, capacitors all work.
* **Reactor**: what a reactor shows: state, temperature, containment field %, saturation %, fuel left %,
  generation and field drain. Link its core, a stabilizer or an injector.
* **Reactor Control**: shut down, charge or activate, only when the reactor allows it.

Shut a reactor down before its field gets low: Tick → Reactor → Compare (*field* < 30) → *true* → Reactor Control
(*Shut down*).

## Mekanism Generators

The *Mekanism* category (next to the chemical nodes) adds two nodes for the **fission reactor**. Link a casing, a port or the logic adapter of
a formed reactor.

* **Fission Reactor**: what the reactor shows: state (*invalid*, *inactive*, *active*, *disabled* by the meltdown
  protection), temperature in K, damage %, the burn rate, its limit and the most it can burn, fuel, coolant,
  heated coolant and waste in %.
* **Fission Control**: *SCRAM*, *Activate*, or *Set burn rate* from *rate in* (kept between 0 and the maximum).
  A reactor disabled by the meltdown protection cannot be activated.

SCRAM before it is too late: Tick → Fission Reactor → Compare (*damage* > 0, or *waste* > 90) → *true* →
Fission Control (*SCRAM*).

## CC: Tweaked

A computer next to the controller (or on a wired modem) sees it as `peripheral.find("wireless_logistics")`:

| Method | |
| --- | --- |
| `getStatus()` | nodes, links, limits, redstone output, whether the event limit was hit |
| `getNodes()` | every node: `{ id, type, category }` |
| `getValues(id)` | a node's values by name: `getValues(3).value` is what a Sensor read |
| `setValue(id, name, value)` | changes a setting, e.g. `setValue(5, "rate", 16)` |
| `call(name)` | runs the Function node with that name |

The **Computer Event** node sends `os.pullEvent("wireless_logistics")` with the controller's name, an event name and a value.

## Jade

Looking at a controller shows its graph's size, whether it is waiting, its redstone output and attached computers.

## JEI

In the editor, hover an item (in a buffer, or an item id in a field) and press **R** for its recipes or **U** for its uses.
