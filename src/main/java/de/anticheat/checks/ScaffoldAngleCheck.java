package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.FluidCollisionMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.util.RayTraceResult;

public final class ScaffoldAngleCheck extends CheckBase {
    public ScaffoldAngleCheck(AntiCheatPlugin plugin){super(plugin,"scaffoldangle");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||e.getBlockPlaced().getY()>=p.getLocation().getBlockY())return;
        var eye=p.getEyeLocation();
        RayTraceResult hit=p.getWorld().rayTraceBlocks(eye,eye.getDirection(),
                plugin.num(checkName,"ray-distance",5.5),FluidCollisionMode.NEVER,true);
        boolean mismatch=hit==null||hit.getHitBlock()==null||!hit.getHitBlock().equals(e.getBlockAgainst());
        State s=plugin.data(p).state("scaffold_angle",State::new);
        if(mismatch)s.buffer++;else s.buffer=Math.max(0,s.buffer-1);
        if(s.buffer>=Math.max(3,(int)plugin.num(checkName,"buffer",5))){
            flag(p,"repeated downward placement without matching visible attachment face");
            s.buffer=0;
        }
    }
    private static final class State{int buffer;}
}
