package de.anticheat;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;

public final class MovementListener implements Listener {

    private final AntiCheatPlugin plugin;
    private final ViolationManager vm;

    public MovementListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.vm = plugin.violations();
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission("anticheat.bypass")) return;

        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();
        Location from = e.getFrom();
        Location to = e.getTo();
        boolean exempt = CheckUtil.exempt(p, d, now);

        // ---------- Timer (zaehlt auch reine Rotationen) ----------
        if (timer(p, d, now, exempt)) {
            e.setCancelled(true);
            return;
        }

        if (!e.hasChangedPosition()) return;
        if (!from.getWorld().equals(to.getWorld())) return;

        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double h = Math.hypot(dx, dz);

        boolean groundTo = CheckUtil.nearGround(to);
        boolean wasGround = d.lastGround;
        boolean cancel = false;

        // ---------- Jesus (auf Wasser laufen) ----------
        if (!exempt && plugin.enabled("jesus")) {
            boolean onLiquid = h > 0.05 && Math.abs(dy) < 0.005 && !groundTo
                    && to.getBlock().getType().isAir()
                    && to.clone().subtract(0, 0.1, 0).getBlock().isLiquid();
            if (onLiquid) {
                if (++d.liquidWalk >= 8 && vm.flag(p, "jesus", 1, "laeuft auf Fluessigkeit (" + d.liquidWalk + " Ticks)")) {
                    cancel = true;
                }
            } else {
                d.liquidWalk = 0;
            }
        }

        if (CheckUtil.bounce(to)) d.lastBounce = now;
        if (CheckUtil.ceilingAbove(to)) d.lastCeiling = now;
        if (CheckUtil.nearIce(to)) d.lastIce = now;

        boolean lenient = exempt
                || CheckUtil.special(to) || CheckUtil.special(from)
                || p.isInWater() || p.isInLava() || p.isClimbing() || p.isSwimming()
                || now - d.lastBounce < 1000 || now - d.lastCeiling < 600
                || p.hasPotionEffect(PotionEffectType.LEVITATION)
                || p.hasPotionEffect(PotionEffectType.SLOW_FALLING);

        if (!lenient && !cancel) {
            // ---------- Speed ----------
            if (plugin.enabled("speed")) {
                double mul = p.getWalkSpeed() / 0.2;
                PotionEffect speed = p.getPotionEffect(PotionEffectType.SPEED);
                if (speed != null) mul *= 1.0 + 0.2 * (speed.getAmplifier() + 1);
                if (now - d.lastIce < 1000) mul *= plugin.num("speed", "ice-multiplier", 2.2);

                double limit;
                if (wasGround && !groundTo) limit = plugin.num("speed", "max-takeoff", 0.65);
                else if (groundTo) limit = plugin.num("speed", "max-ground", 0.36);
                else limit = plugin.num("speed", "max-air", 0.42);
                limit *= mul;

                if (h > limit) {
                    if (vm.hit(p, d, "speed", 1, plugin.num("speed", "buffer", 3), 1,
                            "h=" + f(h) + " > " + f(limit))) cancel = true;
                } else {
                    vm.ok(d, "speed", 0.2);
                }
            }

            // ---------- Fly / High-Jump ----------
            if (plugin.enabled("fly")) {
                PotionEffect jump = p.getPotionEffect(PotionEffectType.JUMP_BOOST);
                double maxDy = Math.max(0.6, 0.42 + 0.1 * (jump == null ? 0 : jump.getAmplifier() + 1)) + 0.05;
                String info = null;

                if (dy > maxDy) {
                    info = "dy=" + f(dy) + " > " + f(maxDy);
                } else if (!groundTo && d.airTicks >= 1) {
                    double expected = (d.lastDeltaY - 0.08) * 0.98;
                    double diff = dy - expected;
                    if (diff > plugin.num("fly", "tolerance", 0.03)) {
                        info = "dy=" + f(dy) + " erwartet=" + f(expected) + " (Luft " + d.airTicks + ")";
                    }
                }

                if (info != null) {
                    if (vm.hit(p, d, "fly", 1, plugin.num("fly", "buffer", 3), 1, info)) cancel = true;
                } else {
                    vm.ok(d, "fly", 0.25);
                }
            }

            // ---------- NoFall (Client behauptet Boden, ist aber in der Luft) ----------
            if (plugin.enabled("nofall")) {
                if (p.isOnGround() && !groundTo) {
                    if (vm.hit(p, d, "nofall", 1, plugin.num("nofall", "buffer", 3), 1,
                            "onGround=true, aber " + f(dy) + " dy in der Luft")) cancel = true;
                } else {
                    vm.ok(d, "nofall", 0.5);
                }
            }
        }

        if (cancel) {
            e.setCancelled(true);
            return;
        }

        d.airTicks = (lenient || groundTo) ? 0 : d.airTicks + 1;
        d.lastGround = groundTo;
        d.lastDeltaY = dy;
    }

    /** Balance-basierter Timer-Check. true = Event abbrechen. */
    private boolean timer(Player p, PlayerData d, long now, boolean exempt) {
        if (!plugin.enabled("timer")) return false;

        long last = d.lastTimerTime;
        d.lastTimerTime = now;

        // Serverlag oder Ausnahmen: Balance zuruecksetzen
        if (exempt || last == 0 || now - plugin.lastStall() < 1500 || Bukkit.getTPS()[0] < 18.0) {
            d.timerBalance = 0;
            return false;
        }

        d.timerBalance += 50 - (now - last);
        if (d.timerBalance < -100) d.timerBalance = -100;

        double threshold = plugin.num("timer", "threshold-ms", 400);
        if (d.timerBalance > threshold) {
            double balance = d.timerBalance;
            d.timerBalance = 0;
            return vm.flag(p, "timer", 1, "sendet zu schnell (+" + Math.round(balance) + " ms)");
        }
        return false;
    }
}
