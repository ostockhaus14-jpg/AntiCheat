package de.anticheat;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HappyGhast;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Meldet Spieler, die frei in der Luft ihre Hoehe nicht um mindestens einen halben Block aendern.
 * Wer faellt, springt oder durch Wind Charges fliegt, aendert staendig die Hoehe.
 */
public final class FlyCheck implements Listener, Runnable {

    private static final String CHECK = "fly";

    private final AntiCheatPlugin plugin;

    public FlyCheck(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    /** Laeuft jeden Tick: ein stillstehender Flieger loest kein PlayerMoveEvent aus. */
    @Override
    public void run() {
        if (!plugin.enabled(CHECK)) return;
        long now = System.currentTimeMillis();
        boolean lag = now - plugin.lastStall() < 1500;

        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = plugin.data(p);
            Location loc = p.getLocation();
            if (!plugin.checkEnabledFor(CHECK, p)) {
                d.hoverY = loc.getY();
                d.hoverTicks = 0;
                continue;
            }

            if (lag || now < d.flyExemptUntil || allowed(p) || supported(p)
                    || Math.abs(loc.getY() - d.hoverY) >= plugin.num(CHECK, "min-move", 0.5)) {
                d.hoverY = loc.getY();
                d.hoverTicks = 0;
                continue;
            }

            double requiredHoverTicks = plugin.num(CHECK, "hover-ticks", 60);
            if (plugin.isBedrock(p)) {
                requiredHoverTicks *= plugin.getConfig().getDouble("bedrock.fly-hover-ticks-multiplier", 1.25);
            }
            if (++d.hoverTicks < requiredHoverTicks) continue;
            d.hoverTicks = 0;
            if (plugin.flag(p, CHECK, 1, "schwebt bei Y=" + loc.getY())) {
                pullDown(p);
            }
        }
    }

    /** Alles, womit Vanilla (oder der Server) das Schweben erlaubt. */
    private boolean allowed(Player p) {
        GameMode gm = p.getGameMode();
        AttributeInstance gravity = p.getAttribute(Attribute.GRAVITY);
        return plugin.isBypassed(p)
                || gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR
                || p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isRiptiding()
                || p.isInsideVehicle() || p.isDead() || p.isSleeping()
                || !p.hasGravity() || (gravity != null && gravity.getValue() < 0.01)
                || p.hasPotionEffect(PotionEffectType.LEVITATION);
    }

    /** Steht oder haengt der Spieler an irgendetwas? Grosszuegig, um Fehlalarme zu vermeiden. */
    private boolean supported(Player p) {
        World w = p.getWorld();
        BoundingBox bb = p.getBoundingBox();
        // 0.3 seitlich (Kanten), 1.6 nach unten (Zaeune, Mauern); jeder Nicht-Luft-Block zaehlt
        for (int x = floor(bb.getMinX() - 0.3); x <= floor(bb.getMaxX() + 0.3); x++) {
            for (int y = floor(bb.getMinY() - 1.6); y <= floor(bb.getMaxY()); y++) {
                for (int z = floor(bb.getMinZ() - 0.3); z <= floor(bb.getMaxZ() + 0.3); z++) {
                    if (!w.getBlockAt(x, y, z).isEmpty()) return true;
                }
            }
        }
        // Entities, auf denen man stehen kann
        for (Entity e : p.getNearbyEntities(3, 5, 3)) {
            if (e instanceof Boat || e instanceof Shulker || e instanceof HappyGhast) return true;
        }
        return false;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    /** Setzt den Spieler auf den Boden darunter (ueber der Leere passiert nichts). */
    private void pullDown(Player p) {
        Location loc = p.getLocation();
        double depth = loc.getY() - p.getWorld().getMinHeight();
        if (depth <= 0) return;
        RayTraceResult ray = p.getWorld().rayTraceBlocks(loc, new Vector(0, -1, 0), depth,
                FluidCollisionMode.ALWAYS, true);
        if (ray == null) return;
        Location ground = loc.clone();
        ground.setY(ray.getHitPosition().getY());
        p.teleport(ground);
    }

    private void exempt(Player p, long millis) {
        PlayerData d = plugin.data(p);
        d.flyExemptUntil = Math.max(d.flyExemptUntil, System.currentTimeMillis() + millis);
        d.hoverTicks = 0;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        exempt(e.getPlayer(), 5000);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        exempt(e.getPlayer(), 2000);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        exempt(e.getPlayer(), 3000);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent e) {
        exempt(e.getPlayer(), 500);
    }
}
