package de.anticheat;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public final class CheckUtil {

    private CheckUtil() {}

    /** Grosszuegige Bodenpruefung (verhindert False Positives an Kanten, Zaeunen, Halbbloecken). */
    public static boolean nearGround(Location l) {
        World w = l.getWorld();
        double[] offsets = {-0.3, 0, 0.3};
        double[] below = {-0.1, -0.55};
        for (double ox : offsets) {
            for (double oz : offsets) {
                for (double oy : below) {
                    Block b = w.getBlockAt(
                            (int) Math.floor(l.getX() + ox),
                            (int) Math.floor(l.getY() + oy),
                            (int) Math.floor(l.getZ() + oz));
                    if (!b.isPassable()) return true;
                }
            }
        }
        return false;
    }

    /** Spieler, die komplett ausgenommen sind (Creative, Elytra, Fahrzeug, kuerzlich teleportiert ...). */
    public static boolean exempt(Player p, PlayerData d, long now) {
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR
                || p.getAllowFlight() || p.isFlying() || p.isGliding()
                || p.isInsideVehicle() || p.isRiptiding() || p.isDead() || p.isSleeping()) {
            d.lastHardExempt = now;
            return true;
        }
        return now - d.lastHardExempt < 1000
                || now - d.lastTeleport < 1000
                || now - d.lastVelocity < 1500;
    }

    /** Bloecke, in denen Bewegung anders funktioniert (Wasser, Leitern, Spinnennetz, Honig ...). */
    public static boolean special(Location l) {
        Block[] blocks = {l.getBlock(), l.clone().add(0, 1, 0).getBlock()};
        for (Block b : blocks) {
            Material m = b.getType();
            if (b.isLiquid() || Tag.CLIMBABLE.isTagged(m)
                    || m == Material.COBWEB || m == Material.POWDER_SNOW
                    || m == Material.SCAFFOLDING || m == Material.BUBBLE_COLUMN
                    || m == Material.HONEY_BLOCK || m == Material.SWEET_BERRY_BUSH) {
                return true;
            }
        }
        return l.clone().subtract(0, 0.2, 0).getBlock().getType() == Material.HONEY_BLOCK;
    }

    /** Schleim- und Bettbloecke lassen Spieler ohne Velocity-Event abprallen. */
    public static boolean bounce(Location l) {
        Material m = l.clone().subtract(0, 0.2, 0).getBlock().getType();
        return m == Material.SLIME_BLOCK || Tag.BEDS.isTagged(m);
    }

    public static boolean ceilingAbove(Location l) {
        return !l.clone().add(0, 1.85, 0).getBlock().isPassable();
    }

    public static boolean nearIce(Location l) {
        Material m = l.clone().subtract(0, 0.2, 0).getBlock().getType();
        return Tag.ICE.isTagged(m);
    }
}
