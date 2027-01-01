package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Conservative reach check using the distance from the attacker's eyes to
 * the closest point on the target hitbox. High-ping / low-TPS samples are
 * ignored instead of being "compensated" with an invented RTT estimate.
 */
public final class ReachCheck extends CheckBase {

    public ReachCheck(AntiCheatPlugin plugin) {
        super(plugin, "reach");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player attacker = event.getPlayer();
        Entity target = event.getAttacked();

        if (!event.willAttack() || !enabled(attacker) || networkUnstable(attacker)) {
            return;
        }
        if (target == null || target == attacker || !target.isValid()
                || !target.getWorld().equals(attacker.getWorld())) {
            return;
        }

        double vanillaRange = attacker.getGameMode() == GameMode.CREATIVE ? 5.0 : 3.0;
        AttributeInstance rangeAttribute = attacker.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double configuredRange = rangeAttribute == null ? vanillaRange
                : Math.max(vanillaRange, rangeAttribute.getValue());

        double hitboxExpansion = Math.max(0.0, plugin.num(checkName, "hitbox-expansion", 0.10));
        double tolerance = Math.max(0.0, plugin.num(checkName, "distance-buffer", 0.20));
        if (plugin.isBedrock(attacker)) {
            tolerance += Math.max(0.0, plugin.getConfig().getDouble("bedrock.reach-extra-tolerance", 0.35));
        }
        double actualDistance = distanceToExpandedHitbox(attacker, target.getBoundingBox(), hitboxExpansion);

        if (actualDistance <= configuredRange + tolerance) {
            return;
        }

        boolean setback = flag(attacker, String.format(java.util.Locale.ROOT,
                "distance=%.3f range=%.3f target=%s",
                actualDistance, configuredRange, target.getType().name().toLowerCase(java.util.Locale.ROOT)));

        if (setback) {
            event.setCancelled(true);
        }
    }

    private static double distanceToExpandedHitbox(Player attacker, BoundingBox box, double expansion) {
        Vector eye = attacker.getEyeLocation().toVector();

        double minX = box.getMinX() - expansion;
        double minY = box.getMinY() - expansion;
        double minZ = box.getMinZ() - expansion;
        double maxX = box.getMaxX() + expansion;
        double maxY = box.getMaxY() + expansion;
        double maxZ = box.getMaxZ() + expansion;

        double x = clamp(eye.getX(), minX, maxX);
        double y = clamp(eye.getY(), minY, maxY);
        double z = clamp(eye.getZ(), minZ, maxZ);

        return eye.distance(new Vector(x, y, z));
    }
}
