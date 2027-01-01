# Changelog

All notable changes to this project will be documented in this file.
A release is published automatically when `mod_version` in `gradle.properties` is raised: its notes are the
section of that version below.

## [1.8.1] - 2027-01-01

### Fixed

- The game or the server sometimes hung forever while starting with Mekanism: both mods were created at the same moment
  and waited for each other. Wireless Logistics is now created after the mods it has nodes for.

## [1.8.0] - 2026-12-30

### Added

- Several nodes are linked with one drag: select them (a box or Ctrl + click) and drag a link from a pin of one of them.
  The same pin of every selected node is linked to the target, or to the new node when the link is dropped on the empty
  canvas. The links are shown while dragging, links that exist already are not doubled, nodes without a matching pin are
  left out, and one Ctrl + Z takes it all back.

## [1.7.4] - 2026-12-27

### Fixed

- Anybody could open and change a Logistics Controller in somebody else's claim: the server only checked the distance.
  Now claim and protection mods decide, as for a right click on the block, and the editor closes when they refuse.
  `permissionCheck = "none"` turns this off together with the check of the links.

## [1.7.3] - 2026-12-26

### Fixed

- The game froze when the editor opened a graph with a node that has no saved position, if the graph was last saved
  at another UI size or zoom.

## [1.7.2] - 2026-12-26

### Fixed

- The preview of a Building Gadgets 2 gadget still crashed the game when the copy had the top of a Logistics Controller
  in it. 1.7.1 only fixed the lower half.

## [1.7.1] - 2026-12-26

### Fixed

- The game crashed while a Building Gadgets 2 gadget showed the preview of a copied area with a Logistics Controller
  in it, and crashed again on every join until the gadget left the hand.

## [1.7.0] - 2026-12-14

### Changed

- The Logistics Controller has a new model: a rack two blocks tall in the style of Mekanism. A drive bay for each
  kind of thing it moves (items, energy, fluids, chemicals) with its own light, ports with coloured rings, a screen
  with a node graph and an emitter on top.
- When placed, the controller unfolds: the top rises, the screen switches on, the drive bays slide out one after the
  other and the emitter comes up. While its graph runs, the emitter turns, the drive lights blink and a packet runs
  across the screen; it stands still when redstone switches it off or the graph is paused.
- The screen, the lights and the edge strips glow in the dark.
- The controller needs a free block above it. Breaking either half breaks the whole controller, which drops once,
  with its graph. A controller placed by an older version gets its top on its own when the block above it is free,
  and draws as the cabinet alone otherwise.
