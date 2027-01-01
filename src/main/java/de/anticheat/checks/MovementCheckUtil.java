package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

final class MovementCheckUtil {
    private MovementCheckUtil() { }

    static boolean exempt(Player player, AntiCheatPlugin plugin) {
        return player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR
                || player.getAllowFlight() || player.isFlying()
                || player.isGliding() || player.isRiptiding()
                || player.isInsideVehicle()
                || plugin.serverTick() <= plugin.data(player).impulseExemptUntilTick;
    }

    static boolean jumpBoost(Player player) {
        return player.hasPotionEffect(PotionEffectType.JUMP_BOOST);
    }

    static boolean levitation(Player player) {
        return player.hasPotionEffect(PotionEffectType.LEVITATION);
    }

    static boolean specialStep(Block block) {
        String name = block.getType().name();
        return name.endsWith("_STAIRS") || name.endsWith("_SLAB")
                || name.contains("SNOW") || name.endsWith("_BED")
                || name.endsWith("_CARPET") || name.endsWith("_TRAPDOOR")
                || name.endsWith("_DOOR") || name.endsWith("_FENCE")
                || name.endsWith("_WALL") || name.endsWith("_GATE")
                || name.contains("PISTON") || name.equals("SCAFFOLDING")
                || name.equals("HONEY_BLOCK") || name.equals("SLIME_BLOCK");
    }

    static boolean climbable(Material material) {
        String name = material.name();
        return name.equals("LADDER") || name.equals("VINE")
                || name.equals("TWISTING_VINES") || name.equals("WEEPING_VINES")
                || name.equals("SCAFFOLDING");
    }

    static boolean hasSoulSpeed(Player player) {
        var boots = player.getInventory().getBoots();
        return boots != null && boots.getEnchantments().keySet().stream()
                .anyMatch(enchantment -> enchantment.getKey().getKey().equals("soul_speed"));
    }

    static boolean hasSwiftSneak(Player player) {
        var leggings = player.getInventory().getLeggings();
        return leggings != null && leggings.getEnchantments().keySet().stream()
                .anyMatch(enchantment -> enchantment.getKey().getKey().equals("swift_sneak"));
    }

    static boolean hasFrostWalker(Player player) {
        var boots = player.getInventory().getBoots();
        return boots != null && boots.getEnchantments().keySet().stream()
                .anyMatch(enchantment -> enchantment.getKey().getKey().equals("frost_walker"));
    }

    static boolean hasDepthStrider(Player player) {
        var boots = player.getInventory().getBoots();
        return boots != null && boots.getEnchantments().keySet().stream()
                .anyMatch(enchantment -> enchantment.getKey().getKey().equals("depth_strider"));
    }

    static boolean nearSpecialImpulseItem(Player player) {
        Material held = player.getInventory().getItemInMainHand().getType();
        return held.name().equals("MACE") || held.name().equals("TRIDENT")
                || held.name().equals("WIND_CHARGE");
    }

    static boolean onFluidSurface(Player player) {
        Block feet = player.getLocation().getBlock();
        Block below = player.getLocation().clone().subtract(0, 0.1, 0).getBlock();
        Material a = feet.getType();
        Material b = below.getType();
        return a == Material.WATER || a == Material.LAVA
                || b == Material.WATER || b == Material.LAVA;
    }
}
