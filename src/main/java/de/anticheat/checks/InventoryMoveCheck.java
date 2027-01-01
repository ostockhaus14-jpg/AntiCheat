package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PacketTelemetry;
import de.anticheat.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects sustained sprint/jump input and movement/view changes while a GUI is open.
 * Player inventory (CRAFTING) is deliberately included; Creative inventory is exempt.
 */
public final class InventoryMoveCheck extends CheckBase implements Runnable {
    private final Map<UUID, InventoryState> states = new ConcurrentHashMap<>();

    public InventoryMoveCheck(AntiCheatPlugin plugin) {
        super(plugin, "inventorymove");
        Bukkit.getScheduler().runTaskTimer(plugin, this, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        InventoryType type = event.getInventory().getType();
        if (type == InventoryType.CREATIVE) return;

        InventoryState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new InventoryState());
        state.open = true;
        state.enforcing = false;
        state.inventoryType = type;
        state.suspiciousTicks = 0;
        state.lastEvidenceTick = Long.MIN_VALUE;
        long generation = ++state.generation;

        long graceTicks = Math.max(1L, (long) plugin.num(checkName, "grace-ticks", 3.0));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            InventoryState current = states.get(player.getUniqueId());
            if (current != state || !player.isOnline() || !current.open
                    || current.generation != generation) return;

            if (player.getOpenInventory().getTopInventory().getType() == current.inventoryType) {
                current.enforcing = true;
            }
        }, graceTicks);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        InventoryState state = states.get(player.getUniqueId());
        if (state != null) {
            state.open = false;
            state.enforcing = false;
            state.suspiciousTicks = 0;
            state.generation++;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        InventoryState state = states.get(player.getUniqueId());
        if (state == null || !state.open || !state.enforcing) return;
        if (!isValidInventoryState(player, state) || !enabled(player) || networkUnstable(player)) {
            state.suspiciousTicks = 0;
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;

        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double yaw = Math.abs(wrappedYawDelta(from.getYaw(), to.getYaw()));
        double pitch = Math.abs(to.getPitch() - from.getPitch());

        boolean moved = dx * dx + dy * dy + dz * dz
                > plugin.num(checkName, "position-delta-squared", 0.0025);
        boolean looked = yaw > plugin.num(checkName, "yaw-delta", 1.0)
                || pitch > plugin.num(checkName, "pitch-delta", 1.0);

        PlayerData data = plugin.data(player);
        PacketTelemetry packets = data.packets();
        boolean inputFresh = packets.lastInputTick() != Long.MIN_VALUE
                && plugin.serverTick() - packets.lastInputTick() <= 2;
        boolean sprintInput = player.isSprinting() || (inputFresh && packets.isSprint());
        boolean jumpInput = inputFresh && packets.isJump();

        if (moved || looked || sprintInput || jumpInput) {
            boolean cancel = recordSuspicion(player, state,
                    "moved=" + moved + " look=" + looked
                            + " sprint-input=" + sprintInput + " jump-input=" + jumpInput);
            if (cancel) event.setCancelled(true);
        } else {
            decay(state);
        }
    }

    /** Captures sprint/jump input even when collision prevents a positional move event. */
    @Override
    public void run() {
        long tick = plugin.serverTick();
        for (Map.Entry<UUID, InventoryState> entry : states.entrySet()) {
            InventoryState state = entry.getValue();
            if (!state.open || !state.enforcing || state.lastEvidenceTick == tick) continue;

            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                states.remove(entry.getKey(), state);
                continue;
            }
            if (!isValidInventoryState(player, state)) {
                state.open = false;
                state.enforcing = false;
                state.suspiciousTicks = 0;
                continue;
            }
            if (!enabled(player) || networkUnstable(player)) {
                state.suspiciousTicks = 0;
                continue;
            }

            PacketTelemetry packets = plugin.data(player).packets();
            boolean fresh = packets.lastInputTick() != Long.MIN_VALUE
                    && tick - packets.lastInputTick() <= 2;
            boolean sprintInput = player.isSprinting() || (fresh && packets.isSprint());
            boolean jumpInput = fresh && packets.isJump();
            if (sprintInput || jumpInput) {
                recordSuspicion(player, state,
                        "sprint-input=" + sprintInput + " jump-input=" + jumpInput);
            } else {
                decay(state);
            }
        }
    }

    private boolean isValidInventoryState(Player player, InventoryState state) {
        return player.getOpenInventory().getTopInventory().getType() == state.inventoryType;
    }

    private boolean recordSuspicion(Player player, InventoryState state, String evidence) {
        long tick = plugin.serverTick();
        if (state.lastEvidenceTick == tick) return false;
        state.lastEvidenceTick = tick;
        state.suspiciousTicks++;

        int required = Math.max(2, (int) plugin.num(checkName, "buffer", 3));
        if (state.suspiciousTicks < required) return false;

        boolean cancel = flag(player, "player GUI movement: " + evidence
                + " consecutive-suspicious-ticks=" + state.suspiciousTicks);
        if (plugin.getConfig().getBoolean(
                "checks.inventorymove.close-inventory-on-violation", true)) {
            player.closeInventory();
        }
        state.suspiciousTicks = 0;
        return cancel;
    }

    private static void decay(InventoryState state) {
        state.suspiciousTicks = Math.max(0, state.suspiciousTicks - 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private static final class InventoryState {
        private boolean open;
        private boolean enforcing;
        private InventoryType inventoryType;
        private long generation;
        private long lastEvidenceTick = Long.MIN_VALUE;
        private int suspiciousTicks;
    }
}
