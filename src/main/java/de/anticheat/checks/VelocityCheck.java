package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.Input;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects repeated near-zero response to a server-issued knockback impulse.
 * It deliberately skips active directional input and obstruction/special
 * movement states, and never cancels movement based on this heuristic.
 */
public final class VelocityCheck extends CheckBase {

    private final Map<UUID, VelocityState> states = new ConcurrentHashMap<>();

    public VelocityCheck(AntiCheatPlugin plugin) {
        super(plugin, "velocity");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !enabled(player) || networkUnstable(player)) {
            return;
        }

        Vector knockback = event.getKnockback();
        Vector horizontal = new Vector(knockback.getX(), 0.0, knockback.getZ());
        if (horizontal.length() < plugin.num(checkName, "minimum-impulse", 0.18)) {
            return;
        }

        VelocityState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new VelocityState());
        long sequence = ++state.sequence;
        state.start = player.getLocation().clone();
        state.expected = knockback.clone();
        state.sentVelocity = null;
        state.createdNanos = System.nanoTime();

        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> evaluate(player, state, sequence), 4L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocityPacket(PlayerVelocityEvent event) {
        VelocityState state = states.get(event.getPlayer().getUniqueId());
        if (state == null || state.start == null) return;

        if (System.nanoTime() - state.createdNanos <= 300_000_000L) {
            state.sentVelocity = event.getVelocity().clone();
        }
    }

    private void evaluate(Player player, VelocityState state, long sequence) {
        if (!player.isOnline() || states.get(player.getUniqueId()) != state
                || sequence != state.sequence || !enabled(player) || networkUnstable(player)) {
            return;
        }

        Vector impulse = state.sentVelocity != null ? state.sentVelocity : state.expected;
        Vector horizontal = new Vector(impulse.getX(), 0.0, impulse.getZ());
        if (horizontal.length() < plugin.num(checkName, "minimum-impulse", 0.18)
                || isObstructed(player, state.start, horizontal)) {
            state.zeroResponseStreak = 0;
            return;
        }

        Input input = player.getCurrentInput();
        if (input.isForward() || input.isBackward() || input.isLeft() || input.isRight()
                || player.isInsideVehicle() || player.isGliding()
                || player.isInWater() || player.isInLava()) {
            state.zeroResponseStreak = 0;
            return;
        }

        Location end = player.getLocation();
        if (!state.start.getWorld().equals(end.getWorld())) {
            state.zeroResponseStreak = 0;
            return;
        }

        Vector direction = horizontal.clone().normalize();
        Vector actualMovement = end.toVector().subtract(state.start.toVector());
        double projectedMovement = actualMovement.dot(direction);
        double minimum = plugin.num(checkName, "minimum-projected-displacement", 0.08);

        if (projectedMovement < minimum) {
            state.zeroResponseStreak++;
            int required = Math.max(2, (int) plugin.num(checkName, "buffer", 2));
            if (state.zeroResponseStreak >= required
                    && System.currentTimeMillis() - state.lastFlagMillis > 1200L) {
                state.lastFlagMillis = System.currentTimeMillis();
                state.zeroResponseStreak = 0;
                flag(player, 0.5, String.format(java.util.Locale.ROOT,
                        "low knockback response projected=%.3f impulse=%.3f",
                        projectedMovement, horizontal.length()));
            }
        } else {
            state.zeroResponseStreak = 0;
        }
    }

    private boolean isObstructed(Player player, Location start, Vector horizontal) {
        if (start == null || start.getWorld() == null) return true;
        if (player.isInWater() || player.isInLava()) return true;

        Location feet = player.getLocation();
        Material feetType = feet.getBlock().getType();
        Material belowType = feet.clone().subtract(0.0, 0.1, 0.0).getBlock().getType();
        if (isSpecialBlock(feetType) || isSpecialBlock(belowType)) return true;

        Location origin = start.clone().add(0.0, 0.9, 0.0);
        Vector direction = horizontal.clone().normalize();
        RayTraceResult hit = start.getWorld().rayTraceBlocks(
                origin, direction, plugin.num(checkName, "obstruction-probe-distance", 0.75),
                FluidCollisionMode.ALWAYS, true
        );
        return hit != null && hit.getHitBlock() != null;
    }

    private static boolean isSpecialBlock(Material material) {
        String name = material.name();
        return name.contains("COBWEB")
                || name.contains("SLIME")
                || name.contains("HONEY")
                || name.contains("POWDER_SNOW")
                || material == Material.WATER
                || material == Material.LAVA
                || material == Material.BUBBLE_COLUMN;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class VelocityState {
        private long sequence;
        private long createdNanos;
        private long lastFlagMillis;
        private int zeroResponseStreak;
        private Location start;
        private Vector expected;
        private Vector sentVelocity;
    }
}
