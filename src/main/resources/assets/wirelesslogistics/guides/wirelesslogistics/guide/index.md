---
navigation:
  title: Wireless Logistics
  icon: wirelesslogistics:logistics_controller
  position: 0
---

# Wireless Logistics

<ItemImage id="wirelesslogistics:logistics_controller" scale="4" />

Wireless Logistics moves items, fluids, energy and (with Mekanism) chemicals between blocks **without cables**.
Everything happens in one block, the [Logistics Controller](controller.md): you program it with a node graph,
like a visual script.

A typical graph:

1. **Tick** fires an event every few ticks.
2. **Extract** takes items out of a chest you linked with a **Block Link**.
3. **Insert** puts them into another linked block.

## Pages

* [Logistics Controller](controller.md): the block, crafting and limits
* [The editor](editor.md): controls, shortcuts, zoom and small screens
* [Transport nodes](transport.md): items, fluids and energy
* [Logic nodes](logic.md): sensors, comparisons and redstone
* [Chemicals](chemicals.md): Mekanism gases, infusion types, pigments and slurries
* [Other mods](integrations.md): AE2, CC: Tweaked, Jade, JEI
* [Server settings](config.md): limits for server owners
