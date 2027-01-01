package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tick-sampled horizontal speed check. It uses a generous movement envelope,
 * ignores special surfaces and externally-applied velocity, and setbacks only
 * after multiple consecutive outliers.
 */
public final class SpeedCheck extends CheckBase implements Runnable {

    private final Map<UUID, SpeedState> states = new ConcurrentHashMap<>();

    public SpeedCheck(AntiCheatPlugin plugin) {
        super(plugin, "speed");
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!enabled(player) || player.getGameMode() == org.bukkit.GameMode.CREATIVE
                    || player.getGameMode() == org.bukkit.GameMode.SPECTATOR
                    || player.isFlying() || player.getAllowFlight()
                    || player.isGliding() || player.isRiptiding()
                    || player.isInsideVehicle() || player.isDead()) {
                reset(player);
                continue;
            }

            SpeedState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new SpeedState());
            Location current = player.getLocation();

            if (state.lastPosition == null || !state.lastPosition.getWorld().equals(current.getWorld())) {
                state.lastPosition = current.clone();
                if (player.isOnGround()) state.lastGround = current.clone();
                continue;
            }

            if (networkUnstable(player) || System.currentTimeMillis() < state.velocityExemptUntil
                    || isSpecialMovement(player, current) || !player.isOnGround()) {
                state.lastPosition = current.clone();
                state.buffer = Math.max(0, state.buffer - 1);
                if (player.isOnGround() && !isSpecialMovement(player, current)) {
                    state.lastGround = current.clone();
                }
                continue;
            }

            double dx = current.getX() - state.lastPosition.getX();
            double dz = current.getZ() - state.lastPosition.getZ();
            double horizontal = Math.sqrt(dx * dx + dz * dz);

            double allowed = allowedPerTick(player, current);
            if (horizontal > allowed) {
                state.buffer++;
                int required = Math.max(2, (int) plugin.num(checkName, "buffer", 3));

                if (state.buffer >= required && System.currentTimeMillis() - state.lastFlagMillis > 350L) {
                    state.lastFlagMillis = System.currentTimeMillis();
                    boolean setback = flag(player, String.format(java.util.Locale.ROOT,
                            "horizontal-per-tick=%.3f allowed=%.3f buffer=%d",
                            horizontal, allowed, state.buffer));

                    if (setback && state.lastGround != null
                            && state.lastGround.getWorld().equals(player.getWorld())) {
                        player.teleport(state.lastGround);
                        state.lastPosition = state.lastGround.clone();
                        state.buffer = 0;
                        continue;
                    }
                }
            } else {
                state.buffer = Math.max(0, state.buffer - 1);
                if (horizontal <= allowed * 0.90) {
                    state.lastGround = current.clone();
                }
            }

            state.lastPosition = current.clone();
        }
    }

    private double allowedPerTick(Player player, Location location) {
        AttributeInstance movement = player.getAttribute(Attribute.MOVEMENT_SPEED);
        double attribute = movement == null ? 0.10 : movement.getValue();
        double sprintMultiplier = player.isSprinting()
                ? plugin.num(checkName, "sprint-multiplier", 1.30) : 1.0;

        // Movement attribute is not a direct blocks-per-tick value. This
        // intentionally wide multiplier + additive tolerance absorbs normal
        // acceleration, jumps, step-up handling and minor timing variance.
        double allowed = attribute * plugin.num(checkName, "attribute-multiplier", 2.65)
                * sprintMultiplier
                + plugin.num(checkName, "base-buffer", 0.12);

        Material under = location.clone().subtract(0.0, 0.08, 0.0).getBlock().getType();
        if (under.name().contains("SLAB") || under.name().contains("STAIRS")) {
            allowed += plugin.num(checkName, "step-buffer", 0.08);
        }
        if (plugin.isBedrock(player)) {
            allowed *= plugin.getConfig().getDouble("bedrock.movement-speed-multiplier", 1.18);
        }
        if (player.hasPotionEffect(PotionEffectType.SPEED)) {
            // The attribute normally reflects potion modifiers; this small extra
            // margin is retained for effect update ordering within a server tick.
            allowed += 0.04;
        }
        return allowed;
    }

    private boolean isSpecialMovement(Player player, Location location) {
        if (player.isInWater() || player.isInLava()
                || player.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)) {
            return true;
        }

        Material under = location.clone().subtract(0.0, 0.08, 0.0).getBlock().getType();
        String name = under.name();
        if (name.contains("ICE") || name.contains("SLIME") || name.contains("HONEY")
                || name.contains("SOUL_SAND") || name.contains("SOUL_SOIL")
                || name.contains("COBWEB") || name.contains("POWDER_SNOW")) {
            return true;
        }

        ItemStack boots = player.getInventory().getBoots();
        boolean soulSpeed = boots != null && boots.getEnchantmentLevel(Enchantment.SOUL_SPEED) > 0;
        return soulSpeed || (player.isSneaking() && MovementCheckUtil.hasSwiftSneak(player));
    }

    private void reset(Player player) {
        SpeedState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new SpeedState());
        state.lastPosition = player.getLocation().clone();
        state.lastGround = player.isOnGround() ? player.getLocation().clone() : state.lastGround;
        state.buffer = 0;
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
        SpeedState state = states.computeIfAbsent(event.getPlayer().getUniqueId(), ignored -> new SpeedState());
        state.velocityExemptUntil = System.currentTimeMillis() + 500L;
        state.lastPosition = event.getPlayer().getLocation().clone();
        state.buffer = 0;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class SpeedState {
        private Location lastPosition;
        private Location lastGround;
        private int buffer;
        private long lastFlagMillis;
        private long velocityExemptUntil;
    }
}
