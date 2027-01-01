package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PlayerData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerMoveEvent;

public final class AimSnapCheck extends CheckBase {
    public AimSnapCheck(AntiCheatPlugin plugin) { super(plugin, "aimsnap"); }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void rotation(PlayerMoveEvent event) {
        Player player=event.getPlayer();
        if (!enabled(player) || networkUnstable(player) || !event.hasChangedOrientation()) return;
        var packet=plugin.data(player).packets();
        if (!packet.hasRotation() || packet.lastRotationTick()!=plugin.serverTick()) return;
        State s=plugin.data(player).state("aimsnap", State::new);
        float delta=Math.abs(packet.yawDelta());
        if (delta>=plugin.num(checkName,"snap-angle",40.0)) {
            s.lastSnapTick=plugin.serverTick();
            s.lastSnapYaw=delta;
        }
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void attack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p) || !(event.getEntity() instanceof LivingEntity target)
                || target==p || !enabled(p) || networkUnstable(p)) return;
        State s=plugin.data(p).state("aimsnap", State::new);
        long age=plugin.serverTick()-s.lastSnapTick;
        if(age<0 || age>2 || s.lastSnapYaw<plugin.num(checkName,"snap-angle",40.0)) return;
        var eye=p.getEyeLocation();
        var targetVector=target.getBoundingBox().getCenter().subtract(eye.toVector());
        double error=plugin.data(p).packets().hasRotation() && targetVector.lengthSquared()>1.0E-8
                ? Math.toDegrees(eye.getDirection().angle(targetVector)) : 180.0;
        if(error<=plugin.num(checkName,"max-target-angle",4.0)) s.evidence++; else s.evidence=Math.max(0,s.evidence-1);
        if(s.evidence>=Math.max(3,(int)plugin.num(checkName,"buffer",4))) {
            flag(p,"repeated single-tick snap before melee hit; yaw="+s.lastSnapYaw+" error="+error);
            s.evidence=0;
        }
    }

    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("aimsnap");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("aimsnap");}
    private static final class State { long lastSnapTick=-100; double lastSnapYaw; int evidence; }
}
