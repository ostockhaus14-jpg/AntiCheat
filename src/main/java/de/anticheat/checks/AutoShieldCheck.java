package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public final class AutoShieldCheck extends CheckBase {
    public AutoShieldCheck(AntiCheatPlugin plugin){super(plugin,"autoshield");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void interact(PlayerInteractEvent e){
        Player p=e.getPlayer();
        if(!enabled(p))return;
        if(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK){
            if(p.getInventory().getItemInOffHand().getType()==Material.SHIELD
                    ||p.getInventory().getItemInMainHand().getType()==Material.SHIELD){
                State s=plugin.data(p).state("autoshield",State::new);
                s.raiseTick=plugin.serverTick();
            }
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void attack(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!enabled(p)||networkUnstable(p))return;
        State s=plugin.data(p).state("autoshield",State::new);
        long tick=plugin.serverTick();
        if(p.isBlocking() && tick-s.raiseTick<=plugin.num(checkName,"transition-grace-ticks",2)){
            s.evidence++;
            if(s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",4))){
                flag(p,"repeated melee damage while shield state remained active");
                s.evidence=0;
            }
        }else s.evidence=Math.max(0,s.evidence-1);
    }
    private static final class State{long raiseTick=-100;int evidence;}
}
