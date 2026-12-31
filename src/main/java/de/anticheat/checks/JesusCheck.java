package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects repeated horizontal movement at the top surface of a liquid block.
 * It ignores normal swimming, boots/effects, boats and lily pads.
 */
public final class JesusCheck extends CheckBase {

    private final Map<UUID, WaterState> states = new ConcurrentHashMap<>();

    public JesusCheck(AntiCheatPlugin plugin) {
        super(plugin, "jesus");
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

        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.getAllowFlight() || player.isFlying() || player.isGliding()
                || player.isInsideVehicle() || player.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)
                || hasWaterBootExemption(player) || networkUnstable(player)) {
            reset(player);
            return;
        }

        LiquidSurface surface = liquidSurface(to);
        if (surface == null || isLilyPad(surface.block) || player.isInWater() || player.isInLava()) {
            WaterState state = states.get(player.getUniqueId());
            if (state != null) state.buffer = Math.max(0, state.buffer - 1);
            return;
        }

        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double dy = to.getY() - from.getY();
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        boolean hovering = Math.abs(to.getY() - surface.surfaceY)
                <= plugin.num(checkName, "surface-tolerance", 0.16);
        boolean levelMovement = Math.abs(dy) <= plugin.num(checkName, "vertical-delta-tolerance", 0.025);
        boolean moving = horizontal >= plugin.num(checkName, "minimum-horizontal-delta", 0.07);

        WaterState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new WaterState());
        if (!hovering || !levelMovement || !moving) {
            state.buffer = Math.max(0, state.buffer - 1);
            return;
        }

        state.buffer++;
        int required = Math.max(3, (int) plugin.num(checkName, "buffer", 5));
        if (state.buffer < required || System.currentTimeMillis() < state.velocityExemptUntil) {
            return;
        }

        boolean setback = flag(player, "level movement over " + surface.material.name().toLowerCase(java.util.Locale.ROOT)
                + " surface buffer=" + state.buffer);
        if (setback) {
            Location lowered = to.clone().subtract(0.0, plugin.num(checkName, "sink-distance", 0.14), 0.0);
            event.setTo(lowered);
        }
        state.buffer = 0;
    }

    private static LiquidSurface liquidSurface(Location location) {
        Block fluid = location.clone().subtract(0.0, 0.08, 0.0).getBlock();
        Material type = fluid.getType();
        if (type != Material.WATER && type != Material.LAVA) {
            return null;
        }

        double height = 1.0;
        if (fluid.getBlockData() instanceof Levelled levelled) {
            int level = levelled.getLevel();
            if (level > 0 && level <= 7) {
                height = 1.0 - level / 8.0;
            }
        }
        return new LiquidSurface(fluid, type, fluid.getY() + height);
    }

    private static boolean isLilyPad(Block fluidBlock) {
        return fluidBlock.getWorld().getBlockAt(
                fluidBlock.getX(), fluidBlock.getY() + 1, fluidBlock.getZ()).getType() == Material.LILY_PAD;
    }

    private static boolean hasWaterBootExemption(Player player) {
        var boots = player.getInventory().getBoots();
        if (boots == null) return false;
        return boots.getEnchantmentLevel(Enchantment.DEPTH_STRIDER) > 0
                || boots.getEnchantmentLevel(Enchantment.FROST_WALKER) > 0;
    }

    private void reset(Player player) {
        WaterState state = states.get(player.getUniqueId());
        if (state != null) state.buffer = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        WaterState state = states.computeIfAbsent(event.getPlayer().getUniqueId(), ignored -> new WaterState());
        state.velocityExemptUntil = System.currentTimeMillis() + 700L;
        state.buffer = 0;
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private record LiquidSurface(Block block, Material material, double surfaceY) {
    }

    private static final class WaterState {
        private int buffer;
        private long velocityExemptUntil;
    }
}
