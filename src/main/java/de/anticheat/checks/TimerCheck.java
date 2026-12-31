package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token-bucket movement-update rate heuristic.
 *
 * This counts server-observed positional PlayerMoveEvents, not raw network
 * packets. Bukkit does not expose a stable raw movement-packet callback in
 * the ordinary event API; results therefore indicate an abnormal event rate,
 * not a definitive client timer measurement.
 */
public final class TimerCheck extends CheckBase {

    private final Map<UUID, TimerState> states = new ConcurrentHashMap<>();

    public TimerCheck(AntiCheatPlugin plugin) {
        super(plugin, "timer");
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
                || player.isGliding() || player.isInsideVehicle() || player.isDead()
                || networkUnstable(player)) {
            reset(player);
            return;
        }

        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dy * dy + dz * dz < 1.0E-6) {
            return; // Rotation-only events are not movement updates.
        }

        TimerState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new TimerState());
        if (state.lastValid == null) {
            state.lastValid = from.clone();
        }

        long now = System.nanoTime();
        if (state.lastUpdateNanos == 0L) {
            state.lastUpdateNanos = now;
            state.balance = plugin.num(checkName, "burst-allowance", 4.0);
            state.lastValid = to.clone();
            return;
        }

        double elapsedSeconds = Math.max(0.0, (now - state.lastUpdateNanos) / 1_000_000_000.0);
        state.lastUpdateNanos = now;

        double maxRate = plugin.num(checkName, "max-movement-updates-per-second", 24.0);
        double capacity = Math.max(1.0, plugin.num(checkName, "burst-allowance", 4.0));
        state.balance = Math.min(capacity, state.balance + elapsedSeconds * maxRate);
        state.balance -= 1.0;

        double debtThreshold = Math.max(0.5, plugin.num(checkName, "maximum-token-debt", 1.0));
        if (state.balance < -debtThreshold) {
            state.overdrawSamples++;
        } else {
            state.overdrawSamples = Math.max(0, state.overdrawSamples - 1);
        }

        int required = Math.max(3, (int) plugin.num(checkName, "overdraw-buffer", 6));
        long cooldown = (long) plugin.num(checkName, "flag-cooldown-ms", 1200.0) * 1_000_000L;
        if (state.overdrawSamples >= required && now - state.lastFlagNanos >= cooldown) {
            boolean setback = flag(player, String.format(java.util.Locale.ROOT,
                    "movement-update-token-debt=%.2f samples=%d rate-limit=%.1f/s",
                    state.balance, state.overdrawSamples, maxRate));

            if (setback && state.lastValid != null
                    && state.lastValid.getWorld().equals(player.getWorld())) {
                event.setTo(state.lastValid.clone());
            }

            state.lastFlagNanos = now;
            state.overdrawSamples = 0;
            state.balance = capacity;
            return;
        }

        if (state.balance >= 0.0 && !event.isCancelled()) {
            state.lastValid = to.clone();
        }
    }

    private void reset(Player player) {
        TimerState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new TimerState());
        state.lastUpdateNanos = 0L;
        state.balance = plugin.num(checkName, "burst-allowance", 4.0);
        state.overdrawSamples = 0;
        state.lastValid = player.getLocation().clone();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        reset(event.getPlayer());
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
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class TimerState {
        private Location lastValid;
        private long lastUpdateNanos;
        private long lastFlagNanos;
        private double balance;
        private int overdrawSamples;
    }
}
