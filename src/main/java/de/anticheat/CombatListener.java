package de.anticheat;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Deque;
import java.util.Locale;
import java.util.stream.Collectors;

public final class CombatListener implements Listener {

    private final AntiCheatPlugin plugin;
    private final ViolationManager vm;

    public CombatListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.vm = plugin.violations();
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (p.hasPermission("anticheat.bypass")) return;
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return;

        Entity target = e.getEntity();
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();

        Vector eye = p.getEyeLocation().toVector();
        BoundingBox bb = target.getBoundingBox();
        Vector closest = new Vector(
                clamp(eye.getX(), bb.getMinX(), bb.getMaxX()),
                clamp(eye.getY(), bb.getMinY(), bb.getMaxY()),
                clamp(eye.getZ(), bb.getMinZ(), bb.getMaxZ()));
        double dist = eye.distance(closest);
        boolean cancel = false;

        // ---------- Reach ----------
        if (plugin.enabled("reach")) {
            AttributeInstance attr = p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
            double range = attr != null ? attr.getValue() : 3.0;
            double tolerance = plugin.num("reach", "tolerance", 0.35)
                    + Math.min(p.getPing(), 300) / 1000.0 * 3.0;
            if (dist > range + tolerance) {
                double over = dist - range - tolerance;
                if (vm.hit(p, d, "reach", 1 + over, 2, 1 + over,
                        "Distanz " + f(dist) + " (max " + f(range + tolerance) + ")")) cancel = true;
            } else {
                vm.ok(d, "reach", 0.25);
            }
        }

        // ---------- KillAura: Blickwinkel ----------
        if (plugin.enabled("killaura") && dist > 1.5) {
            Vector toTarget = closest.clone().subtract(eye);
            if (toTarget.lengthSquared() > 1.0E-4) {
                double angle = Math.toDegrees(p.getEyeLocation().getDirection().angle(toTarget));
                double max = plugin.num("killaura", "max-angle", 55);
                if (angle > max) {
                    if (vm.hit(p, d, "killaura", 1, 3, 1, "Winkel " + f(angle) + " Grad")) cancel = true;
                } else {
                    vm.ok(d, "killaura", 0.5);
                }
            }
        }

        // ---------- MultiAura: mehrere Ziele in kurzer Zeit ----------
        if (plugin.enabled("multiaura")) {
            d.hits.addLast(new PlayerData.Hit(target.getUniqueId(), now));
            while (!d.hits.isEmpty() && now - d.hits.peekFirst().time() > 300) d.hits.pollFirst();
            long distinct = d.hits.stream().map(PlayerData.Hit::target).distinct().count();
            if (distinct >= 3) {
                d.hits.clear();
                if (vm.flag(p, "multiaura", 1, distinct + " Ziele in 300 ms")) cancel = true;
            }
        }

        if (cancel) e.setCancelled(true);
    }

    // ---------- Info: Treffer auf Spieler, der mit der ganzen Hitbox im Spinnennetz steht ----------
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCobwebHit(EntityDamageByEntityEvent e) {
        if (!plugin.getConfig().getBoolean("notifications.cobweb-hit.enabled", true)) return;
        if (!(e.getDamager() instanceof Player attacker) || !(e.getEntity() instanceof Player victim)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (attacker.equals(victim)) return;

        // Die GANZE Hitbox muss in Spinnennetzen stecken: jeder Block, den sie beruehrt
        // (oben, unten und seitlich), muss ein Spinnennetz sein.
        if (!fullyInCobweb(victim)) return;

        PlayerData d = plugin.data(attacker);
        long now = System.currentTimeMillis();
        Long last = d.lastAlert.get("cobweb-hit");
        if (last != null && now - last < 500) return;
        d.lastAlert.put("cobweb-hit", now);

        ItemStack hand = attacker.getInventory().getItemInMainHand();
        boolean mace = hand.getType() == Material.MACE;
        String action = plugin.getConfig().getString(
                mace ? "notifications.cobweb-hit.action-mace" : "notifications.cobweb-hit.action-hit",
                mace ? "mit der Mace getroffen" : "geschlagen");
        String text = plugin.getConfig().getString("notifications.cobweb-hit.format",
                        "&8[&cAC&8] &6%attacker% &7hat &c%victim% &7%action%, waehrend er mit der ganzen Hitbox im Spinnennetz stand.")
                .replace("%attacker%", attacker.getName())
                .replace("%victim%", victim.getName())
                .replace("%action%", action);
        vm.notifyStaff(text);
    }

    private static boolean fullyInCobweb(Player victim) {
        BoundingBox bb = victim.getBoundingBox();
        double eps = 0.001;
        int x1 = (int) Math.floor(bb.getMinX() + eps), x2 = (int) Math.floor(bb.getMaxX() - eps);
        int y1 = (int) Math.floor(bb.getMinY() + eps), y2 = (int) Math.floor(bb.getMaxY() - eps);
        int z1 = (int) Math.floor(bb.getMinZ() + eps), z2 = (int) Math.floor(bb.getMaxZ() - eps);
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    if (victim.getWorld().getBlockAt(x, y, z).getType() != Material.COBWEB) return false;
                }
            }
        }
        return true;
    }

    // ---------- AutoClicker ----------
    @EventHandler
    public void onClickAir(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_AIR) return;
        click(e.getPlayer());
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent e) {
        click(e.getPlayer());
    }

    private void click(Player p) {
        if (!plugin.enabled("autoclicker") || p.hasPermission("anticheat.bypass")) return;
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();
        Deque<Long> q = d.clicks;
        q.addLast(now);
        while (!q.isEmpty() && now - q.peekFirst() > 1000) q.pollFirst();
        double max = plugin.num("autoclicker", "max-cps", 20);
        if (q.size() > max) {
            int cps = q.size();
            q.clear();
            vm.flag(p, "autoclicker", 1, cps + " Klicks/Sekunde");
        }
    }
}
