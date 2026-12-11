# How Smart Auto Miner works

## 1. Choosing the area
- Manual: two corners in the menu (or "Pos = block under me").
- Litematica: reads the placed schematic's bounding box. With Auto-detect ON it fills the area by itself
  when a placement appears. Auto-start ON also starts mining immediately (off by default).
- Minimum 3x3x3.

## 2. The plan (made before anything is mined)
The mod builds a list of "stand cells", one block apart:
1. Approach: from where you stand to the first tunnel (sideways first, then down).
2. The area is cut into rows 3 layers tall (top row first, so you always stand on unmined floor).
3. Each row is cut into lanes 3 wide. Each lane is one straight tunnel along the longer side of the area.
4. Snake order: lane 1 forward, shift sideways, lane 2 back, ... then drop down 3 layers and repeat reversed.
Tunnel ends are placed so the drill's 3x3 never leaves the area (except the approach).

## 3. One step (runs every tick)
For the next cell it decides:
1. Safety: pickaxe left <= your limit? -> stop. Pickaxe missing / died / lost position? -> stop.
2. Fluids: scans the 3x3 slab plus every block touching it. Lava/water found -> turns to it, places a
   filler block into it (cobblestone, dirt, netherrack, stone, etc., pulled from inventory) until none remain.
   No fillers / out of reach / setting off -> stops instead of risking it.
3. Breaking: looks at the CENTRE block of the next slab and mines it; the 3x3 pickaxe clears the slab.
   It waits one tick after turning so the server sees your rotation first.
4. Walking: when the cell is clear it walks in (jumps if it bumps something).
5. Descending: looks straight down, mines, drops 1 block, three times per row.

## 4. When things go wrong
- Block not breaking for N seconds (default 4): retry -> swap slot away/back to reset -> step back 2 cells -> stop.
- Ghost block (broken block reappears, or you can't walk into a cell that looks empty): places a block there so
  the server answers with the real state, then mines it again. 3 fails = step back; too many = stop.
- Bedrock/barrier in the way: stops.

## 5. What you see
- Red: whole area. Aqua: planned route (centre of every tunnel). Yellow: next 4 slabs. Green: slab being mined.
- The preview works before you press start (from where you stand) and updates when you move.
- These are particles, so they show only within ~40 blocks and need particles not set to Minimal.

## Limits
Only horizontal/down movement (no climbing), no pathfinding around caves, no inventory-full handling,
and servers with strict anti-cheat may flag the rotations/placements.

## Human-like input
- Turning is eased (a fraction of the remaining angle each tick, capped speed) instead of snapping.
- Breaking holds the real left-click key, and only while the crosshair is actually on the block; vanilla code does the swing.
- Randomness % (menu, 0-100) varies turn speed, adds slight hand jitter and a random reaction delay before each new block.
- It turns toward a block before walking, so it walks the way a player would.

## Not breaking? It waits, like a player would
It works out how long the block should take to break. If it takes much longer (server lag, glitch), it lets go
of left-click for a moment, clicks again, waits a bit longer if needed, then swaps hotbar slot away and back,
then steps back two cells, and only then stops.

## Menu
Right Shift opens/closes it (rebindable). Tabs along the top: Auto Miner and Motion Blur (Off/Low/Medium/High).
