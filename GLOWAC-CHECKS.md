# GlowAC 1.4.0 - Behavioral checks

All checks use the existing `ViolationManager`, preserving VL decay, alerts,
per-check max-VL thresholds and configured punishment commands.

## Reach
Uses Paper's pre-attack event and distance to the nearest point of the target
bounding box. Survival defaults to 3.0 blocks and Creative to 5.0 blocks,
then applies a small hitbox/tolerance buffer. Samples are suspended during
high reported ping or low TPS; Paper's ping value is not a true RTT estimate.

## KillAura heuristics
- MultiAura: counts distinct targets hit within the configured short window.
- WallHit: requires repeated attacks where sampled rays to the target hitbox
  are all blocked before the hitbox.
- Rotation Snap: repeated large rotation changes immediately around attacks.
- NoSwing: repeated attacks without a matching animation event.

WallHit and MultiAura may cancel attacks after their buffers. Rotation and
NoSwing are VL/alert-only because a single snap or missing animation event is
not proof of cheating.

## NoFall
Reconstructs downward travel using server-observed movement and checks whether
a normal fall-damage event occurred after a non-exempt landing. If configured,
it applies missing fall damage after a short grace period.

Bukkit/Paper does not expose the client's movement-packet `onGround` bit via
the standard PlayerMoveEvent. Therefore this check cannot prove that a client
sent a false onGround flag; it detects a server-observed landing with missing
fall damage instead.

## Speed
Samples horizontal displacement once per server tick. It uses the movement
attribute with a generous envelope, ignores common special surfaces and
external velocity, and requires consecutive outliers before a setback.
Tune with real player telemetry before tightening thresholds.

## Scaffold
Only checks placements close to the player's feet. Ray/face mismatch and very
short repeated sprint-placement intervals build a buffer; a single fast
placement is never sufficient to cancel a block.

## Velocity
Tracks Paper's server knockback event and the resulting velocity update, then
measures projected movement over four ticks. Directional input, nearby block
obstruction, liquids and special blocks suppress the sample. This heuristic
never cancels movement and should be treated as an alert/VL signal.

## Config and permissions

All six checks can be disabled or tuned under `checks.<name>` in
`config.yml`. Team alerts use `glowac.report.<check>`; wildcard
`glowac.report.*` includes the new permissions.
