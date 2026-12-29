---
navigation:
  title: The editor
  parent: index.md
  position: 20
---

# The editor

The editor looks like an IDE: the **node palette** on the left, the **canvas** in the middle, the **properties**
of the selected node on the right, the toolbar on top and a status bar at the bottom.

## Building a graph

* **Right click** or **Space** on the canvas opens the *add node* menu. Type to search.
* In the **palette** click a node to add it to the middle of the canvas, or **drag** it to the spot you want.
* Drag from a pin to another pin to link them. Drag a link into **empty space** to create a node that is already connected.
* Pins show what they carry: triangles are events, squares blocks and storages, circles values. Hollow pins are not connected yet.
* Hover a pin to see its type, value and connections.
* Value changes are saved when you release the field.
* The **eye** button in the toolbar closes the editor and lights up the linked blocks and the range in the world, see [the controller](controller.md).

## Shortcuts

| Key | Action |
| --- | --- |
| Space, Ctrl+N | Add node |
| Del, Backspace | Delete the selection |
| Ctrl+G | Put the selection (or the whole graph) in a frame |
| Ctrl+Alt+L | Arrange the nodes by their links: the selection, or the whole graph |
| Ctrl+Z / Ctrl+Y (Ctrl+Shift+Z) | Undo / redo: adding, deleting, links, values, moves, pastes |
| Ctrl+C / Ctrl+V | Copy the selection (the whole graph if nothing is selected) / paste it |
| Shift + drag a node | Snap it to the grid |
| F | Go to the selected node |
| Ctrl+click | Add a node to the selection, or take it out |
| Drag from a pin of a selected node | Link the same pin of every selected node |
| Ctrl+F | Find in the graph: names, blocks, coordinates, values, notes |
| M | Switch the selected nodes off / on |
| Home | Reset the view |
| Mouse wheel, Ctrl + / Ctrl - | Zoom |
| Ctrl+0 | Zoom to 100% |
| Middle mouse button | Pan |
| Alt+1 / Alt+2 | Node palette / properties |
| Ctrl+Shift+F12 | Hide all panels |

## Problems, activity and frames

While the editor is open the controller reports once a second what its graph does:

- **Problems**: a node outlined in red has an error, in orange a warning. The "!" on the node says what is wrong:
  a Block Link without a block or whose block is gone, a block too far, not loaded or protected, a node that
  never gets an event. The status bar counts them, a click on it goes to the next one.
- **Activity**: links that carried something in the last second glow and dots run along them, from the output to
  the input. Above a node that moves things you see how much a second (items, mB or FE).
- **Frames**: Ctrl+G or the toolbar button puts the selected nodes in a coloured frame with a title. Drag the
  title to move the frame with its nodes, the corner to resize it; right click or double click to rename it,
  recolour or delete it.

Nothing of this costs the server anything while nobody has the editor open.

## Working with the graph

- **Live values**: the mouse over a value output (or a linked input) shows what it holds on the server right now,
  the properties panel shows the readings of the selected node live and, under *Last minute*, what it moved each
  second.
- **Pause and step**: the pause button stops the Tick nodes of the graph, the step button next to it fires each
  of them once. Watch a filter decide item by item. Pausing is no change of the graph: Ctrl+Z leaves it alone.
- **Switch off** (M, right click menu or the properties panel): the node stays with its links and settings but does
  nothing. Events go on through it, a switched off filter lets everything through, a switched off Tick does not
  fire. It is drawn grey.
- **Notes**: the properties panel of a node has a note field. A node with a note has a yellow sheet on its corner,
  the note shows when the mouse is over the node.
- **Find** (Ctrl+F or the magnifier): every word must match a node's name, the block it links, its coordinates,
  a value (`minecraft:coal` in a filter) or its note. The matches drop down under the field: a click, or the arrows and Enter, go to the node.
- **Several nodes at once**: select nodes of one type and their settings in the properties panel change all of
  them. *Align* lines the selection up by an edge or its centre, or spreads it evenly.
- **Templates**: *Save as template* (right click menu or properties panel) keeps the nodes, with their links between
  them, under *My templates* in the palette. Click to add, drag to drop it somewhere, right click to delete. They
  are files in `config/wirelesslogistics/templates`.
- **Picking several blocks**: when you pick the block of a Block Link, **Shift + left click** collects more blocks
  and **Ctrl + left click** two corners collects every block with contents between them: each one gets its own
  Block Link. The toolbar's marker button, or **Ctrl + right click** on the controller without opening the
  editor, picks blocks this way from the start: every click adds or removes a block, a click into the air or on
  the controller adds the Block Links.

## Graph analysis

The wand button of the toolbar looks at the graph for what can be done with less work for the server or fewer
nodes, and shows the work a second (events and block accesses) now and after the changes you tick:

* **Fewer, bigger transfers**: a Tick that fires often moving a few items each time fires less often with higher
  rates, the same items a second in stacks. Nothing waits longer than a second.
* **One chain instead of several**: chains Tick → Extract → Insert that only differ by the block they take from
  become one Extract taking from all these blocks.
* **Duplicates**: Block Links on the same block and side, Tick nodes with the same settings: one stays.
* **Nodes that do nothing**: no links, a Tick that fires nothing, an Extract or Insert without its buffer.
* **Too fast**: a Tick below the server's minimum, logic polled many times a second.
* **Tidy up**: arrange the nodes and frame the separate parts of the graph, named after their blocks.

Changes marked with a warning move items at other moments: look at them before you apply them. Everything you
apply is one change, Ctrl+Z takes it back.

## Copy, save and load

**Ctrl+C** copies the selected nodes with their settings and the links between them, or the whole graph when
nothing is selected. **Ctrl+V** pastes them at the mouse, in this controller or any other one. The clipboard is
plain text, so you can also send a graph to a friend.

The **save** button stores the whole graph in a file (`config/wirelesslogistics/graphs`), the **load** button
lists the saved graphs: *Add* puts one next to the current graph, *Replace* swaps the current graph for it.
Under *Examples* it offers ready-made graphs: a furnace with auto fuel (ores in through the top, coal kept at 16
through a side, the results out through the bottom), sorting by tags (ingots, gems and the rest each into their
own chest) and, with Draconic Evolution, the reactor regulator of the Logic page. Their Block Links point
nowhere: press **Select** in each and click your block.

Whatever is pasted or loaded is checked first: unknown or disabled nodes, broken data, links to pins that do
not exist or over the server limits refuse the whole paste and nothing changes. Pasted nodes never bring items,
fluids or energy along, their buffers start empty.

## Small screens

If the window is narrow, the panels float over the canvas instead of taking room. Open them from the toolbar
or with Alt+1 / Alt+2; a click on the canvas closes them. The UI size follows your screen; you can set it in
the client config (Mods → Wireless Logistics → Config).
