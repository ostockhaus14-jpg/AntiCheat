package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class AnchorAuraCheck extends CheckBase {
    public AnchorAuraCheck(AntiCheatPlugin plugin){super(plugin,"anchoraura");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void interact(PlayerInteractEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||e.getAction()!=Action.RIGHT_CLICK_BLOCK||e.getClickedBlock()==null)return;
        Material block=e.getClickedBlock().getType(), item=e.getItem()==null?Material.AIR:e.getItem().getType();
        State s=state(p); int tick=Bukkit.getCurrentTick();
        if(block!=Material.RESPAWN_ANCHOR || p.getWorld().getEnvironment()==World.Environment.NETHER)return;
        if(item==Material.GLOWSTONE){
            if(s.stage==1 && tick-s.lastTick<=plugin.num(checkName,"sequence-window-ticks",12)) s.stage=2;
            else if(s.stage!=2) s.stage=0;
            s.lastTick=tick; s.anchor=e.getClickedBlock().getLocation();
        } else {
            if(s.stage>=2 && tick-s.lastTick<=plugin.num(checkName,"sequence-window-ticks",12)){
                s.streak++;
                if(s.streak>=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",3))){
                    flag(p,"repeated rapid respawn-anchor charge/detonate sequence");
                    s.streak=0;
                }
                s.stage=0;
            } else {
                s.stage=1;
                s.streak=Math.max(0,s.streak-1);
            }
            s.lastTick=tick; s.anchor=e.getClickedBlock().getLocation();
        }
    }
    @EventHandler public void slot(PlayerItemHeldEvent e){
        State s=state(e.getPlayer()); int tick=Bukkit.getCurrentTick();
        if(s.stage>0 && tick-s.lastTick<=plugin.num(checkName,"sequence-window-ticks",12)){s.stage=Math.min(2,s.stage+1);s.lastTick=tick;}
    }
    private State state(Player p){return plugin.data(p).state("anchoraura",State::new);}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("anchoraura");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("anchoraura");}
    private static final class State{int stage,streak,lastTick;org.bukkit.Location anchor;}
}
