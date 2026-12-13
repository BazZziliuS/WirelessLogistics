# Changelog

All notable changes to this project will be documented in this file.
A release is published automatically when `mod_version` in `gradle.properties` is raised: its notes are the
section of that version below.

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
