# GlowAC 1.5.0 - Additional behavioral checks

All checks use `ViolationManager.flag(...)`, so VL decay, alerts, the
configured per-check max-VL threshold, and the configured punishment command
remain centralized.

## AutoClicker
Tracks main-arm swing events in a rolling one-second window and measures click
interval variance. An attack is cancelled only after the configured CPS or
regularity evidence buffer is met. Swing-rate evidence alone does not kick.

## Spider
Requires sustained upward movement while adjacent to a solid wall. A single
jump is below the default accumulated ascent threshold. Climbables, Jump Boost,
Levitation, vehicles, flight, liquids, slime blocks, recent velocity, high
ping, and low TPS suspend the check.

## Jesus / WaterWalk
Requires repeated horizontal movement at the surface height of a water/lava
block with almost no vertical change. Depth Strider, Frost Walker, Dolphin's
Grace, boats, lily pads, flight, velocity, high ping and low TPS are exempted.
The setback nudges the player below the liquid surface.

## FastPlace
Tracks consecutive BlockPlaceEvent intervals. Multi-block place events are
excluded. Default threshold is 45 ms across five consecutive fast intervals;
Creative and unstable network/server samples are ignored.

## Criticals
Looks for repeated small upward micro-hop samples immediately associated with
very short airborne critical-hit windows, without a recorded genuine jump.
This is a heuristic, not access to the server's internal critical multiplier;
confirmed suspicious attack events are cancelled after a buffer.

## Timer
Uses a token bucket over server-observed positional PlayerMoveEvents. This is
not raw packet inspection and cannot prove that the client sent extra movement
packets. Bursts are tolerated through the configurable allowance pool; repeated
token debt adds VL and may roll the move back.

## InventoryMove
Tracks non-player inventory open/close state and waits two ticks before
enforcing. Repeated position or view changes while the container remains open
add VL; the configured response cancels movement and closes the inventory.

## Important limits
These checks are conservative heuristics and must be tested on a staging server
with normal users, higher ping, supported clients, vehicles, potions, liquids,
slabs/stairs and server-load variation before enabling automatic punishments.
The Timer check is based on Bukkit movement events rather than raw packets.
The current repository branch does not contain a separate Anti-BlockESP source
class, so this batch does not modify or validate that feature.
