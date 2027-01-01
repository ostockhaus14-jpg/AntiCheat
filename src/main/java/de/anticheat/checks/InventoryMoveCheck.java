package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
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
 * Detects positional or view movement while a non-player inventory is open.
 * A two-tick grace period allows the small momentum slide that can occur
 * immediately after opening a container.
 */
public final class InventoryMoveCheck extends CheckBase {

    private final Map<UUID, InventoryState> states = new ConcurrentHashMap<>();

    public InventoryMoveCheck(AntiCheatPlugin plugin) {
        super(plugin, "inventorymove");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        InventoryType type = event.getInventory().getType();
        if (type == InventoryType.CRAFTING || type == InventoryType.CREATIVE) {
            return;
        }

        InventoryState state = states.computeIfAbsent(player.getUniqueId(), ignored -> new InventoryState());
        state.open = true;
        state.enforcing = false;
        state.inventoryType = type;
        state.suspiciousMoves = 0;
        long generation = ++state.generation;

        long graceTicks = Math.max(1L, (long) plugin.num(checkName, "grace-ticks", 2.0));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            InventoryState current = states.get(player.getUniqueId());
            if (current != state || !player.isOnline() || !current.open
                    || current.generation != generation) {
                return;
            }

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
            state.suspiciousMoves = 0;
            state.generation++;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        InventoryState state = states.get(player.getUniqueId());
        if (state == null || !state.open || !state.enforcing) return;

        if (!enabled(player) || networkUnstable(player)) {
            state.suspiciousMoves = 0;
            return;
        }

        if (player.getOpenInventory().getTopInventory().getType() != state.inventoryType) {
            state.open = false;
            state.enforcing = false;
            state.suspiciousMoves = 0;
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

        if (!moved && !looked) {
            state.suspiciousMoves = Math.max(0, state.suspiciousMoves - 1);
            return;
        }

        state.suspiciousMoves++;
        int required = Math.max(2, (int) plugin.num(checkName, "buffer", 3));
        if (state.suspiciousMoves < required) return;

        boolean flagged = flag(player, "movement or view rotation while inventory open"
                + " moves=" + state.suspiciousMoves + " look=" + looked);
        event.setCancelled(true);

        if (flagged && plugin.getConfig().getBoolean("checks.inventorymove.close-inventory-on-violation", true)) {
            player.closeInventory();
        }
        state.suspiciousMoves = 0;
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
        private int suspiciousMoves;
    }
}
