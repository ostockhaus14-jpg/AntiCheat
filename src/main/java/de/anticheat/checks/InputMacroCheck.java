package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Statistical timing heuristic for repeated non-combat actions.
 *
 * It keeps independent rolling interval windows for slot changes, sneak
 * toggles, and block breaks. Very low variance is not proof of an external
 * macro: the server observes event-dispatch time, not the physical input time.
 * This check therefore requires multiple stable windows and is alert/VL-only
 * unless cancel-actions is explicitly enabled in config.yml.
 */
public final class InputMacroCheck extends CheckBase {

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final Map<UUID, PlayerMacroState> states = new ConcurrentHashMap<>();

    public InputMacroCheck(AntiCheatPlugin plugin) {
        super(plugin, "inputmacro");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSlotChange(PlayerItemHeldEvent event) {
        record(event.getPlayer(), ActionType.SLOT_CHANGE, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSneakToggle(PlayerToggleSneakEvent event) {
        record(event.getPlayer(), ActionType.SNEAK_TOGGLE, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        record(event.getPlayer(), ActionType.BLOCK_BREAK, event);
    }

    private void record(Player player, ActionType type, Cancellable event) {
        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE || networkUnstable(player)) {
            return;
        }

        long now = System.nanoTime();
        PlayerMacroState playerState = states.computeIfAbsent(
                player.getUniqueId(), ignored -> new PlayerMacroState());
        ActionState state = playerState.actions.get(type);

        if (state.lastActionNanos != 0L) {
            long intervalNanos = now - state.lastActionNanos;
            double intervalMs = intervalNanos / (double) NANOS_PER_MILLI;
            double minimumMean = plugin.num(checkName, "minimum-mean-interval-ms", 50.0);
            double maximumMean = plugin.num(checkName, "maximum-mean-interval-ms", 2000.0);

            if (intervalMs >= minimumMean * 0.25 && intervalMs <= maximumMean * 2.0) {
                state.intervals.addLast(intervalNanos);
                state.totalIntervals++;
                int windowSize = Math.max(25, Math.min(40,
                        (int) plugin.num(checkName, "window-intervals", 30)));
                while (state.intervals.size() > windowSize) {
                    state.intervals.removeFirst();
                }

                evaluate(player, type, state, event);
            } else {
                state.intervals.clear();
                state.suspiciousWindows = 0;
            }
        }

        state.lastActionNanos = now;
    }

    private void evaluate(Player player, ActionType type, ActionState state, Cancellable event) {
        int minimumSamples = Math.max(25,
                (int) plugin.num(checkName, "minimum-interval-samples", 25));
        int stride = Math.max(1, (int) plugin.num(checkName, "evaluation-stride", 5));

        if (state.intervals.size() < minimumSamples || state.totalIntervals % stride != 0) {
            return;
        }

        IntervalStats stats = calculateStats(state.intervals);
        double maximumStdDev = plugin.num(checkName, "maximum-stddev-ms", 3.0);
        double maximumCv = plugin.num(checkName, "maximum-coefficient-of-variation", 0.02);
        double minimumMean = plugin.num(checkName, "minimum-mean-interval-ms", 50.0);
        double maximumMean = plugin.num(checkName, "maximum-mean-interval-ms", 2000.0);
        double minimumKurtosis = plugin.num(checkName, "minimum-excess-kurtosis", -2.0);

        boolean stable = stats.meanMs >= minimumMean
                && stats.meanMs <= maximumMean
                && stats.stdDevMs <= maximumStdDev
                && stats.coefficientOfVariation <= maximumCv
                && stats.excessKurtosis >= minimumKurtosis;

        state.suspiciousWindows = stable
                ? Math.min(10, state.suspiciousWindows + 1)
                : Math.max(0, state.suspiciousWindows - 1);

        int requiredWindows = Math.max(2, (int) plugin.num(checkName, "evidence-windows", 2));
        long now = System.nanoTime();
        long cooldown = (long) plugin.num(checkName, "flag-cooldown-ms", 6000.0)
                * NANOS_PER_MILLI;

        if (state.suspiciousWindows < requiredWindows || now - state.lastFlagNanos < cooldown) {
            return;
        }

        state.lastFlagNanos = now;
        state.suspiciousWindows = 0;
        boolean setback = flag(player, 0.5, String.format(java.util.Locale.ROOT,
                "%s interval mean=%.2fms stddev=%.3fms cv=%.4f excess-kurtosis=%.3f n=%d",
                type.label, stats.meanMs, stats.stdDevMs, stats.coefficientOfVariation,
                stats.excessKurtosis, stats.samples));

        if (plugin.getConfig().getBoolean("checks.inputmacro.cancel-actions", false) && setback) {
            event.setCancelled(true);
        }
    }

    private static IntervalStats calculateStats(Deque<Long> intervals) {
        int count = intervals.size();
        if (count < 2) {
            return new IntervalStats(count, Double.POSITIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0);
        }

        double mean = 0.0;
        for (long interval : intervals) {
            mean += interval / (double) NANOS_PER_MILLI;
        }
        mean /= count;

        double secondMoment = 0.0;
        double fourthMoment = 0.0;
        for (long interval : intervals) {
            double value = interval / (double) NANOS_PER_MILLI;
            double difference = value - mean;
            double squared = difference * difference;
            secondMoment += squared;
            fourthMoment += squared * squared;
        }

        double variance = secondMoment / count;
        double stdDev = Math.sqrt(variance);
        double excessKurtosis = variance > 1.0E-12
                ? (fourthMoment / count) / (variance * variance) - 3.0
                : 0.0;
        double coefficientOfVariation = mean > 1.0E-9 ? stdDev / mean : Double.POSITIVE_INFINITY;

        return new IntervalStats(count, mean, stdDev, coefficientOfVariation, excessKurtosis);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private enum ActionType {
        SLOT_CHANGE("slot-change"),
        SNEAK_TOGGLE("sneak-toggle"),
        BLOCK_BREAK("block-break");

        private final String label;

        ActionType(String label) {
            this.label = label;
        }
    }

    private static final class PlayerMacroState {
        private final Map<ActionType, ActionState> actions = new EnumMap<>(ActionType.class);

        private PlayerMacroState() {
            for (ActionType type : ActionType.values()) {
                actions.put(type, new ActionState());
            }
        }
    }

    private static final class ActionState {
        private final Deque<Long> intervals = new ArrayDeque<>();
        private long lastActionNanos;
        private long totalIntervals;
        private long lastFlagNanos;
        private int suspiciousWindows;
    }

    private record IntervalStats(int samples, double meanMs, double stdDevMs,
                                  double coefficientOfVariation, double excessKurtosis) {
    }
}
