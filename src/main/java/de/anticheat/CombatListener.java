package de.anticheat;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.BoundingBox;


public final class CombatListener implements Listener {

    private final AntiCheatPlugin plugin;
    private final ViolationManager vm;

    public CombatListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.vm = plugin.violations();
    }

    // ---------- Info: Treffer auf Spieler, der mit der ganzen Hitbox im Spinnennetz steht ----------
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCobwebHit(EntityDamageByEntityEvent e) {
        if (!plugin.getConfig().getBoolean("notifications.cobweb-hit.enabled", true)) return;
        if (!(e.getDamager() instanceof Player attacker) || !(e.getEntity() instanceof Player victim)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (attacker.equals(victim) || attacker.hasPermission("glowac.imune")) return;

        // Die GANZE Hitbox muss in Spinnennetzen stecken: jeder Block, den sie beruehrt
        // (oben, unten und seitlich), muss ein Spinnennetz sein.
        if (!fullyInCobweb(victim)) return;

        PlayerData d = plugin.data(attacker);
        long now = System.currentTimeMillis();
        Long last = d.lastAlert.get("cobweb-hit");
        if (last != null && now - last < 500) return;
        d.lastAlert.put("cobweb-hit", now);

        plugin.getLogger().info(attacker.getName() + " -> cobweb-hit gegen " + victim.getName());
        vm.notifyCounted(attacker, "cobweb-hit");
    }

    // ---------- StunSlam: Axt bricht Schild, Mace trifft im selben Tick ----------
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStunSlam(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer();
        if (!plugin.enabled("stunslam") || p.hasPermission("glowac.imune")) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        if (!(e.getAttacked() instanceof Player victim)) return;

        PlayerData d = plugin.data(p);
        Material hand = p.getInventory().getItemInMainHand().getType();
        long now = System.nanoTime();

        if (Tag.ITEMS_AXES.isTagged(hand) && victim.isBlocking()) {
            d.shieldBreakTime = now;
            d.shieldVictim = victim.getUniqueId();
            return;
        }
        if (hand != Material.MACE || !victim.getUniqueId().equals(d.shieldVictim)) return;

        d.shieldVictim = null;
        long window = (long) (plugin.num("stunslam", "window-ms", 50) * 1_000_000L);
        // Nach einem Serverlag kommen Pakete gebuendelt an -> nicht werten
        boolean lag = System.currentTimeMillis() - plugin.lastStall() < 1500;
        if (!lag && now - d.shieldBreakTime <= window
                && vm.flag(p, "stunslam", 1, "Axt + Mace gegen " + victim.getName())) {
            e.setCancelled(true);
        }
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
}
