package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Click-rate and interval-regularity heuristic.
 * Swing events collect evidence; attacks are cancelled only after the
 * configured evidence buffer has been reached.
 */
public final class AutoClickerCheck extends CheckBase {

    private static final long WINDOW_NANOS = 1_000_000_000L;

    private final Map<UUID, ClickState> states = new ConcurrentHashMap<>();

    public AutoClickerCheck(AntiCheatPlugin plugin) {
        super(plugin, "autoclicker");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnimation(PlayerAnimationEvent event) {
        if (event.getAnimationType() != org.bukkit.event.player.PlayerAnimationType.ARM_SWING) {
            return;
        }

        Player player = event.getPlayer();
        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE || networkUnstable(player)) {
            return;
        }

        long now = System.nanoTime();
        ClickState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new ClickState());
        state.swings.addLast(now);
        state.lastSwingNanos = now;

        while (!state.swings.isEmpty() && now - state.swings.peekFirst() > WINDOW_NANOS) {
            state.swings.removeFirst();
        }

        int maxCps = Math.max(10, (int) plugin.num(checkName, "max-cps", 22));
        boolean highCps = state.swings.size() > maxCps;
        state.highCpsStreak = highCps
                ? Math.min(20, state.highCpsStreak + 1)
                : Math.max(0, state.highCpsStreak - 1);

        IntervalStats stats = intervalStats(state.swings);
        int minimumIntervals = Math.max(10, (int) plugin.num(checkName, "minimum-interval-samples", 20));
        double maxStdDev = plugin.num(checkName, "maximum-interval-stddev-ms", 1.5);
        boolean robotic = stats.samples >= minimumIntervals
                && stats.meanMs >= plugin.num(checkName, "minimum-robotic-interval-ms", 35.0)
                && stats.meanMs <= plugin.num(checkName, "maximum-robotic-interval-ms", 125.0)
                && stats.stdDevMs <= maxStdDev;

        state.roboticStreak = robotic
                ? Math.min(20, state.roboticStreak + 1)
                : Math.max(0, state.roboticStreak - 1);
        state.lastCps = state.swings.size();
        state.lastStdDevMs = stats.stdDevMs;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!event.willAttack() || !enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || networkUnstable(player)) {
            return;
        }

        ClickState state = states.get(player.getUniqueId());
        if (state == null || System.nanoTime() - state.lastSwingNanos
                > plugin.num(checkName, "attack-swing-link-ms", 300.0) * 1_000_000L) {
            return;
        }

        int evidenceBuffer = Math.max(2, (int) plugin.num(checkName, "evidence-buffer", 4));
        boolean highCpsConfirmed = state.highCpsStreak >= evidenceBuffer;
        boolean roboticConfirmed = state.roboticStreak >= evidenceBuffer;
        if (!highCpsConfirmed && !roboticConfirmed) {
            return;
        }

        String reason = highCpsConfirmed
                ? "rolling-cps=" + state.lastCps
                : String.format(java.util.Locale.ROOT,
                    "robotic-click-interval-stddev-ms=%.3f", state.lastStdDevMs);

        if (flag(player, reason)) {
            event.setCancelled(true);
        }

        state.highCpsStreak = 0;
        state.roboticStreak = 0;
    }

    private static IntervalStats intervalStats(Deque<Long> timestamps) {
        if (timestamps.size() < 2) {
            return new IntervalStats(0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
        }

        long previous = 0L;
        int samples = 0;
        double mean = 0.0;
        double m2 = 0.0;

        for (long timestamp : timestamps) {
            if (previous != 0L) {
                double intervalMs = (timestamp - previous) / 1_000_000.0;
                samples++;
                double delta = intervalMs - mean;
                mean += delta / samples;
                double deltaAfter = intervalMs - mean;
                m2 += delta * deltaAfter;
            }
            previous = timestamp;
        }

        double variance = samples > 1 ? m2 / (samples - 1) : Double.POSITIVE_INFINITY;
        return new IntervalStats(samples, mean, Math.sqrt(variance));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private record IntervalStats(int samples, double meanMs, double stdDevMs) {
    }

    private static final class ClickState {
        private final Deque<Long> swings = new ArrayDeque<>();
        private long lastSwingNanos;
        private int highCpsStreak;
        private int roboticStreak;
        private int lastCps;
        private double lastStdDevMs;
    }
}
