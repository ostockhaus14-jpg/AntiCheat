package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks consecutive block-placement intervals. Multi-block placement events
 * (doors, beds, etc.) are excluded to avoid counting one action as several.
 */
public final class FastPlaceCheck extends CheckBase {

    private final Map<UUID, PlaceState> states = new ConcurrentHashMap<>();

    public FastPlaceCheck(AntiCheatPlugin plugin) {
        super(plugin, "fastplace");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event instanceof BlockMultiPlaceEvent) return;

        var player = event.getPlayer();
        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR || networkUnstable(player)) {
            reset(player.getUniqueId());
            return;
        }

        long now = System.nanoTime();
        PlaceState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new PlaceState());
        long interval = state.lastPlaceNanos == 0L ? Long.MAX_VALUE : now - state.lastPlaceNanos;
        state.lastPlaceNanos = now;

        long minimumNanos = (long) plugin.num(checkName, "minimum-interval-ms", 45.0) * 1_000_000L;
        if (interval < minimumNanos) {
            state.rapidIntervals++;
        } else {
            state.rapidIntervals = Math.max(0, state.rapidIntervals - 1);
        }

        int required = Math.max(3, (int) plugin.num(checkName, "buffer", 5));
        if (state.rapidIntervals < required || now - state.lastFlagNanos < 800_000_000L) {
            return;
        }

        boolean cancel = flag(player, "consecutive-block-place-intervals=" + state.rapidIntervals
                + " minimum-ms=" + plugin.num(checkName, "minimum-interval-ms", 45.0));
        if (cancel) {
            event.setCancelled(true);
        }

        state.lastFlagNanos = now;
        state.rapidIntervals = 0;
    }

    private void reset(UUID id) {
        PlaceState state = states.get(id);
        if (state != null) {
            state.lastPlaceNanos = 0L;
            state.rapidIntervals = 0;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class PlaceState {
        private long lastPlaceNanos;
        private long lastFlagNanos;
        private int rapidIntervals;
    }
}
