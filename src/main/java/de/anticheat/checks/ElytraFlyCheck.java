package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;

public final class ElytraFlyCheck extends CheckBase {
    public ElytraFlyCheck(AntiCheatPlugin plugin){super(plugin,"elytrafly");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void useBoost(PlayerInteractEvent e){
        Player p=e.getPlayer();
        if(!enabled(p))return;
        if(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        var item=e.getItem();
        if(item==null)return;
        Material type=item.getType();
        if(type==Material.FIREWORK_ROCKET||type==Material.WIND_CHARGE
                ||(type==Material.TRIDENT&&item.getEnchantments().keySet().stream()
                .anyMatch(enchantment->enchantment.getKey().getKey().equals("riptide")))){
            plugin.data(p).state("elytra_fly",State::new).boostUntil=plugin.serverTick()+50;
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p))return;
        State s=plugin.data(p).state("elytra_fly",State::new);
        long tick=plugin.serverTick();
        if(s.lastTick==tick)return;
        s.lastTick=tick;
        if(!p.isGliding()){
            s.glideTicks=0;s.upTicks=0;s.levelTicks=0;s.lastY=e.getTo()==null?e.getFrom().getY():e.getTo().getY();return;
        }
        var to=e.getTo();
        if(to==null)return;
        if(tick<=s.boostUntil || tick<=plugin.data(p).impulseExemptUntilTick
                ||p.getWorld().getBlockAt(to).getType()==Material.BUBBLE_COLUMN){
            s.glideTicks=0;s.upTicks=0;s.levelTicks=0;s.lastY=to.getY();return;
        }
        double dy=to.getY()-e.getFrom().getY();
        double horizontal=Math.hypot(to.getX()-e.getFrom().getX(),to.getZ()-e.getFrom().getZ());
        s.glideTicks++;
        if(dy>0.015)s.upTicks++;else s.upTicks=Math.max(0,s.upTicks-1);
        if(dy>=-0.015)s.levelTicks++;else s.levelTicks=0;
        if(s.glideTicks>=20 && (s.upTicks>=20 || (s.levelTicks>=30 && horizontal>0.10))){
            s.evidence++;
            if(s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                flag(p,"unboosted elytra climb/hover ticks="+s.glideTicks+" up="+s.upTicks+" level="+s.levelTicks);
                s.evidence=0;s.glideTicks=0;s.upTicks=0;s.levelTicks=0;
            }
        }
        s.lastY=to.getY();
    }

    private static final class State{long lastTick=-1,boostUntil=-1;int glideTicks,upTicks,levelTicks,evidence;double lastY;}
}
