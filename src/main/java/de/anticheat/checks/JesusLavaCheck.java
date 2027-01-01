package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffectType;

public final class JesusLavaCheck extends CheckBase {
    public JesusLavaCheck(AntiCheatPlugin plugin){super(plugin,"jesuslava");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||p.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)
                ||MovementCheckUtil.hasFrostWalker(p)||MovementCheckUtil.hasDepthStrider(p))return;
        Material below=e.getTo().clone().subtract(0,0.1,0).getBlock().getType();
        Material feet=e.getTo().getBlock().getType();
        boolean fluid=below==Material.WATER||below==Material.LAVA||feet==Material.WATER||feet==Material.LAVA;
        if(!fluid)return;
        Material under=e.getTo().clone().subtract(0,0.6,0).getBlock().getType();
        if(under==Material.LILY_PAD||p.isInsideVehicle())return;
        double dy=Math.abs(e.getTo().getY()-e.getFrom().getY());
        double dx=e.getTo().getX()-e.getFrom().getX(),dz=e.getTo().getZ()-e.getFrom().getZ();
        State s=plugin.data(p).state("jesus_lava",State::new);
        if(dy<plugin.num(checkName,"vertical-tolerance",0.005)
                &&Math.hypot(dx,dz)>plugin.num(checkName,"minimum-horizontal",0.06))s.streak++;
        else s.streak=Math.max(0,s.streak-1);
        if(s.streak>=Math.max(8,(int)plugin.num(checkName,"buffer",12))){
            flag(p,"zero-bobbing movement across "+below+" surface; ticks="+s.streak);
            s.streak=0;
        }
    }
    private static final class State{int streak;}
}
