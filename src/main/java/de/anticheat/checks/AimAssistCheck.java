package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conservative combat-rotation heuristic.
 *
 * The Bukkit/Paper event API does not expose raw mouse input or the client's
 * sensitivity setting. Consequently this check deliberately does not attempt
 * to infer a mouse GCD. It only records repeated, unusually uniform tracking
 * while a recently attacked living target is moving, plus repeated large
 * turns that finish very close to the attacked target.
 *
 * Findings add VL and staff alerts. Action cancellation is controlled by the
 * per-check cancel-action option and is disabled by default.
 */
public final class AimAssistCheck extends CheckBase {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final long SNAP_HISTORY_NANOS = 15_000_000_000L;

    private final Map<UUID, AimState> states = new ConcurrentHashMap<>();

    public AimAssistCheck(AntiCheatPlugin plugin) {
        super(plugin, "aimassist");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!event.willAttack() || !enabled(player) || networkUnstable(player)
                || !(event.getAttacked() instanceof LivingEntity target) || target == player) {
            return;
        }

        AimState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new AimState());
        long now = System.nanoTime();
        state.target = target;
        state.lastCombatNanos = now;

        prune(state.snapTimes, now, SNAP_HISTORY_NANOS);
        double error = angleToTarget(player.getEyeLocation(), target);
        double maxSnapError = plugin.num(checkName, "snap-max-error-degrees", 0.75);
        double snapYaw = plugin.num(checkName, "snap-min-yaw-degrees", 35.0);
        long snapWindow = (long) plugin.num(checkName, "snap-window-ms", 100.0) * NANOS_PER_MILLI;

        if (now - state.lastRotationNanos <= snapWindow
                && target.getUniqueId().equals(state.lastRotationTargetId)
                && Math.abs(state.lastYawDelta) >= snapYaw
                && state.preRotationError >= plugin.num(checkName, "snap-min-before-error-degrees", 10.0)
                && error <= maxSnapError) {
            state.snapTimes.addLast(now);
        }

        int snapBuffer = Math.max(2, (int) plugin.num(checkName, "snap-buffer", 4));
        if (state.snapTimes.size() >= snapBuffer
                && now - state.lastSnapFlagNanos
                >= (long) plugin.num(checkName, "flag-cooldown-ms", 2500.0) * NANOS_PER_MILLI) {
            state.lastSnapFlagNanos = now;
            state.snapTimes.clear();
            if (flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "repeated attack snap yaw-delta=%.2f target-error=%.3f",
                    state.lastYawDelta, error))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)
                || !(event.getEntity() instanceof LivingEntity target)
                || !enabled(player)) {
            return;
        }

        AimState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new AimState());
        state.target = target;
        state.lastCombatNanos = System.nanoTime();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRotation(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !event.hasChangedOrientation()) {
            return;
        }

        AimState state = states.get(player.getUniqueId());
        if (state == null || !enabled(player) || networkUnstable(player)) {
            if (state != null) {
                state.linearStreak = Math.max(0, state.linearStreak - 2);
                state.rotations.clear();
            }
            return;
        }

        int currentTick = player.getTicksLived();
        if (currentTick == state.lastRotationTick) {
            return; // Count at most one rotation sample per server tick.
        }
        state.lastRotationTick = currentTick;

        long now = System.nanoTime();
        long combatWindow = (long) plugin.num(checkName, "combat-window-ms", 1200.0)
                * NANOS_PER_MILLI;
        LivingEntity target = state.target;
        if (target == null || !target.isValid() || target.isDead()
                || now - state.lastCombatNanos > combatWindow
                || !target.getWorld().equals(player.getWorld())) {
            state.target = null;
            state.linearStreak = Math.max(0, state.linearStreak - 2);
            state.rotations.clear();
            return;
        }

        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        boolean playerMoving = dx * dx + dz * dz > 0.0025;
        boolean recentlyAttacked = now - state.lastCombatNanos
                <= (long) plugin.num(checkName, "active-attack-window-ms", 500.0) * NANOS_PER_MILLI;
        if (!playerMoving && !recentlyAttacked) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            return;
        }

        double targetMotion = target.getVelocity().clone().setY(0.0).length();
        double requiredTargetMotion = plugin.num(checkName, "target-min-horizontal-motion", 0.015);
        double beforeError = angleToTarget(from, target);
        double afterError = angleToTarget(to, target);
        float yawDelta = wrappedYawDelta(from.getYaw(), to.getYaw());
        float pitchDelta = to.getPitch() - from.getPitch();

        state.lastYawDelta = yawDelta;
        state.lastPitchDelta = pitchDelta;
        state.preRotationError = beforeError;
        state.lastRotationTargetId = target.getUniqueId();
        state.lastRotationNanos = now;

        if (targetMotion < requiredTargetMotion) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            state.rotations.clear();
            return;
        }

        double maxLockError = plugin.num(checkName, "maximum-lock-error-degrees", 5.0);
        double minRotation = plugin.num(checkName, "minimum-yaw-delta-degrees", 0.03);
        boolean tracking = afterError <= maxLockError && Math.abs(yawDelta) >= minRotation;

        if (!tracking) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            state.rotations.clear();
            return;
        }

        int sampleWindow = Math.max(10, (int) plugin.num(checkName, "linear-window-samples", 12));
        state.rotations.addLast(new RotationSample(yawDelta, pitchDelta));
        while (state.rotations.size() > sampleWindow) {
            state.rotations.removeFirst();
        }

        if (state.rotations.size() < sampleWindow) {
            return;
        }

        double yawStdDev = standardDeviationYaw(state.rotations);
        double pitchStdDev = standardDeviationPitch(state.rotations);
        boolean uniformTracking = yawStdDev <= plugin.num(checkName, "maximum-yaw-stddev-degrees", 0.025)
                && pitchStdDev <= plugin.num(checkName, "maximum-pitch-stddev-degrees", 0.035);

        state.linearStreak = uniformTracking
                ? Math.min(100, state.linearStreak + 1)
                : Math.max(0, state.linearStreak - 2);

        int requiredStreak = Math.max(15, (int) plugin.num(checkName, "linear-buffer", 16));
        long cooldown = (long) plugin.num(checkName, "flag-cooldown-ms", 2500.0)
                * NANOS_PER_MILLI;
        if (state.linearStreak >= requiredStreak && now - state.lastLinearFlagNanos >= cooldown) {
            state.lastLinearFlagNanos = now;
            state.linearStreak = 0;
            if (flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "uniform target tracking samples=%d yaw-stddev=%.5f pitch-stddev=%.5f error=%.3f",
                    sampleWindow, yawStdDev, pitchStdDev, afterError))) {
                event.setCancelled(true);
            }
        }
    }

    private static double angleToTarget(Location eye, LivingEntity target) {
        BoundingBox box = target.getBoundingBox();
        Vector center = new Vector(
                (box.getMinX() + box.getMaxX()) * 0.5,
                (box.getMinY() + box.getMaxY()) * 0.5,
                (box.getMinZ() + box.getMaxZ()) * 0.5);
        Vector toward = center.subtract(eye.toVector());
        if (toward.lengthSquared() < 1.0E-8) {
            return 0.0;
        }
        return Math.toDegrees(eye.getDirection().angle(toward.normalize()));
    }

    private static double standardDeviationYaw(Deque<RotationSample> samples) {
        return standardDeviation(samples, true);
    }

    private static double standardDeviationPitch(Deque<RotationSample> samples) {
        return standardDeviation(samples, false);
    }

    private static double standardDeviation(Deque<RotationSample> samples, boolean yaw) {
        if (samples.size() < 2) {
            return Double.POSITIVE_INFINITY;
        }

        double mean = 0.0;
        int count = 0;
        for (RotationSample sample : samples) {
            double value = yaw ? sample.yawDelta : sample.pitchDelta;
            mean += value;
            count++;
        }
        mean /= count;

        double sum = 0.0;
        for (RotationSample sample : samples) {
            double value = yaw ? sample.yawDelta : sample.pitchDelta;
            double difference = value - mean;
            sum += difference * difference;
        }
        return Math.sqrt(sum / (count - 1));
    }

    private static void prune(Deque<Long> times, long now, long window) {
        while (!times.isEmpty() && now - times.peekFirst() > window) {
            times.removeFirst();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private record RotationSample(float yawDelta, float pitchDelta) {
    }

    private static final class AimState {
        private final Deque<RotationSample> rotations = new ArrayDeque<>();
        private final Deque<Long> snapTimes = new ArrayDeque<>();
        private LivingEntity target;
        private UUID lastRotationTargetId;
        private long lastCombatNanos;
        private long lastRotationNanos;
        private long lastLinearFlagNanos;
        private long lastSnapFlagNanos;
        private float lastYawDelta;
        private float lastPitchDelta;
        private double preRotationError;
        private int linearStreak;
        private int lastRotationTick = Integer.MIN_VALUE;
    }
}
