package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;

public final class AutoToolCheck extends CheckBase {
    public AutoToolCheck(AntiCheatPlugin plugin){super(plugin,"autotool");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void slot(PlayerItemHeldEvent e){
        Player p=e.getPlayer();
        if(!enabled(p))return;
        State s=plugin.data(p).state("autotool",State::new);
        s.slotTick=plugin.serverTick();s.slot=e.getNewSlot();
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void damage(BlockDamageEvent e){check(e.getPlayer(),e.getBlock().getType());}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void breakBlock(BlockBreakEvent e){check(e.getPlayer(),e.getBlock().getType());}

    private void check(Player p,Material type){
        if(!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin))return;
        State s=plugin.data(p).state("autotool",State::new);
        long age=plugin.serverTick()-s.slotTick;
        if(age>=0&&age<=plugin.num(checkName,"slot-change-window-ticks",1)
                &&s.slot==p.getInventory().getHeldItemSlot()){
            s.evidence++;
            if(s.lastBlock!=null&&s.lastBlock!=type)s.variedBlocks++;
        }else s.evidence=Math.max(0,s.evidence-1);
        s.lastBlock=type;
        if(s.evidence>=Math.max(4,(int)plugin.num(checkName,"buffer",6))
                &&s.variedBlocks>=Math.max(2,(int)plugin.num(checkName,"different-block-types",3))){
            flag(p,"repeated immediate hotbar swap preceding block damage across multiple block types");
            s.evidence=0;s.variedBlocks=0;
        }
    }
    private static final class State{long slotTick=-100;int slot=-1,evidence,variedBlocks;Material lastBlock;}
}
