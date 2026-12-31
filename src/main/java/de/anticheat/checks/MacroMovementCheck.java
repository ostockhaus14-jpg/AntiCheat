package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerVelocityEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Low-confidence movement-automation heuristic.
 *
 * Straight walking, exact cardinal yaw, and sharp turns are common legitimate
 * behavior and are never sufficient on their own. This check requires repeated
 * identical movement/action windows with closely matching event timing, then
 * combines that evidence with repeated grid-like turns or yaw locking.
 *
 * It reports by default; movement cancellation can be enabled per check.
 */
public final class MacroMovementCheck extends CheckBase {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final long ACTION_LINK_NANOS = 500_000_000L;
    private static final long TURN_HISTORY_NANOS = 10_000_000_000L;

    private final Map<UUID, MovementState> states = new ConcurrentHashMap<>();

    public MacroMovementCheck(AntiCheatPlugin plugin) {
        super(plugin, "macromovement");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();

        if (to == null || !from.getWorld().equals(to.getWorld())) {
            reset(player);
            return;
        }

        if (!enabled(player) || player.getAllowFlight() || player.isFlying()
                || player.isGliding() || player.isInsideVehicle()
                || player.isDead() || networkUnstable(player)) {
            reset(player);
            return;
        }

        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double horizontalSquared = dx * dx + dz * dz;

        // Standing still / AFK samples are intentionally excluded.
        if (horizontalSquared < 0.0025) {
            return;
        }

        MovementState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new MovementState());
        int currentTick = player.getTicksLived();
        if (currentTick == state.lastMovementTick) {
            return; // Keep one active movement sample per server tick.
        }
        state.lastMovementTick = currentTick;
        long now = System.nanoTime();

        double directionRadians = Math.atan2(dz, dx);
        double directionDegrees = normalizeDegrees(Math.toDegrees(directionRadians));
        int directionBin = ((int) Math.round(directionDegrees / 45.0)) & 7;

        if (Double.isFinite(state.lastDirectionDegrees)) {
            double turn = Math.abs(wrappedDegrees(directionDegrees - state.lastDirectionDegrees));
            double tolerance = plugin.num(checkName, "turn-angle-tolerance-degrees", 1.0);
            if (Math.abs(turn - 45.0) <= tolerance || Math.abs(turn - 90.0) <= tolerance) {
                state.snapTurns.addLast(now);
            }
        }
        state.lastDirectionDegrees = directionDegrees;
        prune(state.snapTurns, now, TURN_HISTORY_NANOS);

        double yaw = normalizeDegrees(to.getYaw());
        double nearestGridYaw = Math.round(yaw / 45.0) * 45.0;
        double yawError = Math.abs(wrappedDegrees(yaw - nearestGridYaw));
        boolean gridLocked = yawError <= plugin.num(checkName, "grid-yaw-tolerance-degrees", 0.03);

        double horizontalDistance = Math.sqrt(horizontalSquared);
        int distanceBucket = Math.min(31, (int) Math.round(horizontalDistance
                / Math.max(0.01, plugin.num(checkName, "distance-quantum", 0.05))));
        double dy = to.getY() - from.getY();
        int verticalBucket = dy > 0.08 ? 1 : (dy < -0.08 ? 2 : 0);
        int action = now - state.lastActionNanos <= ACTION_LINK_NANOS ? state.pendingAction : 0;

        int signature = directionBin
                | (distanceBucket << 3)
                | (verticalBucket << 8)
                | (player.isOnGround() ? 1 << 10 : 0)
                | (gridLocked ? 1 << 11 : 0)
                | (action << 12);

        state.samples.addLast(new MovementSample(now, signature));
        state.totalSamples++;
        state.gridSamples.addLast(gridLocked);
        state.pendingAction = 0;

        int loopSize = Math.max(12, Math.min(40,
                (int) plugin.num(checkName, "loop-window-samples", 20)));
        int historyLimit = loopSize * 3;
        while (state.samples.size() > historyLimit) {
            state.samples.removeFirst();
        }
        while (state.gridSamples.size() > loopSize * 2) {
            state.gridSamples.removeFirst();
        }

        if (state.totalSamples % loopSize != 0 || state.samples.size() < loopSize * 2) {
            return;
        }

