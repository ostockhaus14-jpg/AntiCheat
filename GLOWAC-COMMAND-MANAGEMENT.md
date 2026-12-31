# GlowAC 1.7.0 - Command and per-check management

The existing `/anticheat alerts` handler is retained. The command executor and
tab completer are extended in `de.anticheat.AcCommand`.

## Commands

| Command | Permission | Purpose |
|---|---|---|
| `/anticheat alerts` | `anticheat.alerts` | Toggles personal staff alerts; existing behavior |
| `/anticheat checks` | `anticheat.admin` | Lists all 19 managed checks, state and max VL |
| `/anticheat toggle <check>` | `anticheat.admin` | Toggles a check and immediately saves `config.yml` |
| `/anticheat setvl <check> <amount>` | `anticheat.admin` | Sets a positive max-VL threshold and saves `config.yml` |
| `/anticheat info <player>` | `anticheat.admin` | Shows all managed VLs, ping, passive client brand and ModDetector signals |
| `/anticheat reset <player>` | `anticheat.admin` | Retained VL reset command |
| `/anticheat reload` | `anticheat.admin` | Reloads the main config and resets the VL-decay task |

The `anticheat.admin` permission inherits `anticheat.alerts`, because the
plugin command itself retains its existing `anticheat.alerts` permission
gate. Operators receive both nodes by default.

## Managed check identifiers

The managed checks are AutoTotem, StunSlam, Fly, Reach, KillAura, NoFall,
Speed, Scaffold, Velocity, Autoclicker, Spider, Jesus, FastPlace, Criticals,
Timer, InventoryMove, AimAssist, RoboticMovement and InputMacro.

RoboticMovement intentionally maps to the existing internal config and VL key
`macromovement`; both `RoboticMovement` and `macromovement` are accepted
by `toggle` and `setvl`.

## Per-check policy

Every registered check section under `checks:` includes:

- `enabled`: activate or suspend the check without a restart;
- `max-vl`: threshold used by the violation manager;
- `cancel-action`: whether a check may cancel its triggering event or apply
  its setback, where that check supports a cancellable action;
- `kick-on-max-vl`: whether reaching `max-vl` executes the configured
  `punishment.commands`.

The three higher-false-positive statistical checks AimAssist, RoboticMovement
and InputMacro default to `cancel-action: false` and
`kick-on-max-vl: false`. Their VL and staff alerts still operate. The flags
can be changed individually in the config. Checks that do not have a
cancellable Bukkit/Paper event remain detection-only even when cancellation is
enabled.

The global `punishment.enabled` and `settings.setback` values remain as
backwards-compatible defaults whenever a check does not define its own
per-check flag. The shipped config explicitly defines the new flags for every
active check.

## Runtime behavior

Check implementations read their enabled state and numeric thresholds from
the plugin config at event time (or on their existing tick task). Therefore
the toggle and max-VL commands take effect immediately; a plugin restart is
not required. Reload calls Bukkit's `reloadConfig()`, so file edits are
applied without re-registering listeners.

ModDetector output is sourced from the existing passive `ModDetectorManager`
scan cache. Brand/channel metadata is client-provided and may be absent or
spoofed; it is not proof by itself that a modification is installed.

## Existing server configuration upgrades

On AntiCheat startup and `/anticheat reload`, Bukkit's shipped config defaults
are merged into the existing `config.yml` and saved. Existing administrator
values are preserved; only missing keys such as the new per-check policy flags
are filled in. This prevents older installations from silently missing the
new settings.
