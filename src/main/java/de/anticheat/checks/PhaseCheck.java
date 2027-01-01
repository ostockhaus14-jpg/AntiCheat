package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;

public final class PhaseCheck extends CheckBase {
    public PhaseCheck(AntiCheatPlugin plugin){super(plugin,"phase");}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location to=e.getTo();
        if(to==null||!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||plugin.serverTick()<=plugin.data(p).lastTeleportTick+3)return;
        BoundingBox box=p.getBoundingBox().shift(
                to.getX()-e.getFrom().getX(),
                to.getY()-e.getFrom().getY(),
                to.getZ()-e.getFrom().getZ());
        if(!overlapsFullCube(p,box))return;
        State s=plugin.data(p).state("phase",State::new);
        if(++s.buffer>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
            boolean setback=flag(p,"player bounding box overlapped an occluding full block");
            if(setback)e.setTo(e.getFrom());
            s.buffer=0;
        }
    }

    private boolean overlapsFullCube(Player p,BoundingBox box){
        int minX=Location.locToBlock(box.getMinX()+0.001),maxX=Location.locToBlock(box.getMaxX()-0.001);
        int minY=Location.locToBlock(box.getMinY()+0.001),maxY=Location.locToBlock(box.getMaxY()-0.001);
        int minZ=Location.locToBlock(box.getMinZ()+0.001),maxZ=Location.locToBlock(box.getMaxZ()-0.001);
        for(int x=minX;x<=maxX;x++)for(int y=minY;y<=maxY;y++)for(int z=minZ;z<=maxZ;z++){
            Block b=p.getWorld().getBlockAt(x,y,z);
            if(!b.getType().isOccluding())continue;
            double ox=Math.min(box.getMaxX(),x+1.0)-Math.max(box.getMinX(),x);
            double oy=Math.min(box.getMaxY(),y+1.0)-Math.max(box.getMinY(),y);
            double oz=Math.min(box.getMaxZ(),z+1.0)-Math.max(box.getMinZ(),z);
            if(ox>0.003&&oy>0.003&&oz>0.003)return true;
        }
        return false;
    }
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("phase");}
    private static final class State{int buffer;}
}
