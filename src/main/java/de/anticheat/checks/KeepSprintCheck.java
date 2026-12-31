package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class KeepSprintCheck extends CheckBase {
    public KeepSprintCheck(AntiCheatPlugin plugin){super(plugin,"keepsprint");}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hit(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!enabled(p)||networkUnstable(p)||!p.isSprinting())return;
        State s=state(p);int tick=Bukkit.getCurrentTick();
        if(s.lastHitTick>0&&tick-s.lastHitTick<=plugin.num(checkName,"hit-window-ticks",8)){
            double speed=Math.hypot(p.getVelocity().getX(),p.getVelocity().getZ());
            if(speed>=plugin.num(checkName,"minimum-sprint-speed",0.18))s.streak++;else s.streak=0;
            if(s.streak>=Math.max(4,(int)plugin.num(checkName,"evidence-buffer",8))){
                flag(p,"repeated sprint melee hits without observed momentum loss speed="+speed);s.streak=0;
            }
        } else s.streak=0;
        s.lastHitTick=tick;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void sprint(PlayerToggleSprintEvent e){
        Player p=e.getPlayer();if(!enabled(p)||networkUnstable(p))return;
        State s=state(p);int tick=Bukkit.getCurrentTick();
        if(s.lastToggleTick>0){int interval=tick-s.lastToggleTick;if(interval==s.previousInterval&&interval<=plugin.num(checkName,"maximum-repeat-interval-ticks",4))s.repeat++;else s.repeat=0;s.previousInterval=interval;}
        s.lastToggleTick=tick;
        if(s.repeat>=Math.max(3,(int)plugin.num(checkName,"toggle-repeat-buffer",5))){flag(p,"repeated identical sprint-toggle intervals ticks="+s.previousInterval);s.repeat=0;}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void velocity(PlayerVelocityEvent e){State s=state(e.getPlayer());s.streak=0;s.lastHitTick=0;}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("keepsprint");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("keepsprint");}
    private State state(Player p){return plugin.data(p).state("keepsprint",State::new);}
    private static final class State{int lastHitTick,lastToggleTick,previousInterval,repeat,streak;}
}
