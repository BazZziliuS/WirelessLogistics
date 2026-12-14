---
navigation:
  title: Logistics Controller
  icon: wirelesslogistics:logistics_controller
  parent: index.md
  position: 10
item_ids:
- wirelesslogistics:logistics_controller
---

# Logistics Controller

<ItemImage id="wirelesslogistics:logistics_controller" scale="4" />

The controller runs a node graph. **Right click** it to open the editor.

* The controller is a rack two blocks tall: it needs a free block above it.
* The graph runs on the server, also while nobody looks at it, as long as the chunk is loaded.
* Linked blocks must be loaded and within the controller's range (see below). Chunks are never loaded for you.
* Breaking the controller keeps its graph on the item: place it again and it continues where it stopped.
* Items stored in the buffers of a node you delete drop on top of the controller.

## Range

Linked blocks must be within the controller's range: **64 blocks** by default, the server may change it
(see [Server settings](config.md)). The range is a sphere around the controller.

* The properties panel of the editor shows the range when no node is selected.
* A **Block Link** to a block out of range does nothing, and its node says so in red: *Too far: 80 > 64 blocks*.
* While you pick a block in the world, the hint above the hotbar turns red for blocks out of range.

## Show in world

To see what a controller is linked to, **sneak + right click** it, or press the eye button in the editor's
toolbar (or **Show in world** in the properties panel). For 10 seconds, also through walls:

* linked blocks are outlined, **green** in range, **red** too far, with their chosen side filled;
* a line runs from the controller to each of them;
* the edge of the range is drawn as a ring at the controller's height and at the height of your feet.

The hint above the hotbar counts the linked blocks and how many of them are too far.

## Owner and claims

The player who places a controller owns it. Its links only work with blocks the owner could use themselves:
before using a block, the server asks claim and protection mods (FTB Chunks, Open Parties and Claims, ...)
whether the owner may right click it. If they may not, the link does nothing, as if the block were not there.

* What is checked is a server setting: may the owner open the block (default), break it, or nothing.
* The answer is remembered for 5 seconds, so a changed claim takes effect after a moment.
* Whoever places a controller becomes its new owner, also when it is placed from an item with a graph.
* Controllers placed before this check existed have no owner and are not checked until placed again.

## Redstone

The whole controller reacts to redstone too. Pick how in the properties panel (nothing selected):

* **A signal switches it off** (default): a lever next to the controller stops the whole graph.
* **Runs only with a signal**: the graph runs only while the block is powered.
* **Ignore redstone**: the graph always runs.

A switched off controller stops its signal waves, the editor and Jade say why. Its own Redstone Output does not
switch it off through the dust next to it.

* A **Tick** node can run always, only while the controller is powered, only while it is not, or once per pulse.
* A **Redstone Output** node makes the controller emit a signal itself.
