package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects sustained vertical ascent while pressed against an ordinary solid wall.
 * Normal jumps are allowed: the accumulated climb threshold exceeds a typical
 * single jump, and velocity / jump effects / climbable blocks are exempted.
 */
public final class SpiderCheck extends CheckBase {

    private final Map<UUID, ClimbState> states = new ConcurrentHashMap<>();

    public SpiderCheck(AntiCheatPlugin plugin) {
        super(plugin, "spider");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !from.getWorld().equals(to.getWorld())) {
            reset(player, to);
            return;
        }

        ClimbState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new ClimbState());
        if (state.lastValid == null) {
            state.lastValid = from.clone();
        }

        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.getAllowFlight() || player.isFlying() || player.isGliding()
                || player.isInsideVehicle() || player.isInWater() || player.isInLava()
                || player.hasPotionEffect(PotionEffectType.JUMP_BOOST)
                || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || System.currentTimeMillis() < state.velocityExemptUntil
                || networkUnstable(player) || touchingClimbable(player, to)
                || isBounceSurface(to)) {
            clearClimb(state);
            state.lastValid = to.clone();
            return;
        }

        double deltaY = to.getY() - from.getY();
        boolean wall = adjacentSolidWall(player, to);

        if (!wall || deltaY <= 0.08) {
            clearClimb(state);
            if (!wall || player.isOnGround() || deltaY < -0.03) {
                state.lastValid = to.clone();
            }
            return;
        }

        long now = System.nanoTime();
        long climbWindow = (long) plugin.num(checkName, "climb-window-ms", 750.0) * 1_000_000L;
        if (state.climbStartedNanos == 0L || now - state.climbStartedNanos > climbWindow) {
            state.climbStartedNanos = now;
            state.accumulatedY = 0.0;
            state.upwardSamples = 0;
        }

        state.accumulatedY += deltaY;
        state.upwardSamples++;

        double requiredHeight = plugin.num(checkName, "minimum-wall-ascent", 1.45);
        int requiredSamples = Math.max(3, (int) plugin.num(checkName, "minimum-upward-samples", 4));
        if (state.accumulatedY < requiredHeight || state.upwardSamples < requiredSamples) {
            return;
        }

        boolean setback = flag(player, String.format(java.util.Locale.ROOT,
                "wall-ascent=%.2f samples=%d", state.accumulatedY, state.upwardSamples));
        if (setback && state.lastValid != null && state.lastValid.getWorld().equals(player.getWorld())) {
            event.setTo(state.lastValid.clone());
        }

        clearClimb(state);
    }

    private static boolean adjacentSolidWall(Player player, Location location) {
        BoundingBox box = player.getBoundingBox();
        int minX = floor(box.getMinX());
        int maxX = floor(box.getMaxX());
        int minZ = floor(box.getMinZ());
        int maxZ = floor(box.getMaxZ());
        int lowY = floor(location.getY() + 0.55);
        int highY = floor(location.getY() + 1.25);

        for (int z = minZ; z <= maxZ; z++) {
            if (solidWall(location.getWorld().getBlockAt(minX - 1, lowY, z))
                    || solidWall(location.getWorld().getBlockAt(minX - 1, highY, z))
                    || solidWall(location.getWorld().getBlockAt(maxX + 1, lowY, z))
                    || solidWall(location.getWorld().getBlockAt(maxX + 1, highY, z))) {
                return true;
            }
        }

        for (int x = minX; x <= maxX; x++) {
            if (solidWall(location.getWorld().getBlockAt(x, lowY, minZ - 1))
                    || solidWall(location.getWorld().getBlockAt(x, highY, minZ - 1))
                    || solidWall(location.getWorld().getBlockAt(x, lowY, maxZ + 1))
                    || solidWall(location.getWorld().getBlockAt(x, highY, maxZ + 1))) {
                return true;
            }
        }
        return false;
    }

    private static boolean solidWall(Block block) {
        Material type = block.getType();
        return type.isSolid() && !block.isPassable() && !isClimbable(type);
    }

    private static boolean touchingClimbable(Player player, Location location) {
        BoundingBox box = player.getBoundingBox();
        int minX = floor(box.getMinX()) - 1;
        int maxX = floor(box.getMaxX()) + 1;
        int minZ = floor(box.getMinZ()) - 1;
        int maxZ = floor(box.getMaxZ()) + 1;
        int minY = floor(location.getY());
        int maxY = floor(location.getY() + 1.6);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (isClimbable(location.getWorld().getBlockAt(x, y, z).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isClimbable(Material type) {
        return type == Material.LADDER
                || type == Material.VINE
                || type == Material.TWISTING_VINES
                || type == Material.WEEPING_VINES
                || type == Material.SCAFFOLDING;
    }

    private static boolean isBounceSurface(Location location) {
        Material below = location.clone().subtract(0.0, 0.08, 0.0).getBlock().getType();
        return below == Material.SLIME_BLOCK;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static void clearClimb(ClimbState state) {
        state.climbStartedNanos = 0L;
        state.accumulatedY = 0.0;
        state.upwardSamples = 0;
    }

    private void reset(Player player, Location location) {
        ClimbState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new ClimbState());
        clearClimb(state);
        if (location != null) state.lastValid = location.clone();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        ClimbState state = states.computeIfAbsent(event.getPlayer().getUniqueId(), ignored -> new ClimbState());
        state.velocityExemptUntil = System.currentTimeMillis() + 900L;
        clearClimb(state);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class ClimbState {
        private Location lastValid;
        private long climbStartedNanos;
        private long velocityExemptUntil;
        private double accumulatedY;
        private int upwardSamples;
    }
}
