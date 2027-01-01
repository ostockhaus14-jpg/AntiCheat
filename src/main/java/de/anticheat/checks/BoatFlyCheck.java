package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class BoatFlyCheck extends CheckBase {
    public BoatFlyCheck(AntiCheatPlugin plugin){super(plugin,"boatfly");}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(VehicleMoveEvent e){
        Entity vehicle=e.getVehicle();Player p=vehicle.getPassengers().stream().filter(x->x instanceof Player).map(x->(Player)x).findFirst().orElse(null);
        if(p==null||!enabled(p)||networkUnstable(p)||!isSupported(vehicle)||p.isFlying()
                ||plugin.serverTick()<=plugin.data(p).impulseExemptUntilTick)return;
        Location a=e.getFrom(),b=e.getTo();if(!a.getWorld().equals(b.getWorld()))return;
        State s=plugin.data(p).state("boatfly",State::new);long tick=plugin.serverTick();
        double dy=b.getY()-a.getY();boolean liquid=p.isInWater()||p.isInLava()||nearBubble(b)||nearSlime(b)||nearPiston(b);
        if(liquid||dy<=0.015){s.ticks=0;s.lastY=b.getY();return;}
        if(s.lastTick!=tick){s.ticks++;s.lastTick=tick;}
        s.lastY=b.getY();
        if(s.ticks>=Math.max(8,(int)plugin.num(checkName,"ascending-ticks",10))){
            boolean setback=flag(p,"vehicle sustained unsupported ascent ticks="+s.ticks);
            if(setback){vehicle.eject();vehicle.teleport(a);}
            s.ticks=0;
        }
    }
    private static boolean isSupported(Entity e){String n=e.getType().name();return n.contains("BOAT")||n.contains("MINECART")||n.equals("HORSE")||n.equals("STRIDER");}
    private static boolean nearBubble(Location l){for(int y=0;y<=1;y++)if(l.clone().add(0,y,0).getBlock().getType()==Material.BUBBLE_COLUMN)return true;return false;}
    private static boolean nearSlime(Location l){return l.clone().subtract(0,1,0).getBlock().getType()==Material.SLIME_BLOCK;}
    private static boolean nearPiston(Location l){Material m=l.clone().subtract(0,1,0).getBlock().getType();return m==Material.PISTON||m==Material.STICKY_PISTON;}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("boatfly");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("boatfly");}
    private static final class State{int ticks;long lastTick=-1;double lastY;}
}
