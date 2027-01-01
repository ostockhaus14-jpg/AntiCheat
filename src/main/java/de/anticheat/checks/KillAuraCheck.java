package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KillAura heuristics. MultiAura and fully-occluded hits can cancel an attack
 * after a strict buffer. NoSwing and rotation snaps are alert/VL-only because
 * Bukkit events cannot prove that either behavior is malicious by itself.
 */
public final class KillAuraCheck extends CheckBase {

    private static final long MULTI_WINDOW_NANOS = 50_000_000L;
    private static final long SNAP_WINDOW_NANOS = 100_000_000L;

    private final Map<UUID, CombatState> states = new ConcurrentHashMap<>();

    public KillAuraCheck(AntiCheatPlugin plugin) {
        super(plugin, "killaura");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent event) {
        CombatState state = states.computeIfAbsent(event.getPlayer().getUniqueId(), ignored -> new CombatState());
        state.lastSwingNanos = System.nanoTime();
        state.swingSequence++;
        state.noSwingStreak = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRotation(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!enabled(player) || plugin.isBedrock(player)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !event.hasChangedOrientation()) return;

        CombatState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new CombatState());
        state.lastYawDelta = Math.abs(wrappedYawDelta(from.getYaw(), to.getYaw()));
        state.lastPitchDelta = Math.abs(to.getPitch() - from.getPitch());
        state.lastRotationNanos = System.nanoTime();

        long now = state.lastRotationNanos;
        while (!state.snapTimes.isEmpty() && now - state.snapTimes.peekFirst() > 3_000_000_000L) {
            state.snapTimes.removeFirst();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        Entity target = event.getAttacked();

        if (!event.willAttack() || !enabled(player) || networkUnstable(player)
                || target == null || target == player) {
            return;
        }

        CombatState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new CombatState());
        long now = System.nanoTime();

