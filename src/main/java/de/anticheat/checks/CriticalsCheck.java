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

/** Detects repeated micro-hop criticals using server-tick evidence. */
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

        CritState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new CritState());
        long tick = plugin.serverTick();
        if (state.lastSampleTick == tick) return;
        state.lastSampleTick = tick;

        if (!enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.isInsideVehicle() || player.isGliding() || player.isInWater()
                || player.isInLava() || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || player.hasPotionEffect(PotionEffectType.JUMP_BOOST)
                || MovementCheckUtil.exempt(player, plugin) || networkUnstable(player)) {
            state.microHops.clear();
            state.badCritStreak = 0;
            return;
        }

        double deltaY = to.getY() - from.getY();
        if (deltaY >= plugin.num(checkName, "legitimate-jump-delta", 0.20)) {
            state.legitimateJumpUntilTick = tick + millisToTicks(
                    plugin.num(checkName, "legitimate-jump-grace-ms", 1100.0));
            state.microHops.clear();
            state.badCritStreak = 0;
            return;
        }

        long window = millisToTicks(plugin.num(checkName, "micro-hop-window-ms", 1200.0));
        while (!state.microHops.isEmpty() && tick - state.microHops.peekFirst() > window) {
            state.microHops.removeFirst();
        }

        double min = plugin.num(checkName, "micro-hop-min-delta", 0.035);
        double max = plugin.num(checkName, "micro-hop-max-delta", 0.15);
        if (deltaY >= min && deltaY <= max && flatGroundBelow(from) && noCeilingAbove(to)) {
            state.microHops.addLast(tick);
        }
        if (player.isOnGround()) state.microHops.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!event.willAttack() || !enabled(player) || player.getGameMode() == GameMode.CREATIVE
                || player.isInsideVehicle() || player.isGliding() || player.isInWater()
                || player.isInLava() || MovementCheckUtil.exempt(player, plugin)
                || networkUnstable(player)) return;

        CritState state = states.get(player.getUniqueId());
        if (state == null) return;

        long tick = plugin.serverTick();
        long window = millisToTicks(plugin.num(checkName, "micro-hop-window-ms", 1200.0));
        while (!state.microHops.isEmpty() && tick - state.microHops.peekFirst() > window) {
            state.microHops.removeFirst();
        }

        boolean airborneCriticalWindow = !player.isOnGround() && player.getFallDistance() > 0.0F
                && player.getFallDistance() <= plugin.num(checkName, "maximum-micro-fall-distance", 0.24);
        boolean noRealJump = tick > state.legitimateJumpUntilTick;
        int requiredHops = Math.max(2, (int) plugin.num(checkName, "micro-hop-samples", 2));
        boolean microHopPattern = state.microHops.size() >= requiredHops;

        if (airborneCriticalWindow && noRealJump && microHopPattern) state.badCritStreak++;
        else state.badCritStreak = Math.max(0, state.badCritStreak - 1);

        int requiredAttacks = Math.max(2, (int) plugin.num(checkName, "attack-buffer", 2));
        long cooldown = 20L;
        if (state.badCritStreak < requiredAttacks
                || (state.lastFlagTick != Long.MIN_VALUE && tick - state.lastFlagTick < cooldown)) return;

        boolean cancel = flag(player, String.format(java.util.Locale.ROOT,
                "micro-hop critical pattern fall-distance=%.3f micro-hops=%d",
                player.getFallDistance(), state.microHops.size()));
        if (cancel) event.setCancelled(true);

        state.lastFlagTick = tick;
        state.badCritStreak = 0;
        state.microHops.clear();
    }

    private static long millisToTicks(double millis) {
        return Math.max(1L, (long) Math.ceil(millis / 50.0));
    }

    private static boolean flatGroundBelow(Location location) {
        var below = location.clone().subtract(0.0, 0.06, 0.0).getBlock();
        String name = below.getType().name();
        return below.getType().isSolid() && !name.contains("SLAB")
                && !name.contains("STAIRS") && !name.contains("FENCE") && !name.contains("WALL");
    }

    private static boolean noCeilingAbove(Location location) {
        return location.clone().add(0.0, 1.8, 0.0).getBlock().isPassable()
                && location.clone().add(0.0, 2.5, 0.0).getBlock().isPassable();
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler public void onTeleport(PlayerTeleportEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class CritState {
        private final Deque<Long> microHops = new ArrayDeque<>();
        private long legitimateJumpUntilTick = Long.MIN_VALUE;
        private long lastSampleTick = Long.MIN_VALUE;
        private long lastFlagTick = Long.MIN_VALUE;
        private int badCritStreak;
    }
}
