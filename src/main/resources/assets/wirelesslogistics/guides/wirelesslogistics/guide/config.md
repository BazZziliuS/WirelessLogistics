---
navigation:
  title: Server settings
  parent: index.md
  position: 60
---

# Server settings

Server owners set the limits in `serverconfig/wirelesslogistics-server.toml` of the world, or in game in the
mod list (Mods → Wireless Logistics → Config). Players see the limits in the status bar of the editor.

| Setting | Default | |
| --- | --- | --- |
| maxNodes | 128 | Nodes per controller |
| maxLinks | 512 | Links per controller |
| maxGraphKiB | 2048 | Largest graph a player may upload |
| disabledNodes | none | Node types nobody can place, e.g. `extract_power` |
| maxEditDistance | 64 | How far a player may be from the controller |
| maxLinkDistance | 64 | How far linked blocks may be, 0 for no limit |
| permissionCheck | interact | What the owner must be allowed to do with a linked block: `interact` (open it), `break`, or `none` |
| minTickInterval | 5 | Fastest tick rate (ticks between events); one event moves up to maxItemsPerOperation |
| maxEventsPerTick | 1024 | Events per controller and game tick |
| maxEventDepth | 64 | Longest event chain, stops endless loops |
| maxItemsPerOperation | 1024 | Items per node and event |
| maxFluidPerOperation | 64000 | Fluid or chemical (mB) per node and event |
| maxEnergyPerOperation | 1000000 | FE per node and event |
| maxOpPerOperation | 1000000000 | Draconic OP per Move OP node and event |