        // Geyser's translated Bedrock attack/rotation stream can differ from
        // Java animation timing. Keep the server-side occlusion check, but skip
        // Java-specific multi-target, snap and no-swing heuristics for Bedrock.
        checkWallHit(player, target, state, now, event);
        if (!plugin.isBedrock(player)) {
            checkMultiAura(player, target, state, now, event);
            checkSnap(player, state, now);
            scheduleNoSwingSample(player, state);
        }
    }

    private void checkMultiAura(Player player, Entity target, CombatState state,
                                long now, PrePlayerAttackEntityEvent event) {
        long window = (long) plugin.num(checkName, "multiaura-window-ms", 50.0) * 1_000_000L;
        int targetLimit = Math.max(2, (int) plugin.num(checkName, "multiaura-targets", 3));

        while (!state.recentAttacks.isEmpty()
                && now - state.recentAttacks.peekFirst().timeNanos > window) {
            state.recentAttacks.removeFirst();
        }
        state.recentAttacks.addLast(new AttackSample(target.getUniqueId(), now));

        long distinct = state.recentAttacks.stream()
                .map(AttackSample::targetId)
                .distinct()
                .count();

        if (distinct >= targetLimit && now - state.lastMultiAuraFlag > 1_000_000_000L) {
            state.lastMultiAuraFlag = now;
            if (flag(player, "distinct-targets=" + distinct + " window-ms=" + (window / 1_000_000L))) {
                event.setCancelled(true);
            }
            state.recentAttacks.clear();
        }
    }

    private void checkWallHit(Player player, Entity target, CombatState state,
                              long now, PrePlayerAttackEntityEvent event) {
        if (!plugin.getConfig().getBoolean("checks.killaura.wallhit.enabled", true)) {
            return;
        }

        boolean fullyOccluded = fullyOccluded(player, target);
        if (!fullyOccluded) {
            state.wallHits = Math.max(0, state.wallHits - 1);
            return;
        }

        state.wallHits++;
        int required = Math.max(1, (int) plugin.num(checkName, "wallhit-buffer", 2));
        if (state.wallHits >= required && now - state.lastWallFlag > 1_000_000_000L) {
            state.lastWallFlag = now;
            state.wallHits = 0;
            if (flag(player, "fully-occluded attack target=" + target.getType().name())) {
                event.setCancelled(true);
            }
        }
    }

    private boolean fullyOccluded(Player player, Entity target) {
        if (!target.getWorld().equals(player.getWorld())) return false;

        Location eye = player.getEyeLocation();
        BoundingBox box = target.getBoundingBox();
        double maxDistance = plugin.num(checkName, "wallhit-max-distance", 6.0);

        double centerX = (box.getMinX() + box.getMaxX()) * 0.5;
        double centerY = (box.getMinY() + box.getMaxY()) * 0.5;
        double centerZ = (box.getMinZ() + box.getMaxZ()) * 0.5;

        double insetX = Math.max(0.02, (box.getMaxX() - box.getMinX()) * 0.20);
        double insetY = Math.max(0.02, (box.getMaxY() - box.getMinY()) * 0.20);
        double insetZ = Math.max(0.02, (box.getMaxZ() - box.getMinZ()) * 0.20);

        Vector[] samples = {
                new Vector(centerX, centerY, centerZ),
                new Vector(box.getMinX() + insetX, centerY, centerZ),
                new Vector(box.getMaxX() - insetX, centerY, centerZ),
                new Vector(centerX, box.getMinY() + insetY, centerZ),
                new Vector(centerX, box.getMaxY() - insetY, centerZ),
                new Vector(centerX, centerY, box.getMinZ() + insetZ),
                new Vector(centerX, centerY, box.getMaxZ() - insetZ)
        };

        int testedSamples = 0;
        for (Vector sample : samples) {
            Vector direction = sample.clone().subtract(eye.toVector());
            double distance = direction.length();
            if (distance <= 0.05 || distance > maxDistance) {
                continue;
            }
            testedSamples++;

            RayTraceResult hit = player.getWorld().rayTraceBlocks(
                    eye, direction.normalize(), distance, FluidCollisionMode.NEVER, true);

            if (hit == null || hit.getHitBlock() == null) {
                return false;
            }

            double blockDistance = hit.getHitPosition().distance(eye.toVector());
            if (blockDistance >= distance - 0.08) {
                return false;
            }
        }
        return testedSamples > 0;
    }

    private void checkSnap(Player player, CombatState state, long now) {
        if (!plugin.getConfig().getBoolean("checks.killaura.rotation.enabled", true)) return;
        if (now - state.lastRotationNanos > SNAP_WINDOW_NANOS) return;

        double yawLimit = plugin.num(checkName, "snap-yaw-degrees", 150.0);
        double pitchLimit = plugin.num(checkName, "snap-pitch-degrees", 70.0);
        if (state.lastYawDelta < yawLimit && state.lastPitchDelta < pitchLimit) return;

        state.snapTimes.addLast(now);
        int required = Math.max(2, (int) plugin.num(checkName, "snap-buffer", 4));
        if (state.snapTimes.size() >= required && now - state.lastSnapFlag > 2_000_000_000L) {
            state.lastSnapFlag = now;
            state.snapTimes.clear();
            flag(player, 0.5, String.format(java.util.Locale.ROOT,
                    "repeated attack rotation snaps yaw=%.1f pitch=%.1f",
                    state.lastYawDelta, state.lastPitchDelta));
        }
    }

    private void scheduleNoSwingSample(Player player, CombatState state) {
        long sequenceAtAttack = state.swingSequence;
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;

            CombatState current = states.get(player.getUniqueId());
            if (current != state) return;

            if (current.swingSequence == sequenceAtAttack
                    && System.nanoTime() - current.lastSwingNanos
                    > plugin.num(checkName, "noswing-grace-ms", 150.0) * 1_000_000L) {
                current.noSwingStreak++;
                int required = Math.max(2, (int) plugin.num(checkName, "noswing-buffer", 3));
                long now = System.nanoTime();
                if (current.noSwingStreak >= required && now - current.lastNoSwingFlag > 2_000_000_000L) {
                    current.lastNoSwingFlag = now;
                    current.noSwingStreak = 0;
                    flag(player, 0.5, "repeated attacks without a matching animation event");
                }
            } else {
                current.noSwingStreak = 0;
            }
        }, 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private record AttackSample(UUID targetId, long timeNanos) {
    }

    private static final class CombatState {
        private final Deque<AttackSample> recentAttacks = new ArrayDeque<>();
        private final Deque<Long> snapTimes = new ArrayDeque<>();
        private long lastSwingNanos;
        private long swingSequence;
        private int noSwingStreak;
        private int wallHits;
        private float lastYawDelta;
        private float lastPitchDelta;
        private long lastRotationNanos;
        private long lastMultiAuraFlag;
        private long lastWallFlag;
        private long lastSnapFlag;
        private long lastNoSwingFlag;
    }
}
