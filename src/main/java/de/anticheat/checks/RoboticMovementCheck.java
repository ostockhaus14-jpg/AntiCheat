package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.ArrayDeque;

public final class RoboticMovementCheck extends CheckBase {
    public RoboticMovementCheck(AntiCheatPlugin plugin){super(plugin,"roboticmovement");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(e.getTo()==null||!enabled(p)||networkUnstable(p)
                ||MovementCheckUtil.exempt(p,plugin))return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("robotic_movement_v2",State::new);
        if(s.lastTick==tick)return;s.lastTick=tick;
        if(e.getFrom().distanceSquared(e.getTo())<0.0004&&!e.hasChangedOrientation())return;
        double yaw=((e.getTo().getYaw()%360)+360)%360;
        double nearest=Math.rint(yaw/45.0)*45.0;
        double error=Math.abs(yaw-nearest);
        error=Math.min(error,360.0-error);
        s.gridSamples.addLast(error<=plugin.num(checkName,"grid-tolerance",0.03));
        while(s.gridSamples.size()>60)s.gridSamples.removeFirst();
        double turn=Math.abs(wrappedYawDelta(e.getFrom().getYaw(),e.getTo().getYaw()));
        boolean mining=tick-packetsLastDig(p)<=2;
        if((Math.abs(turn-45.0)<1.0||Math.abs(turn-90.0)<1.0)&&(mining||p.getVelocity().length()>0.05))s.snapTurns++;
        if(s.gridSamples.size()>=45){
            long locked=s.gridSamples.stream().filter(Boolean::booleanValue).count();
            double ratio=(double)locked/s.gridSamples.size();
            if(ratio>=plugin.num(checkName,"minimum-grid-ratio",0.95)&&s.snapTurns>=3){
                flag(p,"60-tick quantized yaw ratio="+ratio+" sharp-turns="+s.snapTurns);
                s.gridSamples.clear();s.snapTurns=0;
            }
        }
        if(s.gridSamples.size()==60)s.snapTurns=Math.max(0,s.snapTurns-1);
    }
    private long packetsLastDig(Player p){return plugin.data(p).packets().lastDigPacketTick();}
    private static final class State{long lastTick=-1;final ArrayDeque<Boolean> gridSamples=new ArrayDeque<>();int snapTurns;}
}
