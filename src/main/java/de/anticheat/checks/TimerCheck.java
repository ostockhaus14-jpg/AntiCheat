package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class TimerCheck extends CheckBase implements Runnable, Listener {
    public TimerCheck(AntiCheatPlugin plugin){super(plugin,"timer");}

    @Override
    public void run(){
        long tick=plugin.serverTick();
        for(Player p:Bukkit.getOnlinePlayers()){
            if(!enabled(p)||networkUnstable(p)||p.isGliding()||p.isRiptiding()||p.isInsideVehicle()
                    ||p.getAllowFlight()||p.isFlying())continue;
            PlayerData data=plugin.data(p);
            State s=data.state("timer_packet",State::new);
            if(s.lastTick==tick)continue;
            s.lastTick=tick;
            int current=data.packets().movementPackets(tick,1);
            int window=data.packets().movementPackets(tick,20);
            double maxRate=plugin.num(checkName,"max-movement-updates-per-second",24.0);
            double capacity=Math.max(2.0,plugin.num(checkName,"burst-allowance",4.0));
            s.balance=Math.min(capacity,s.balance+maxRate/20.0)-current;
            if(window>maxRate && s.balance < -plugin.num(checkName,"maximum-token-debt",1.0))s.overdraw++;
            else s.overdraw=Math.max(0,s.overdraw-1);
            if(s.overdraw>=Math.max(3,(int)plugin.num(checkName,"overdraw-buffer",6))){
                flag(p,"raw movement packet rate="+window+"/20 ticks token-debt="+String.format(java.util.Locale.ROOT,"%.2f",s.balance));
                s.overdraw=0;s.balance=capacity;
            }
        }
    }

    @EventHandler
    public void teleport(PlayerTeleportEvent e){
        plugin.data(e.getPlayer()).clearState("timer_packet");
    }

    private static final class State{long lastTick=-1;double balance=4.0;int overdraw;}
}
