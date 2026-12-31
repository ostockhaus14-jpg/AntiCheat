# GlowAC 1.6.0 - Heuristic and macro checks

This release adds three conservative, server-side heuristics. All findings flow
through `ViolationManager.flag(...)`, so the existing VL, alert cooldown,
staff permissions, decay, configured max-VL and punishment command system are
reused.

## AimAssist

The check samples yaw/pitch changes during a recent combat window and tracks
the last attacked living entity. Its two evidence paths are:

- repeated low-variance rotation deltas while the target is moving and the
  player's view remains close to that target;
- repeated large yaw changes immediately before an attack, where the view
  moves from a substantial angular error to a very small error on the same
  tracked target.

This is alert/VL-only. It does not cancel attacks. A fast flick, a single
35-degree turn, or a skilled player's consistent tracking is not sufficient.

### Mouse GCD limitation

The Bukkit/Paper event API does not expose raw mouse counts, the client's
sensitivity value, or the pre-processed input stream. Server-observed float
yaw/pitch deltas are not enough to reliably reconstruct the client's exact
sensitivity GCD. For that reason GlowAC does not claim to detect a sensitivity
bypass from GCD violations or sub-0.001-degree values.

## MacroMovement / pathfinding-like movement

The check only samples active horizontal movement (at least 0.05 blocks per
event); stationary and AFK samples are ignored. It encodes coarse movement,
vertical state, yaw-grid proximity and recent break/place/sneak actions into
a bounded rolling window. It requires multiple identical windows with
closely matching event intervals, then corroborates the pattern with repeated
45/90-degree turns or sustained grid-aligned yaw.

A straight path, exact 0/45/90-degree yaw, or one sharp turn never produces a
flag alone. The result is a pattern heuristic, not proof that Baritone or
another pathfinding mod is present.

## InputMacro

Slot changes, sneak toggles and block breaks are measured as three independent
action streams. For rolling intervals GlowAC calculates mean, sample count,
standard deviation, coefficient of variation and excess kurtosis. Multiple
stable windows are required before one low-weight VL event is added.

The default 3 ms standard-deviation threshold is a configurable statistical
signal, not proof of an external macro. The server timestamps event handling;
network scheduling, server tick timing, client version and plugin load can all
affect the observed interval. The default `cancel-actions: false` keeps this
check alert/VL-only. Enabling cancellation should be considered only after
staging tests.

## Configuration and rollout

All thresholds live under `checks.aimassist`, `checks.macromovement` and
`checks.inputmacro` in `config.yml`. Each check supports the standard
`enabled`, `max-vl`, `max-ping-ms` and `min-tps` controls inherited from
the shared check base.

Keep automatic punishment disabled, or set high per-check max-VL thresholds,
while collecting observations on a staging server. Test regular mouse tracking,
high-sensitivity play, different client versions, high ping, low TPS, mining,
farming, sneaking, inventory use, knockback, vehicles and common movement
patterns. These heuristics have not been validated against a live player
population in this repository.
