package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

/**
 * Shared lifecycle and safety helpers for the newer GlowAC checks.
 * These checks use the existing ViolationManager so VL decay, alerts,
 * thresholds and configured punishment commands remain centralized.
 */
public abstract class CheckBase implements Listener {

    protected final AntiCheatPlugin plugin;
    protected final String checkName;

    protected CheckBase(AntiCheatPlugin plugin, String checkName) {
        this.plugin = plugin;
        this.checkName = checkName;
    }

    protected boolean enabled(Player player) {
        return player != null
                && player.isOnline()
                && !player.isDead()
                && plugin.checkEnabledFor(checkName, player)
                && !plugin.isBypassed(player)
                && player.getGameMode() != GameMode.SPECTATOR
                && player.getGameMode() != GameMode.CREATIVE;
    }

    /**
     * Used only to suspend checks during unstable connections/server load.
     * Paper documents getPing() as a qualitative indicator, not true RTT;
     * it is deliberately not used to increase reach or prove a violation.
     */
    protected boolean networkUnstable(Player player) {
        if (System.currentTimeMillis() - plugin.lastStall() < 1500L) {
            return true;
        }

        double minTps = plugin.num(checkName, "min-tps", 18.0);
        double[] tps = Bukkit.getTPS();
        if (tps.length > 0 && Double.isFinite(tps[0]) && tps[0] < minTps) {
            return true;
        }

        int maxPing = (int) plugin.num(checkName, "max-ping-ms", 250);
        if (plugin.isBedrock(player)) {
            maxPing = (int) Math.ceil(maxPing * plugin.getConfig().getDouble("bedrock.max-ping-multiplier", 1.5));
        }
        return maxPing > 0 && player.getPing() >= maxPing;
    }

    protected boolean flag(Player player, String detail) {
        return plugin.flag(player, checkName, 1.0, detail);
    }

    protected boolean flag(Player player, double amount, String detail) {
        return plugin.flag(player, checkName, amount, detail);
    }

    protected static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    protected static float wrappedYawDelta(float from, float to) {
        float delta = (to - from) % 360.0F;
        if (delta >= 180.0F) delta -= 360.0F;
        if (delta < -180.0F) delta += 360.0F;
        return delta;
    }
}
