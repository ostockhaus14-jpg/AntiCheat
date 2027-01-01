package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PacketTelemetry;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;

public final class BlinkCheck extends CheckBase {
    public BlinkCheck(AntiCheatPlugin plugin){super(plugin,"blink");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(e.getTo()==null||!enabled(p)||!stableTps()||networkUnstablePingOnly(p)
                ||MovementCheckUtil.exempt(p,plugin))return;
        PacketTelemetry packets=plugin.data(p).packets();
        long gap=packets.lastPositionGapTicks();
        double distance=e.getFrom().distance(e.getTo());
        State s=plugin.data(p).state("blink",State::new);
        boolean wasActive=s.lastActiveTick>0&&plugin.serverTick()-s.lastActiveTick>=plugin.num(checkName,"minimum-idle-active-ticks",30);
        if(gap>plugin.num(checkName,"idle-ticks",30)&&distance>plugin.num(checkName,"jump-distance",4.0)&&wasActive){
            if(++s.buffer>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                flag(p,"movement packet gap="+gap+" ticks; position delta="+distance);
                s.buffer=0;
            }
        }else s.buffer=Math.max(0,s.buffer-1);
        if(distance>0.12)s.lastActiveTick=plugin.serverTick();
    }

    private boolean stableTps(){
        double[] tps=Bukkit.getTPS();
        return tps.length>0&&Double.isFinite(tps[0])&&tps[0]>=19.0;
    }
    private boolean networkUnstablePingOnly(Player p){return p.getPing()>plugin.num(checkName,"max-ping-ms",250);}
    private static final class State{long lastActiveTick=-1;int buffer;}
}
