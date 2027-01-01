package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects repeated critical attacks following tiny upward micro-hops.
 * A normal jump records a substantially larger upward launch and is exempt.
 * Walking off ledges does not create micro-hop evidence.
 */
public final class CriticalsCheck extends CheckBase {

    private final Map<UUID, CritState> states = new ConcurrentHashMap<>();

    public CriticalsCheck(AntiCheatPlugin plugin) {
        super(plugin, "criticals");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !from.getWorld().equals(to.getWorld())) {
            states.remove(player.getUniqueId());
            return;
        }

        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.isInsideVehicle() || player.isGliding() || player.isInWater()
                || player.isInLava() || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || player.hasPotionEffect(PotionEffectType.JUMP_BOOST) || networkUnstable(player)
                || MovementCheckUtil.exempt(player, plugin)) {
            CritState state = states.get(player.getUniqueId());
            if (state != null) state.microHops.clear();
            return;
        }

        CritState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new CritState());
        long now = System.nanoTime();
        double deltaY = to.getY() - from.getY();

        if (deltaY >= plugin.num(checkName, "legitimate-jump-delta", 0.20)) {
            state.legitimateJumpUntil = now
                    + (long) plugin.num(checkName, "legitimate-jump-grace-ms", 1100.0) * 1_000_000L;
            state.microHops.clear();
            state.badCritStreak = 0;
            return;
        }

        long window = (long) plugin.num(checkName, "micro-hop-window-ms", 1200.0) * 1_000_000L;
        while (!state.microHops.isEmpty() && now - state.microHops.peekFirst() > window) {
            state.microHops.removeFirst();
        }

        double minMicro = plugin.num(checkName, "micro-hop-min-delta", 0.035);
        double maxMicro = plugin.num(checkName, "micro-hop-max-delta", 0.15);
        if (deltaY >= minMicro && deltaY <= maxMicro
                && flatGroundBelow(from) && noCeilingAbove(to)) {
            state.microHops.addLast(now);
        }

        if (player.isOnGround()) {
            state.microHops.clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!event.willAttack() || !enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.isInsideVehicle() || player.isGliding() || player.isInWater()
                || player.isInLava() || networkUnstable(player)
                || MovementCheckUtil.exempt(player, plugin)) {
            return;
        }

        CritState state = states.get(player.getUniqueId());
        if (state == null) return;

        long now = System.nanoTime();
        boolean airborneCriticalWindow = !player.isOnGround() && player.getFallDistance() > 0.0F
                && player.getFallDistance() <= plugin.num(checkName, "maximum-micro-fall-distance", 0.24);
        boolean noRealJump = now > state.legitimateJumpUntil;
        int requiredHops = Math.max(2, (int) plugin.num(checkName, "micro-hop-samples", 2));
        boolean microHopPattern = state.microHops.size() >= requiredHops;

        if (airborneCriticalWindow && noRealJump && microHopPattern) {
            state.badCritStreak++;
        } else {
            state.badCritStreak = Math.max(0, state.badCritStreak - 1);
        }

        int requiredAttacks = Math.max(2, (int) plugin.num(checkName, "attack-buffer", 2));
        if (state.badCritStreak < requiredAttacks
                || now - state.lastFlagNanos < 1_000_000_000L) {
            return;
        }

        boolean cancel = flag(player, String.format(java.util.Locale.ROOT,
                "micro-hop critical pattern fall-distance=%.3f micro-hops=%d",
                player.getFallDistance(), state.microHops.size()));
        if (cancel) event.setCancelled(true);

        state.lastFlagNanos = now;
        state.badCritStreak = 0;
        state.microHops.clear();
    }

    private static boolean flatGroundBelow(Location location) {
        var belowBlock = location.clone().subtract(0.0, 0.06, 0.0).getBlock();
        String name = belowBlock.getType().name();
        return belowBlock.getType().isSolid() && !name.contains("SLAB")
                && !name.contains("STAIRS") && !name.contains("FENCE") && !name.contains("WALL");
    }

    private static boolean noCeilingAbove(Location location) {
        return location.clone().add(0.0, 1.8, 0.0).getBlock().isPassable()
                && location.clone().add(0.0, 2.5, 0.0).getBlock().isPassable();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class CritState {
        private final Deque<Long> microHops = new ArrayDeque<>();
        private long legitimateJumpUntil;
        private long lastFlagNanos;
        private int badCritStreak;
    }
}
