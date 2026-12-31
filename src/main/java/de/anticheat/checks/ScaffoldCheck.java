package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.RayTraceResult;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conservative scaffold heuristic. A single placement angle mismatch is not
 * enough to punish: the same pattern must repeat while placing blocks around
 * the player's feet, with additional timing evidence where applicable.
 */
public final class ScaffoldCheck extends CheckBase {

    private final Map<UUID, PlaceState> states = new ConcurrentHashMap<>();

    public ScaffoldCheck(AntiCheatPlugin plugin) {
        super(plugin, "scaffold");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (!enabled(player) || networkUnstable(player)
                || player.getGameMode() == org.bukkit.GameMode.CREATIVE
                || player.getAllowFlight() || player.isFlying()
                || player.isGliding() || player.isInsideVehicle()) {
            return;
        }

        if (!isNearFeet(player.getLocation(), event.getBlockPlaced())) {
            return;
        }

        PlaceState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new PlaceState());
        long now = System.nanoTime();
        long interval = state.lastPlaceNanos == 0L ? Long.MAX_VALUE : now - state.lastPlaceNanos;
        state.lastPlaceNanos = now;

        boolean rayMismatch = !rayHitsAgainstBlock(player, event.getBlockAgainst());
        long minInterval = (long) plugin.num(checkName, "minimum-place-interval-ms", 28.0) * 1_000_000L;

        if (player.isSprinting() && interval < minInterval) {
            state.rapidSequence++;
        } else {
            state.rapidSequence = Math.max(0, state.rapidSequence - 1);
        }

        boolean rapidSprintBridge = player.isSprinting()
                && state.rapidSequence >= Math.max(2, (int) plugin.num(checkName, "rapid-place-buffer", 4));

        if (rayMismatch || rapidSprintBridge) {
            state.suspicionBuffer++;
        } else {
            state.suspicionBuffer = Math.max(0, state.suspicionBuffer - 1);
        }

        int required = Math.max(2, (int) plugin.num(checkName, "buffer", 3));
        if (state.suspicionBuffer >= required) {
            boolean setback = flag(player, "repeated under-foot placement: ray-mismatch="
                    + rayMismatch + " rapid-sprint=" + rapidSprintBridge);
            if (setback) {
                event.setCancelled(true);
            }
            state.suspicionBuffer = 0;
            state.rapidSequence = 0;
        }
    }

    private boolean rayHitsAgainstBlock(Player player, Block expectedBlock) {
        Location eye = player.getEyeLocation();
        RayTraceResult result = player.getWorld().rayTraceBlocks(
                eye,
                eye.getDirection(),
                plugin.num(checkName, "ray-distance", 5.5),
                FluidCollisionMode.NEVER,
                true
        );
        return result != null && expectedBlock.equals(result.getHitBlock());
    }

    private static boolean isNearFeet(Location playerLocation, Block placed) {
        if (playerLocation.getWorld() == null || !playerLocation.getWorld().equals(placed.getWorld())) {
            return false;
        }

        int feetBlockY = playerLocation.getBlockY() - 1;
        if (placed.getY() != feetBlockY && placed.getY() != feetBlockY - 1) {
            return false;
        }

        double centerX = placed.getX() + 0.5;
        double centerZ = placed.getZ() + 0.5;
        double dx = playerLocation.getX() - centerX;
        double dz = playerLocation.getZ() - centerZ;
        return dx * dx + dz * dz <= 1.75 * 1.75;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class PlaceState {
        private long lastPlaceNanos;
        private int rapidSequence;
        private int suspicionBuffer;
    }
}
