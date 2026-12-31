package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side fall-distance reconstruction. Bukkit does not expose the
 * client's movement-packet onGround bit, so this check does not claim to
 * inspect or prove a forged packet flag.
 */
public final class NoFallCheck extends CheckBase {

    private final Map<UUID, FallState> states = new ConcurrentHashMap<>();

    public NoFallCheck(AntiCheatPlugin plugin) {
        super(plugin, "nofall");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!enabled(player)) {
            reset(player);
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !from.getWorld().equals(to.getWorld())) {
            reset(player);
            return;
        }

        FallState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new FallState());

        if (isExempt(player) || networkUnstable(player)) {
            state.clear();
            return;
        }

        long now = System.nanoTime();
        double downward = from.getY() - to.getY();

        if (!state.falling && downward > 0.0 && !isGrounded(to)) {
            state.falling = true;
            state.fallStartedNanos = now;
            state.fallDistance = 0.0;
            state.damageObserved = false;
        }

        if (state.falling) {
            if (downward > 0.0) {
                state.fallDistance += downward;
            }
            if (isGrounded(to)) {
                scheduleLandingCheck(player, state);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || event.getCause() != EntityDamageEvent.DamageCause.FALL
                || event.isCancelled()
                || event.getFinalDamage() <= 0.0) {
            return;
        }

        FallState state = states.get(player.getUniqueId());
        if (state != null && state.falling) {
            state.damageObserved = true;
            state.lastFallDamageNanos = System.nanoTime();
        }
    }

    private void scheduleLandingCheck(Player player, FallState state) {
        if (state.checkScheduled) return;
        state.checkScheduled = true;

        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            state.checkScheduled = false;

            if (!player.isOnline() || states.get(player.getUniqueId()) != state) {
                state.clear();
                return;
            }

            if (!state.falling) return;
            if (state.damageObserved && state.lastFallDamageNanos >= state.fallStartedNanos) {
                state.clear();
                return;
            }
            if (isExempt(player) || isSafeLanding(player.getLocation()) || !isGrounded(player.getLocation())) {
                state.clear();
                return;
            }

            double minimum = plugin.num(checkName, "minimum-fall-distance", 3.5);
            if (state.fallDistance >= minimum && !networkUnstable(player)) {
                double fallDistance = state.fallDistance;
                flag(player, String.format(java.util.Locale.ROOT,
                        "landing without fall damage, reconstructed-distance=%.2f", fallDistance));

                if (plugin.getConfig().getBoolean("checks.nofall.apply-missing-fall-damage", true)) {
                    double damage = Math.ceil(fallDistance - 3.0);
                    if (damage > 0.0 && player.isOnline() && !player.isDead()) {
                        player.damage(damage);
                    }
                }
            }

            state.clear();
        }, Math.max(1L, (long) plugin.num(checkName, "landing-grace-ticks", 2.0)));
    }

    private boolean isExempt(Player player) {
        return player.isGliding()
                || player.isInsideVehicle()
                || player.isInWater()
                || player.isInLava()
                || player.hasPotionEffect(PotionEffectType.SLOW_FALLING)
                || player.getAllowFlight()
                || player.isFlying()
                || player.getGameMode() == org.bukkit.GameMode.CREATIVE
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR;
    }

    private static boolean isGrounded(Location location) {
        if (location.getWorld() == null) return false;
        Block belowFeet = location.clone().subtract(0.0, 0.06, 0.0).getBlock();
        return belowFeet.getType().isSolid() && !belowFeet.isPassable();
    }

    private static boolean isSafeLanding(Location location) {
        if (location.getWorld() == null) return true;
        Material under = location.clone().subtract(0.0, 0.06, 0.0).getBlock().getType();
        return under == Material.COBWEB
                || under == Material.SLIME_BLOCK
                || under == Material.HAY_BLOCK
                || under == Material.WATER
                || under == Material.BUBBLE_COLUMN
                || under == Material.HONEY_BLOCK
                || under == Material.POWDER_SNOW
                || under == Material.SCAFFOLDING
                || under.name().endsWith("_BED");
    }

    private void reset(Player player) {
        FallState state = states.get(player.getUniqueId());
        if (state != null) state.clear();
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class FallState {
        private boolean falling;
        private boolean checkScheduled;
        private boolean damageObserved;
        private double fallDistance;
        private long fallStartedNanos;
        private long lastFallDamageNanos;

        private void clear() {
            falling = false;
            checkScheduled = false;
            damageObserved = false;
            fallDistance = 0.0;
            fallStartedNanos = 0L;
            lastFallDamageNanos = 0L;
        }
    }
}
