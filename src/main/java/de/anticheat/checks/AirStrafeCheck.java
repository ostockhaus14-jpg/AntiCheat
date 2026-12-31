package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

public final class AirStrafeCheck extends CheckBase {
    public AirStrafeCheck(AntiCheatPlugin plugin){super(plugin,"airstrafe");}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location a=e.getFrom(),b=e.getTo();
        if(b==null||!enabled(p)||networkUnstable(p)||p.isOnGround()||p.isGliding()||p.isFlying()||p.isInsideVehicle()){reset(p);return;}
        State s=state(p);Vector now=new Vector(b.getX()-a.getX(),0,b.getZ()-a.getZ());
        if(s.last!=null&&now.length()>=plugin.num(checkName,"minimum-air-speed",0.22)&&s.last.length()>=plugin.num(checkName,"minimum-air-speed",0.22)){
            double dot=s.last.clone().normalize().dot(now.clone().normalize());
            boolean sharp=dot<plugin.num(checkName,"direction-dot-threshold",-0.65);
            boolean retained=now.length()>=s.last.length()*plugin.num(checkName,"momentum-retention",0.92);
            if(sharp&&retained)s.buffer++;else s.buffer=Math.max(0,s.buffer-1);
            if(s.buffer>=Math.max(3,(int)plugin.num(checkName,"buffer",4))){
                boolean setback=flag(p,"repeated sharp mid-air direction reversal dot="+String.format(java.util.Locale.ROOT,"%.2f",dot));
                if(setback&&s.lastGround!=null)e.setTo(s.lastGround.clone());
                s.buffer=0;
            }
        }
        s.last=now;
        if(p.isOnGround())s.lastGround=b.clone();
    }
    private void reset(Player p){State s=state(p);s.last=null;s.buffer=0;if(p.isOnGround())s.lastGround=p.getLocation().clone();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void velocity(PlayerVelocityEvent e){reset(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("airstrafe");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("airstrafe");}
    private State state(Player p){return plugin.data(p).state("airstrafe",State::new);}
    private static final class State{Vector last;Location lastGround;int buffer;}
}
