package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.ArrayDeque;

public final class BacktrackCheck extends CheckBase {
    public BacktrackCheck(AntiCheatPlugin plugin){super(plugin,"backtrack");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void sample(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(!enabled(p))return;
        State s=plugin.data(p).state("backtrack",State::new);
        if(s.lastSampleTick==plugin.serverTick())return;
        s.lastSampleTick=plugin.serverTick();
        s.pings.addLast(Math.max(0,p.getPing()));
        while(s.pings.size()>120)s.pings.removeFirst();
        if(s.baseline==0 && s.pings.size()>=20){
            s.baseline=(int)s.pings.stream().mapToInt(Integer::intValue).sorted().skip(s.pings.size()/2).findFirst().orElse(p.getPing());
        } else if(s.baseline>0 && p.getPing()<s.baseline+80){
            s.baseline=(int)Math.round(s.baseline*0.98+p.getPing()*0.02);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hit(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!(e.getEntity() instanceof Player target)
                ||!enabled(p)||networkUnstable(p))return;
        State s=plugin.data(p).state("backtrack",State::new);
        double current=p.getEyeLocation().distance(target.getBoundingBox().getCenter().toLocation(target.getWorld()));
        int ping=Math.max(0,p.getPing());
        boolean spike=s.baseline>0 && ping-s.baseline>=plugin.num(checkName,"ping-spike-ms",150.0);
        if(spike && current>plugin.num(checkName,"reach-distance",4.2)){
            s.evidence++;
            if(s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                flag(p,"combat ping spike +"+(ping-s.baseline)+"ms with current distance="+current);
                s.evidence=0;
            }
        }else s.evidence=Math.max(0,s.evidence-1);
    }
    private static final class State{final ArrayDeque<Integer> pings=new ArrayDeque<>();long lastSampleTick=-1;int baseline;int evidence;}
}
