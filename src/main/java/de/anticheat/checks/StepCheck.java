package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;

public final class StepCheck extends CheckBase {
    public StepCheck(AntiCheatPlugin plugin){super(plugin,"step");}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location from=e.getFrom(),to=e.getTo();
        if(to==null||!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||MovementCheckUtil.jumpBoost(p)||p.isGliding())return;
        double dy=to.getY()-from.getY();
        if(dy<=plugin.num(checkName,"minimum-step",0.62)||dy>plugin.num(checkName,"maximum-step",2.5))return;
        if(!from.clone().subtract(0,0.05,0).getBlock().getType().isSolid()
                ||!to.clone().subtract(0,0.05,0).getBlock().getType().isSolid())return;
        if(MovementCheckUtil.specialStep(from.clone().subtract(0,0.05,0).getBlock())
                ||MovementCheckUtil.specialStep(to.clone().subtract(0,0.05,0).getBlock()))return;
        State s=plugin.data(p).state("step",State::new);
        if(++s.buffer>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
            boolean setback=flag(p,"single tick grounded step dy="+String.format(java.util.Locale.ROOT,"%.3f",dy));
            if(setback)e.setTo(from);
            s.buffer=0;
        }
    }
    private static final class State{int buffer;}
}
