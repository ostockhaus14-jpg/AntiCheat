package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class NoWebCheck extends CheckBase {
    public NoWebCheck(AntiCheatPlugin plugin){super(plugin,"noweb");}
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();Location a=e.getFrom(),b=e.getTo();
        if(b==null||!enabled(p)||networkUnstable(p)||p.isFlying()||p.isGliding()||p.isInsideVehicle()||p.isInWater()||p.isInLava()){reset(p);return;}
        State s=state(p);
        if(System.currentTimeMillis()<s.impulseExemptUntil){s.buffer=0;s.lastSafe=b.clone();return;}
        boolean web=a.getBlock().getType()==Material.COBWEB||b.getBlock().getType()==Material.COBWEB
                ||b.clone().add(0,0.8,0).getBlock().getType()==Material.COBWEB;
        if(!web){State s=state(p);s.buffer=0;s.lastSafe=b.clone();return;}
        double horizontal=Math.hypot(b.getX()-a.getX(),b.getZ()-a.getZ()),vertical=Math.abs(b.getY()-a.getY());
        if(horizontal>plugin.num(checkName,"max-horizontal-per-move",0.09)||vertical>plugin.num(checkName,"max-vertical-per-move",0.12))s.buffer++;else s.buffer=Math.max(0,s.buffer-1);
        if(s.buffer>=Math.max(3,(int)plugin.num(checkName,"buffer",4))){
            boolean setback=flag(p,"excessive movement through cobweb h="+horizontal+" v="+vertical);
            if(setback&&s.lastSafe!=null)e.setTo(s.lastSafe.clone());
            s.buffer=0;
        }
    }
    private void reset(Player p){State s=state(p);s.buffer=0;s.lastSafe=p.getLocation().clone();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void velocity(PlayerVelocityEvent e){reset(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void velocity(PlayerVelocityEvent e){State s=state(e.getPlayer());s.buffer=0;s.impulseExemptUntil=System.currentTimeMillis()+900L;s.lastSafe=e.getPlayer().getLocation().clone();}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("noweb");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("noweb");}
    private State state(Player p){return plugin.data(p).state("noweb",State::new);}
    private static final class State{int buffer;long impulseExemptUntil;Location lastSafe;}
}
