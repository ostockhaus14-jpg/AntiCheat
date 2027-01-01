package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;

public final class ScaffoldRhythmCheck extends CheckBase {
    public ScaffoldRhythmCheck(AntiCheatPlugin plugin){super(plugin,"scaffoldrhythm");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||!p.isSprinting()||p.isSneaking()
                ||e.getBlockPlaced().getY()>=p.getLocation().getBlockY()
                ||p.getVelocity().clone().setY(0).length()<plugin.num(checkName,"minimum-speed",0.18))return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("scaffold_rhythm",State::new);
        Location now=e.getBlockPlaced().getLocation();
        if(s.lastTick>=0&&tick-s.lastTick<=2&&s.lastBlock!=null
                &&s.lastBlock.getWorld().equals(now.getWorld())&&s.lastBlock.distanceSquared(now)<=4.0){
            s.streak++;
        }else s.streak=1;
        s.lastTick=tick;s.lastBlock=now;
        if(s.streak>=Math.max(6,(int)plugin.num(checkName,"minimum-blocks",6))){
            flag(p,"continuous sprinting unsneaked downward bridge placements="+s.streak);
            s.streak=0;
        }
    }
    private static final class State{long lastTick=-1;Location lastBlock;int streak;}
}
