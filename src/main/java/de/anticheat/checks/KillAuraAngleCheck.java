package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

public final class KillAuraAngleCheck extends CheckBase {
    public KillAuraAngleCheck(AntiCheatPlugin plugin){super(plugin,"killauraangle");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void attack(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!(e.getEntity() instanceof LivingEntity target)
                ||target==p||e.getCause()==EntityDamageByEntityEvent.DamageCause.ENTITY_SWEEP_ATTACK
                ||!enabled(p)||networkUnstable(p))return;
        Vector eye=p.getEyeLocation().toVector();
        var box=target.getBoundingBox();
        double x=Math.max(box.getMinX(),Math.min(eye.getX(),box.getMaxX()));
        double y=Math.max(box.getMinY(),Math.min(eye.getY(),box.getMaxY()));
        double z=Math.max(box.getMinZ(),Math.min(eye.getZ(),box.getMaxZ()));
        Vector to=new Vector(x-eye.getX(),y-eye.getY(),z-eye.getZ());
        if(to.lengthSquared()<1.0E-6)return;
        double angle=Math.toDegrees(p.getEyeLocation().getDirection().angle(to));
        double allowance=Math.min(12.0,Math.max(0,p.getPing())*0.015);
        if(angle>plugin.num(checkName,"max-angle-degrees",85.0)+allowance){
            State s=plugin.data(p).state("kill_aura_angle",State::new);
            if(++s.buffer>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                flag(p,"melee hit outside view cone; angle="+String.format(java.util.Locale.ROOT,"%.2f",angle));
                s.buffer=0;
            }
        }
    }
    private static final class State{int buffer;}
}
