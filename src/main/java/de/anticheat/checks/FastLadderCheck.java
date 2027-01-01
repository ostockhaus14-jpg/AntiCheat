package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffectType;

public final class FastLadderCheck extends CheckBase {
    public FastLadderCheck(AntiCheatPlugin plugin){super(plugin,"fastladder");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location to=e.getTo();
        if(to==null||!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin))return;
        if(!MovementCheckUtil.climbable(to.getBlock().getType())
                && !MovementCheckUtil.climbable(to.clone().add(0,1,0).getBlock().getType()))return;
        if(p.hasPotionEffect(PotionEffectType.LEVITATION)||MovementCheckUtil.jumpBoost(p))return;
        long tick=plugin.serverTick();State s=plugin.data(p).state("fast_ladder",State::new);
        if(s.lastTick==tick)return;s.lastTick=tick;
        double dy=to.getY()-e.getFrom().getY();
        double limit=plugin.num(checkName,"max-climb-per-tick",0.118);
        if(dy>limit+0.035)s.buffer++;else s.buffer=Math.max(0,s.buffer-1);
        if(s.buffer>=Math.max(3,(int)plugin.num(checkName,"buffer",4))){
            flag(p,"climb velocity dy="+dy+" max="+limit);
            s.buffer=0;
        }
    }
    private static final class State{long lastTick=-1;int buffer;}
}
