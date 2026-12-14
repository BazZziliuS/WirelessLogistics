---
navigation:
  title: Logic nodes
  parent: index.md
  position: 40
---

# Logic nodes

* **Sensor** measures the linked block on every event: items, fluid (mB), energy or the redstone signal it receives. The result is its *value* output.
* **Compare** compares *a* with *b* (`>`, `≥`, `<`, `≤`, `=`, `≠`) and sends the event on through *true* or *false*.
* **Math** calculates with *a* and *b* when its event comes: `+ − × ÷`, min, max, remainder, `|a|`, round. Int
  and Float pins both link to it, and its result to any number input (rates, limits). The result stays until the
  next event: link *a* to the node's own result and `a + 10` grows on every event.
* **Redstone** reads the signal at a position.
* **Redstone Output** makes the controller emit a signal (0-15).
* **Notify** tells the controller's owner something, also with the editor closed: in the chat, above the hotbar
  or as a title. By default only when *condition* becomes true (the chest is full, the reactor takes damage),
  *every event* sends it on each event; at most once a second either way. `{value}` in the text is replaced by
  *value*: Sensor → Compare (*value* ≥ 1700) → *result* into *condition*, *value* into *value*.
* **Time & Weather** (World) reads the controller's dimension on every event: the time of day in ticks (0 sunrise,
  6000 noon, 12000 sunset, 18000 midnight), *is day*, the day number, *rain*, *thunder* and the moon phase (0 full
  moon .. 7). Link *time* to Compare to work only at night: Compare (*time* ≥ 13000).

The **load** button of the editor has ready-made graphs under *Examples*: a furnace with auto fuel, sorting by
tags, and the reactor regulator below (with Draconic Evolution). Link their Block Links to your blocks.

## Example: keep a furnace stocked

Tick → Sensor (the furnace, items) → Compare (*value* < 32) → *true* → Extract → Insert.

## Example: a Draconic reactor regulator

A Draconic reactor gets hotter the more of its energy you take, and generates more the more fuel it has burned.
This graph (Tick every 5 ticks) holds it just under 8000 °C and lets the output grow with it:

![Reactor regulator](reactor_regulator.png)

* **Field**: Reactor → Math (`drain × 10`) → Move OP (creative/energy source → injector) with *rate* = result.
  The field drains that much per tick; per event of 5 ticks, at a 50 % field, that is `drain × 5 ÷ (1 - 0.5)`.
* **Output**: Math G (`generation × 5`), Math E (`8000 - temperature`), Math S (`E × 100`), Math (`G + S`), Math
  (`max(…, 0)`) → Move OP (stabilizer → energy core) with *rate* = result. While the reactor is cooler than
  8000 °C it gives a little more than it makes and warms up; at the target it gives what it makes. As the fuel
  burns the reactor generates more and the output follows: it speeds up on its own.
* **Safety**: Reactor → Compare (*field* < 20) → *true* → Reactor Control (*Shut down*).

Tested on a real reactor: it settles at about 7600 °C with a 55 % field. Link the injector by its **back** face (the
side away from the core): it takes energy only there.

The **Variable** node holds a constant you can link to many inputs; **Function** and **Call** let you reuse a part of a graph.