        boolean repeated = sameTimedLoop(state.samples, loopSize,
                plugin.num(checkName, "maximum-loop-interval-difference-ms", 5.0) * NANOS_PER_MILLI);

        state.repeatedLoops = repeated
                ? Math.min(10, state.repeatedLoops + 1)
                : Math.max(0, state.repeatedLoops - 1);

        double gridRatio = gridRatio(state.gridSamples);
        int requiredRepeats = Math.max(2, (int) plugin.num(checkName, "repeated-loop-buffer", 2));
        int requiredTurns = Math.max(2, (int) plugin.num(checkName, "snap-turn-buffer", 2));
        boolean repeatedTurns = state.snapTurns.size() >= requiredTurns;
        boolean persistentGridLock = state.gridSamples.size() >= loopSize
                && gridRatio >= plugin.num(checkName, "minimum-grid-lock-ratio", 0.95);

        long cooldown = (long) plugin.num(checkName, "flag-cooldown-ms", 5000.0)
                * NANOS_PER_MILLI;
        if (state.repeatedLoops >= requiredRepeats
                && (repeatedTurns || persistentGridLock)
                && now - state.lastFlagNanos >= cooldown) {
            state.lastFlagNanos = now;
            state.repeatedLoops = 0;
            if (flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "repeating movement loop grid-ratio=%.3f snap-turns=%d samples-per-loop=%d",
                    gridRatio, state.snapTurns.size(), loopSize))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        markAction(event.getPlayer(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        markAction(event.getPlayer(), 2);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        markAction(event.getPlayer(), 3);
    }

    private void markAction(Player player, int action) {
        if (!enabled(player)) {
            return;
        }
        MovementState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new MovementState());
        state.pendingAction = action;
        state.lastActionNanos = System.nanoTime();
    }

    private static boolean sameTimedLoop(Deque<MovementSample> history, int loopSize,
                                         double maximumIntervalDifferenceNanos) {
        List<MovementSample> values = new ArrayList<>(history);
        int size = values.size();
        int firstStart = size - loopSize * 2;
        int secondStart = size - loopSize;

        for (int i = 0; i < loopSize; i++) {
            if (values.get(firstStart + i).signature != values.get(secondStart + i).signature) {
                return false;
            }
            if (i > 0) {
                long firstInterval = values.get(firstStart + i).timeNanos
                        - values.get(firstStart + i - 1).timeNanos;
                long secondInterval = values.get(secondStart + i).timeNanos
                        - values.get(secondStart + i - 1).timeNanos;
                if (Math.abs(firstInterval - secondInterval) > maximumIntervalDifferenceNanos) {
                    return false;
                }
            }
        }
        return true;
    }

    private static double gridRatio(Deque<Boolean> samples) {
        if (samples.isEmpty()) {
            return 0.0;
        }
        int locked = 0;
        for (boolean sample : samples) {
            if (sample) {
                locked++;
            }
        }
        return (double) locked / samples.size();
    }

    private static double normalizeDegrees(double degrees) {
        double normalized = degrees % 360.0;
        return normalized < 0.0 ? normalized + 360.0 : normalized;
    }

    private static double wrappedDegrees(double degrees) {
        double wrapped = degrees % 360.0;
        if (wrapped >= 180.0) wrapped -= 360.0;
        if (wrapped < -180.0) wrapped += 360.0;
        return wrapped;
    }

    private static void prune(Deque<Long> times, long now, long window) {
        while (!times.isEmpty() && now - times.peekFirst() > window) {
            times.removeFirst();
        }
    }

    private void reset(Player player) {
        states.remove(player.getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        reset(event.getPlayer());
    }

    private record MovementSample(long timeNanos, int signature) {
    }

    private static final class MovementState {
        private final Deque<MovementSample> samples = new ArrayDeque<>();
        private final Deque<Boolean> gridSamples = new ArrayDeque<>();
        private final Deque<Long> snapTurns = new ArrayDeque<>();
        private double lastDirectionDegrees = Double.NaN;
        private long lastActionNanos;
        private long lastFlagNanos;
        private long totalSamples;
        private int pendingAction;
        private int repeatedLoops;
        private int lastMovementTick = Integer.MIN_VALUE;
    }
}
