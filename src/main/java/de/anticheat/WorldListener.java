package de.anticheat;

import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Deque;
import java.util.Locale;

public final class WorldListener implements Listener {

    private final AntiCheatPlugin plugin;
    private final ViolationManager vm;

    public WorldListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.vm = plugin.violations();
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static boolean skip(Player p) {
        GameMode gm = p.getGameMode();
        return p.hasPermission("anticheat.bypass") || gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
    }

    private static void trim(Deque<Long> q, long now, long window) {
        while (!q.isEmpty() && now - q.peekFirst() > window) q.pollFirst();
    }

    private double blockRange(Player p) {
        AttributeInstance attr = p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        return attr != null ? attr.getValue() : 4.5;
    }

    /** Distanz Auge -> Blockmitte. */
    private double distance(Player p, Block b) {
        Vector eye = p.getEyeLocation().toVector();
        Vector center = new Vector(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5);
        return eye.distance(center);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (skip(p)) return;
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();
        boolean cancel = false;

        // ---------- BlockReach ----------
        if (plugin.enabled("blockreach")) {
            double dist = distance(p, e.getBlock());
            double max = blockRange(p) + plugin.num("blockreach", "tolerance", 1.0)
                    + Math.min(p.getPing(), 300) / 1000.0;
            if (dist > max) {
                cancel = true;
                vm.flag(p, "blockreach", 1, "Abbau auf " + f(dist) + " Bloecke (max " + f(max) + ")");
            }
        }

        // ---------- Nuker ----------
        if (plugin.enabled("nuker")) {
            d.breaks.addLast(now);
            trim(d.breaks, now, 1000);
            double max = plugin.num("nuker", "max-per-second", 15);
            if (d.breaks.size() > max) {
                cancel = true;
                int n = d.breaks.size();
                d.breaks.clear();
                vm.flag(p, "nuker", 1, n + " Bloecke/Sekunde");
            }
        }

        if (cancel) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (skip(p)) return;
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();
        boolean cancel = false;

        // ---------- BlockReach (Platzieren) ----------
        if (plugin.enabled("blockreach")) {
            double dist = distance(p, e.getBlockAgainst());
            double max = blockRange(p) + plugin.num("blockreach", "tolerance", 1.0)
                    + Math.min(p.getPing(), 300) / 1000.0;
            if (dist > max) {
                cancel = true;
                vm.flag(p, "blockreach", 1, "Platzieren auf " + f(dist) + " Bloecke (max " + f(max) + ")");
            }
        }

        // ---------- FastPlace ----------
        if (plugin.enabled("fastplace")) {
            d.places.addLast(now);
            trim(d.places, now, 1000);
            double max = plugin.num("fastplace", "max-per-second", 16);
            if (d.places.size() > max) {
                cancel = true;
                int n = d.places.size();
                d.places.clear();
                vm.flag(p, "fastplace", 1, n + " Bloecke/Sekunde");
            }
        }

        // ---------- Scaffold: Block wurde nicht angesehen ----------
        if (plugin.enabled("scaffold") && !cancel) {
            Block against = e.getBlockAgainst();
            if (!against.isLiquid()) {
                RayTraceResult ray = p.rayTraceBlocks(blockRange(p) + 1.5);
                Block hit = ray == null ? null : ray.getHitBlock();
                // BlockPlaceEvent feuert, nachdem der Block gesetzt wurde -> Treffer kann auch der neue Block sein
                boolean valid = hit != null && (hit.equals(against) || hit.equals(e.getBlock()));
                if (!valid) {
                    if (vm.hit(p, d, "scaffold", 1, 4, 1, "platziert ohne Blickkontakt")) cancel = true;
                } else {
                    vm.ok(d, "scaffold", 0.5);
                }
            }
        }

        if (cancel) e.setCancelled(true);
    }
}
