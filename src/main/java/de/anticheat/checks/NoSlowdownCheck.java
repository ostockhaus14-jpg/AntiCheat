package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

public final class NoSlowdownCheck extends CheckBase {
    public NoSlowdownCheck(AntiCheatPlugin plugin){super(plugin,"noslowdown");}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer(); Location a=e.getFrom(),b=e.getTo();
        if(b==null||!enabled(p)||networkUnstable(p)||p.isInsideVehicle()||p.isFlying()||p.isGliding()||p.isRiptiding()
                ||p.isInWater()||p.isInLava()||MovementCheckUtil.hasSoulSpeed(p)
                ||MovementCheckUtil.hasSwiftSneak(p)) {reset(p);return;}
        Material held=p.getInventory().getItemInMainHand().getType(),off=p.getInventory().getItemInOffHand().getType();
        boolean using=p.isBlocking()||p.isHandRaised();
        if(!using||(!isUseItem(held)&&!isUseItem(off))){reset(p);return;}
        State s=state(p); long tick=plugin.serverTick(); if(s.tick==tick)return;s.tick=tick;
        double dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ(),speed=Math.hypot(dx,dz);
        if(speed>plugin.num(checkName,"max-using-speed-per-move",0.19)){s.buffer++;}else s.buffer=Math.max(0,s.buffer-1);
        if(s.buffer>=Math.max(3,(int)plugin.num(checkName,"buffer",5))){
            boolean setback=flag(p,String.format(java.util.Locale.ROOT,"movement while using item %.3f",speed));
            if(setback&&s.lastSafe!=null)e.setTo(s.lastSafe.clone());
            s.buffer=0;
        } else if(speed<plugin.num(checkName,"max-using-speed-per-move",0.19))s.lastSafe=b.clone();
    }
    private static boolean isUseItem(Material m){return m==Material.SHIELD||m==Material.BOW||m==Material.CROSSBOW||m.isEdible()||m==Material.POTION;}
    private void reset(Player p){State s=state(p);s.buffer=0;s.lastSafe=p.getLocation().clone();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void velocity(PlayerVelocityEvent e){reset(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("noslowdown");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("noslowdown");}
    private State state(Player p){return plugin.data(p).state("noslowdown",State::new);}
    private static final class State{int buffer;long tick=-1L;Location lastSafe;}
}
