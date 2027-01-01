package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class NukerCheck extends CheckBase {
    public NukerCheck(AntiCheatPlugin plugin){super(plugin,"nuker");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void breakBlock(BlockBreakEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||p.getGameMode()==org.bukkit.GameMode.CREATIVE)return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("nuker",State::new);
        if(s.tick!=tick){s.tick=tick;s.broken=0;}
        s.broken++;
        boolean fastTool=p.getInventory().getItemInMainHand().getEnchantmentLevel(Enchantment.EFFICIENCY)>=5;
        boolean haste=p.hasPotionEffect(PotionEffectType.HASTE);
        boolean soft=e.getBlock().getType()==Material.DIRT||e.getBlock().getType()==Material.SAND
                ||e.getBlock().getType()==Material.GRAVEL||e.getBlock().getType().name().contains("LEAVES");
        if(s.broken>1&&!fastTool&&!haste&&!soft)s.multiBuffer++;else s.multiBuffer=Math.max(0,s.multiBuffer-1);
        if(s.multiBuffer>=Math.max(2,(int)plugin.num(checkName,"multi-break-buffer",3))){
            flag(p,"multiple distinct blocks broken in one server tick; count="+s.broken);
            s.multiBuffer=0;
        }

        Vector eye=p.getEyeLocation().toVector();
        Vector target=e.getBlock().getLocation().add(0.5,0.5,0.5).toVector();
        Vector direction=target.clone().subtract(eye);
        double distance=direction.length();
        if(distance>0.1){
            RayTraceResult hit=p.getWorld().rayTraceBlocks(p.getEyeLocation(),direction.normalize(),
                    Math.min(7.0,distance+0.15),FluidCollisionMode.NEVER,true);
            if(hit!=null&&hit.getHitBlock()!=null&&!hit.getHitBlock().equals(e.getBlock())){
                s.wallBuffer++;
                if(s.wallBuffer>=Math.max(2,(int)plugin.num(checkName,"wall-buffer",4))){
                    flag(p,"repeated mining with an occluding block between eyes and target");
                    s.wallBuffer=0;
                }
            }else s.wallBuffer=Math.max(0,s.wallBuffer-1);
        }
    }
    private static final class State{long tick=-1;int broken,multiBuffer,wallBuffer;}
}
