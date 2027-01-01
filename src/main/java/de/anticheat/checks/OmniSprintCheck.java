package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;

public final class OmniSprintCheck extends CheckBase {
    public OmniSprintCheck(AntiCheatPlugin plugin){super(plugin,"omnisprint");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location from=e.getFrom(),to=e.getTo();
        if(to==null||!enabled(p)||networkUnstable(p)||!p.isSprinting()
                ||MovementCheckUtil.exempt(p,plugin))return;
        double dx=to.getX()-from.getX(),dz=to.getZ()-from.getZ();
        double length=Math.hypot(dx,dz);
        if(length<plugin.num(checkName,"minimum-horizontal",0.08))return;
        var look=p.getLocation().getDirection();
        double lookLength=Math.hypot(look.getX(),look.getZ());
        if(lookLength<1.0E-5)return;
        double dot=(dx*look.getX()+dz*look.getZ())/(length*lookLength);
        double threshold=Math.cos(Math.toRadians(plugin.num(checkName,"minimum-angle",100.0)));
        State s=plugin.data(p).state("omnisprint",State::new);
        if(dot<threshold)s.streak++;else s.streak=Math.max(0,s.streak-1);
        if(s.streak>=Math.max(6,(int)plugin.num(checkName,"buffer",10))){
            flag(p,"sustained sprint direction angle="+Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,dot)))));
            s.streak=0;
        }
    }
    private static final class State{int streak;}
}
