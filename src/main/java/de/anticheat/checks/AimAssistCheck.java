package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PacketTelemetry;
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
 * Combat rotation heuristic using PacketEvents rotations timestamped by server ticks.
 * Bukkit/Paper and PacketEvents do not reveal the client's configured sensitivity,
 * so the estimated rotation GCD is evidence only and is never treated as proof alone.
 */
public final class AimAssistCheck extends CheckBase {
    private static final long SNAP_HISTORY_TICKS = 300L;
    private final Map<UUID, AimState> states = new ConcurrentHashMap<>();

    public AimAssistCheck(AntiCheatPlugin plugin) {
        super(plugin, "aimassist");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!event.willAttack() || !enabled(player) || networkUnstable(player)
                || !(event.getAttacked() instanceof LivingEntity target) || target == player) return;

        AimState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new AimState());
        long tick = plugin.serverTick();
        state.target = target;
        state.lastCombatTick = tick;

        prune(state.snapTicks, tick, SNAP_HISTORY_TICKS);
        double error = angleToTarget(player.getEyeLocation(), target);
        long snapWindowTicks = millisToTicks(plugin.num(checkName, "snap-window-ms", 100.0));
        if (tick - state.lastRotationTick <= snapWindowTicks
                && target.getUniqueId().equals(state.lastRotationTargetId)
                && Math.abs(state.lastYawDelta) >= plugin.num(checkName, "snap-min-yaw-degrees", 35.0)
                && state.preRotationError >= plugin.num(checkName, "snap-min-before-error-degrees", 10.0)
                && error <= plugin.num(checkName, "snap-max-error-degrees", 0.75)) {
            state.snapTicks.addLast(tick);
        }

        int required = Math.max(2, (int) plugin.num(checkName, "snap-buffer", 4));
        long cooldown = millisToTicks(plugin.num(checkName, "flag-cooldown-ms", 2500.0));
        if (state.snapTicks.size() >= required
                && (state.lastSnapFlagTick == Long.MIN_VALUE || tick - state.lastSnapFlagTick >= cooldown)) {
            state.lastSnapFlagTick = tick;
            state.snapTicks.clear();
            if (flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "repeated packet rotation snap yaw-delta=%.2f target-error=%.3f",
                    state.lastYawDelta, error))) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)
                || !(event.getEntity() instanceof LivingEntity target)
                || !enabled(player) || target == player) return;
        AimState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new AimState());
        state.target = target;
        state.lastCombatTick = plugin.serverTick();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRotation(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !event.hasChangedOrientation()) return;

        AimState state = states.get(player.getUniqueId());
        if (state == null || !enabled(player) || networkUnstable(player)) {
            if (state != null) {
                state.linearStreak = Math.max(0, state.linearStreak - 2);
                state.rotations.clear();
            }
            return;
        }

        long tick = plugin.serverTick();
        PacketTelemetry packets = plugin.data(player).packets();
        if (tick == state.lastProcessedRotationTick
                || !packets.hasRotation()
                || packets.lastRotationTick() != tick) return;
        state.lastProcessedRotationTick = tick;

        long combatWindowTicks = millisToTicks(plugin.num(checkName, "combat-window-ms", 1200.0));
        LivingEntity target = state.target;
        if (target == null || !target.isValid() || target.isDead()
                || tick - state.lastCombatTick > combatWindowTicks
                || !target.getWorld().equals(player.getWorld())) {
            state.target = null;
            state.linearStreak = Math.max(0, state.linearStreak - 2);
            state.rotations.clear();
            return;
        }

        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        boolean playerMoving = dx * dx + dz * dz > 0.0025;
        boolean recentlyAttacked = tick - state.lastCombatTick
                <= millisToTicks(plugin.num(checkName, "active-attack-window-ms", 500.0));
        if (!playerMoving && !recentlyAttacked) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            return;
        }

        double targetMotion = target.getVelocity().clone().setY(0.0).length();
        if (targetMotion < plugin.num(checkName, "target-min-horizontal-motion", 0.015)) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            state.rotations.clear();
            return;
        }

        double beforeError = angleToTarget(from, target);
        double afterError = angleToTarget(to, target);
        float yawDelta = packets.yawDelta();
        float pitchDelta = packets.pitchDelta();

        state.lastYawDelta = yawDelta;
        state.lastPitchDelta = pitchDelta;
        state.preRotationError = beforeError;
        state.lastRotationTargetId = target.getUniqueId();
        state.lastRotationTick = tick;

        double maxLockError = plugin.num(checkName, "maximum-lock-error-degrees", 5.0);
        double minRotation = plugin.num(checkName, "minimum-yaw-delta-degrees", 0.03);
        boolean tracking = afterError <= maxLockError && Math.abs(yawDelta) >= minRotation;
        if (!tracking) {
            state.linearStreak = Math.max(0, state.linearStreak - 1);
            state.rotations.clear();
            return;
        }

        int window = Math.max(12, (int) plugin.num(checkName, "linear-window-samples", 12));
        state.rotations.addLast(new RotationSample(yawDelta, pitchDelta));
        while (state.rotations.size() > window) state.rotations.removeFirst();
        if (state.rotations.size() < window) return;

        double yawStdDev = standardDeviation(state.rotations, true);
        double pitchStdDev = standardDeviation(state.rotations, false);
        double gcdStep = estimateRotationGcd(state.rotations);
        boolean uniform = yawStdDev <= plugin.num(checkName, "maximum-yaw-stddev-degrees", 0.025)
                && pitchStdDev <= plugin.num(checkName, "maximum-pitch-stddev-degrees", 0.035);
        boolean quantized = gcdStep >= plugin.num(checkName, "minimum-gcd-step-degrees", 0.05)
                && gcdStep <= plugin.num(checkName, "maximum-gcd-step-degrees", 1.0);
        state.linearStreak = uniform && quantized
                ? Math.min(100, state.linearStreak + 1)
                : Math.max(0, state.linearStreak - 2);

        int requiredStreak = Math.max(15, (int) plugin.num(checkName, "linear-buffer", 16));
        long cooldown = millisToTicks(plugin.num(checkName, "flag-cooldown-ms", 2500.0));
        if (state.linearStreak >= requiredStreak
                && (state.lastLinearFlagTick == Long.MIN_VALUE || tick - state.lastLinearFlagTick >= cooldown)) {
            state.lastLinearFlagTick = tick;
            state.linearStreak = 0;
            if (flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "uniform packet tracking samples=%d yaw-stddev=%.5f pitch-stddev=%.5f gcd-step=%.4f target-error=%.3f",
                    window, yawStdDev, pitchStdDev, gcdStep, afterError))) event.setCancelled(true);
        }
    }

    private static long millisToTicks(double millis) {
        return Math.max(1L, (long) Math.ceil(millis / 50.0));
    }

    private static double estimateRotationGcd(Deque<RotationSample> samples) {
        double[] deltas = samples.stream()
                .flatMapToDouble(sample -> java.util.stream.DoubleStream.of(
                        Math.abs(sample.yawDelta), Math.abs(sample.pitchDelta)))
                .filter(value -> value >= 0.02 && Double.isFinite(value))
                .toArray();
        if (deltas.length < 8) return -1.0;

        double min = java.util.Arrays.stream(deltas).min().orElse(0.0);
        double best = -1.0;
        for (int milliStep = 50; milliStep <= Math.min(1000, (int) Math.floor(min * 1000.0)); milliStep += 5) {
            double step = milliStep / 1000.0;
            int aligned = 0;
            for (double delta : deltas) {
                double multiple = Math.rint(delta / step);
                if (multiple >= 1.0 && Math.abs(delta - multiple * step) <= 0.025) aligned++;
            }
            if ((double) aligned / deltas.length >= 0.90) best = step;
        }
        return best;
    }

    private static double angleToTarget(Location eye, LivingEntity target) {
        BoundingBox box = target.getBoundingBox();
        Vector center = new Vector((box.getMinX() + box.getMaxX()) * 0.5,
                (box.getMinY() + box.getMaxY()) * 0.5,
                (box.getMinZ() + box.getMaxZ()) * 0.5);
        Vector toward = center.subtract(eye.toVector());
        if (toward.lengthSquared() < 1.0E-8) return 0.0;
        return Math.toDegrees(eye.getDirection().angle(toward.normalize()));
    }

    private static double standardDeviation(Deque<RotationSample> samples, boolean yaw) {
        if (samples.size() < 2) return Double.POSITIVE_INFINITY;
        double mean = 0.0;
        for (RotationSample sample : samples) mean += yaw ? sample.yawDelta : sample.pitchDelta;
        mean /= samples.size();
        double sum = 0.0;
        for (RotationSample sample : samples) {
            double value = yaw ? sample.yawDelta : sample.pitchDelta;
            double diff = value - mean;
            sum += diff * diff;
        }
        return Math.sqrt(sum / (samples.size() - 1));
    }

    private static void prune(Deque<Long> ticks, long now, long window) {
        while (!ticks.isEmpty() && now - ticks.peekFirst() > window) ticks.removeFirst();
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler public void onTeleport(PlayerTeleportEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private record RotationSample(float yawDelta, float pitchDelta) { }

    private static final class AimState {
        private final Deque<RotationSample> rotations = new ArrayDeque<>();
        private final Deque<Long> snapTicks = new ArrayDeque<>();
        private LivingEntity target;
        private UUID lastRotationTargetId;
        private long lastCombatTick = Long.MIN_VALUE;
        private long lastRotationTick = Long.MIN_VALUE;
        private long lastProcessedRotationTick = Long.MIN_VALUE;
        private long lastLinearFlagTick = Long.MIN_VALUE;
        private long lastSnapFlagTick = Long.MIN_VALUE;
        private float lastYawDelta;
        private float lastPitchDelta;
        private double preRotationError;
        private int linearStreak;
    }
}
