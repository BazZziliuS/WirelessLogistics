---
navigation:
  title: Transport nodes
  parent: index.md
  position: 30
---

# Transport nodes

Every transport node runs when an **event** arrives (from a Tick node or another node) and passes it on.

## Blocks

**Block Link** points at a block in the world: set its position and side, or press *Select* and click the block.

The **side** matters: many machines give each side its own slots. A furnace takes what goes in through the **top**
into its input, through a **side** into its fuel slot, and gives the result out through the **bottom**. 

The vanilla furnace, blast furnace, smoker, brewing stand and composter are sorted out for you, whatever side the
link points at: **Extract** takes only the result (finished bottles from a brewing stand, bone meal from a composter),
and **Insert** puts each item where it belongs: ores into the input, coal into the fuel, bottles, ingredients and
blaze powder into their slots. Items the furnace can neither smelt nor burn are refused. A log is both: through the
top it is smelted, through a side it is burnt. From a Create basin Extract takes the results and leaves the
ingredients. Machines of other mods follow their own side settings (Mekanism: set them with the Configurator).

## Items

* **Extract** takes up to *rate* items from every slot of the linked blocks. Link its *filter out* to a **Filter** to choose the items.
  Into an **Insert** it takes only what that Insert's targets accept right now: when the furnace is full the items
  stay in the chest.
* **Insert** puts its buffer into the linked blocks. With a **limit** above 0 it keeps the target at that many items.
* **Filter** matches the item name or id (regular expressions) or an item tag like `c:ingots`, as a whitelist or a blacklist.
  The search button next to its pattern lists every item (or, matching tags, every tag): pick one instead of typing.
  **Item with data (NBT)** matches an item with its data, written like in `/give`:
  `minecraft:diamond_sword[minecraft:custom_name='"Excalibur"']`. Only the data listed has to match. The search
  writes the items of your inventory out with their data. The field shows the item's picture.

  The search lists first what is at hand: the items of your inventory and of the blocks linked to the filter's
  chain (the chest an Extract node takes from, for example), then everything else. Matching tags, it lists the tags
  of these items first. Type a piece of the name (in the language of the game) or of the id; a tag is also found by
  the names of its items, so *coal* finds `#minecraft:coals`. `@mekanism` keeps the items of a mod, `#c:ingots` the
  items of a tag, and words combine: `@minecraft #logs birch`.

![Item search](item_search.png)
* **Buffer** stores items and energy between an extract and an insert.

## Fluids

**Extract Fluid** and **Insert Fluid** work like their item versions, in mB. Insert Fluid has a 16 000 mB tank.
A **Filter** on *filter out* of Extract Fluid picks fluids by name, id (`minecraft:water`) or fluid tag
(`#c:water`); its search lists fluids then.

## Energy

**Extract Power** and **Insert Power** move FE between blocks.
