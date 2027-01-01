package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.block.Action;

public final class AutoConsumeCheck extends CheckBase {
    public AutoConsumeCheck(AntiCheatPlugin plugin){super(plugin,"autoconsume");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void start(PlayerInteractEvent e){
        Player p=e.getPlayer(); if(!enabled(p)||networkUnstable(p)||e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        Material m=e.getItem()==null?Material.AIR:e.getItem().getType();
        if(m.isEdible()||m==Material.POTION){State s=state(p);s.startTick=Bukkit.getCurrentTick();s.item=m;s.slot=p.getInventory().getHeldItemSlot();}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void consume(PlayerItemConsumeEvent e){
        Player p=e.getPlayer(); if(!enabled(p)||networkUnstable(p))return;
        State s=state(p); if(s.startTick==0)return;
        if(s.item==Material.DRIED_KELP){s.startTick=0;s.fastStreak=0;return;}
        int elapsed=Bukkit.getCurrentTick()-s.startTick;
        int vanilla=s.item==Material.DRIED_KELP?16:32;
        double tps=Math.max(10.0,Math.min(20.0,Bukkit.getTPS()[0]));
        int minimum=(int)Math.floor(vanilla*(plugin.num(checkName,"minimum-vanilla-ratio",0.70))*20.0/tps);
        if(elapsed>0 && elapsed<minimum){
            s.fastStreak++;
            if(s.fastStreak>=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",3))) {
                flag(p,"food consumed too quickly ticks="+elapsed+" expected-min="+minimum);
                s.fastStreak=0;
            }
        } else s.fastStreak=Math.max(0,s.fastStreak-1);
        s.startTick=0;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void potion(ProjectileLaunchEvent e){
        if(!(e.getEntity() instanceof ThrownPotion potion)||!(potion.getShooter() instanceof Player p)||!enabled(p)||networkUnstable(p))return;
        State s=state(p); int tick=Bukkit.getCurrentTick();
        if(s.lastSlotTick>0 && tick-s.lastSlotTick<=plugin.num(checkName,"quick-switch-window-ticks",2))s.potionStreak++;
        else s.potionStreak=Math.max(0,s.potionStreak-1);
        s.lastPotionTick=tick;
        if(s.potionStreak>=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",3))){flag(p,"repeated rapid splash-potion sequence");s.potionStreak=0;}
    }
    @EventHandler public void slot(PlayerItemHeldEvent e){State s=state(e.getPlayer());s.lastSlotTick=Bukkit.getCurrentTick();}
    private State state(Player p){return plugin.data(p).state("autoconsume",State::new);}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("autoconsume");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("autoconsume");}
    private static final class State{int startTick,lastSlotTick,lastPotionTick,fastStreak,potionStreak,slot;Material item=Material.AIR;}
}