- [GeckoLib](https://modrinth.com/mod/geckolib) is now required.

## [1.6.1] - 2026-12-14

### Added

- Extract Fluid and Extract Chemical have a *filter out*: a Filter picks fluids and chemicals by name, id or tag, and
  its search then lists fluids or Mekanism chemicals.
- The palette shows the Filter in the Fluids and Mekanism categories too.
- The tooltip of a controller that keeps a graph tells how many nodes and links it has.

### Changed

- A cheaper recipe for the Logistics Controller: iron, redstone, ender pearls and a comparator.
- The controller stacks to 64.
- Wider drop-down fields and lists; the Filter's match modes read Name, Id, Tag, With data (NBT), for items, fluids
  and chemicals alike.
- A broken controller keeps the block's name in the player's language instead of an English one with its graph;
  items named that way before lose the old name.

## [1.6.0] - 2026-12-14

### Added

- Live values: the tooltip of a value pin and the readings of the properties panel show what the server holds now,
  and the panel shows what the node did in the last minute: a chart when it changes, one line when it is steady.
- Ctrl + click adds a node to the selection or takes it out.
- Pause and step: the toolbar stops the Tick nodes of a graph and fires them once at a time.
- Switch nodes off without deleting them (M): events go on through them, a switched off filter lets everything
  through.
- Notes on nodes, shown when the mouse is over the node.
- Find in the graph (Ctrl+F): names, linked blocks, coordinates, values and notes, in a list under the field
  that the arrows and Enter walk.
- Settings of several nodes of one type at once, and aligning the selection.
- Templates: save nodes as a template of the palette, add them by click or drag.
- Pick several blocks at once (Shift + click, Ctrl + click two corners), also without the editor (Ctrl + right
  click on the controller): each gets a Block Link.
- **Notify** node: a chat message, a line above the hotbar or a title for the owner, when a condition becomes true.

### Changed

- The network protocol changed: server and players need the same version.

## [1.5.0] - 2026-12-14

### Added

- Graph analysis (wand button): finds fewer, bigger transfers, chains that can become one, duplicate Block Links
  and Ticks, nodes that do nothing, Ticks that are too fast, and can arrange and frame the graph. It shows the work
  a second before and after, applies what you tick as one change (Ctrl+Z takes it back) and marks the changes
  that move items at other moments.
- Mekanism Generators fission reactor: **Fission Reactor** reads its state, temperature, damage, burn rate and
  tanks; **Fission Control** SCRAMs it, activates it or sets its burn rate.

- Item search: what is at hand comes first, the items of your inventory and of the blocks linked to the node
  (a chest an Extract node takes from), and for a tag filter the tags of these items. `@mod` keeps the items of a
  mod, `#tag` the items of a tag.

### Changed

- The chemical nodes moved to the new *Mekanism* category, next to the fission reactor nodes.
- Item search: the best fit comes first (*coal* finds `#minecraft:coals` before `#c:dusts/coal`), and a tag is
  also found by the names of its items, in the language of the game.
- Going to a node (F, the properties panel, a problem) puts it in the middle of the canvas, not in its corner.
- The node buttons of a narrow properties panel go on several lines instead of off its edge, and the panel
  splitters stop at the widest the panels are drawn.

### Fixed

- Picking a block with a left click in creative mode no longer breaks it.

## [1.4.1] - 2026-12-14

### Fixed

- Arranging the nodes moves the frames along: every frame goes around its nodes again.
- The dots running along active links are no longer drawn over the nodes the links pass under.

## [1.4.0] - 2026-12-14

### Added

- Problems in the editor: nodes with an error are outlined in red, with a warning in orange, and a "!" says what
  is wrong (no block, block gone, too far, not loaded, protected, disabled node, never runs). The status bar counts
  them and goes to the next one on a click.
- Live activity: links that carried something in the last second glow and dots run along them; nodes show how
  much they move a second. Only recorded while somebody has the editor open, so idle controllers cost nothing.
- Frames: Ctrl+G puts nodes in a coloured, titled frame that moves them along, can be resized, renamed,
  recoloured and deleted. Frames are saved with the graph.

### Changed

- The editor no longer pauses a single player world, so the graph keeps running while you look at it.

## [1.3.0] - 2026-12-14

### Added

- Arrange button in the editor toolbar (Ctrl+Alt+L): lays the selected nodes, or the whole graph, out by their
  links. The flow goes from left to right in columns, few links cross, nodes stand level with what they are linked
  to, and separate groups and nodes without links get their own rows. It can be undone with Ctrl+Z.

## [1.2.0] - 2026-12-14

### Added

- Undo and redo in the editor: Ctrl+Z, Ctrl+Y (or Ctrl+Shift+Z) and toolbar buttons. Adding and deleting nodes,
  links, values, moves and pastes can be undone, up to 100 changes.

### Fixed

- Vanilla blocks with slots per side now work through any side of a Block Link. Extract from a furnace, blast
  furnace or smoker took the input or the fuel back out: it takes the result now. Insert puts what can be smelted
  into the input and fuel into the fuel slot (a log goes in as the side says), and refuses what the furnace cannot
  use. A brewing stand gets bottles, ingredients and blaze powder in their slots and gives only finished bottles;
  a composter is filled and gives its bone meal through any side.
- Extract from a Create basin took its ingredients too: it takes only the results now.

## [1.1.0] - 2026-12-13

### Added
- Refined Storage 2: RS Count, RS Extract, RS Insert and RS Craft nodes, like the ME ones (an id or a #tag, items and fluids)
- Create: Kinetics node (speed, stress, capacity, overstressed) and Set Speed for a Rotational Speed Controller or a Creative Motor
- Time & Weather node: time of day, day or night, day number, rain, thunder, moon phase
- Example graphs in the load menu: a furnace with auto fuel, sorting by tags, the Draconic reactor regulator; laid out by their real sizes
- Guide: Refined Storage, Create, Time & Weather and the examples; Thermal, Powah and other FE mods work through the existing nodes

### Fixed
- The client autotest no longer pauses when its window loses focus

## [1.0.0] - 2026-12-13

### Added
- Logistics Controller with a visual node editor (palette, properties panel, minimap, zoom, compact mode for small screens, 4K support)
- Nodes for items, fluids, energy and Mekanism chemicals, filters by name / ID / tag / item with data (NBT)
- Item search for filters and the ME nodes (autocraft too), the picture of the item next to the field; in ME nodes it lists what the network holds and can craft, and fluids
- Extract takes only what the linked Insert can deliver now: a full furnace leaves the items in the chest
- Properties panel: node card, settings and readings apart, links with their nodes, buffers as icons, Duplicate; palette: recent nodes, clear search, drag a node onto the canvas
- Wider dropdown lists: no option gets cut off
- Draconic reactor regulator, tested on a real reactor
- Logic and redstone nodes: Redstone, Sensor, Compare, Redstone Output, Tick with redstone modes
- Variables, buffers and reusable functions
- Block selection in the world with a highlighted side
- "Show in world": linked blocks and the controller's range light up for 10 seconds
- Owner permissions: links only reach blocks the controller's owner may use (claim mods are respected)
- Integrations: Mekanism, Applied Energistics 2, CC: Tweaked, Jade, JEI, GuideME
- Server limits for nodes, links, range, events and transfer amounts
- Copy and paste of nodes (Ctrl+C / Ctrl+V) between controllers, with every paste validated
- Saving graphs to files and loading them into any controller
- Shift + drag snaps nodes to the grid
- Redstone mode of the controller: a signal switches it off (default), runs only with a signal, or ignored
- Block Link nodes show the picture of the linked block
- Extract buffers hold 16 stacks, a whole `maxItemsPerOperation` per event; `minTickInterval` defaults to 5 ticks to load the server less
- Draconic Evolution: Energy Core and Move OP nodes (OP beyond the int limit of FE), Reactor and Reactor Control nodes
- Math node (+ − × ÷, min, max, remainder, abs, round); Int and Float pins link to each other
- In-game guide in English and Russian
