package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class FastBowCheck extends CheckBase {
    public FastBowCheck(AntiCheatPlugin plugin){super(plugin,"fastbow");}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void start(PlayerInteractEvent e){
        Player p=e.getPlayer();if(!enabled(p)||networkUnstable(p)||e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        Material m=e.getItem()==null?Material.AIR:e.getItem().getType();if(m==Material.BOW){State s=state(p);s.bowStart=Bukkit.getCurrentTick();}
        if(m==Material.SHIELD){State s=state(p);s.shieldLowerTick=-1;}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void trackShieldLower(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(!enabled(p))return;
        State s=state(p);
        boolean blocking=p.isBlocking();
        if(s.wasBlocking && !blocking)s.shieldLowerTick=Bukkit.getCurrentTick();
        s.wasBlocking=blocking;
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void launch(ProjectileLaunchEvent e){
        if(!(e.getEntity() instanceof AbstractArrow)||!(e.getEntity().getShooter() instanceof Player p)||!enabled(p)||networkUnstable(p))return;
        State s=state(p);if(s.bowStart<=0)return;int elapsed=Bukkit.getCurrentTick()-s.bowStart;
        int minimum=Math.max(3,(int)plugin.num(checkName,"minimum-bow-charge-ticks",20));
        if(elapsed<minimum){s.fastBowStreak++;if(s.fastBowStreak>=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",3))){flag(p,"bow projectile launched after only "+elapsed+" ticks");s.fastBowStreak=0;}}
        else s.fastBowStreak=Math.max(0,s.fastBowStreak-1);
        s.bowStart=0;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hit(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!enabled(p)||networkUnstable(p))return;
        State s=state(p);int tick=Bukkit.getCurrentTick();
        if(s.shieldLowerTick>0&&tick-s.shieldLowerTick<=plugin.num(checkName,"shield-attack-window-ticks",5)){
            s.shieldHits++;if(s.shieldHits>=Math.max(2,(int)plugin.num(checkName,"shield-evidence-buffer",3))){boolean cancel=flag(p,"repeated attack immediately after shield lowering");if(cancel)e.setCancelled(true);s.shieldHits=0;}
        }else s.shieldHits=Math.max(0,s.shieldHits-1);
        s.shieldLowerTick=0;
    }
    private State state(Player p){return plugin.data(p).state("fastbow",State::new);}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("fastbow");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("fastbow");}
    private static final class State{int bowStart,shieldLowerTick,fastBowStreak,shieldHits;boolean wasBlocking;}
}
