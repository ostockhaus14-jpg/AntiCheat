package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class AnchorAuraCheck extends CheckBase {
    public AnchorAuraCheck(AntiCheatPlugin plugin){super(plugin,"anchoraura");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||e.getBlockPlaced().getType()!=Material.RESPAWN_ANCHOR
                ||p.getWorld().getEnvironment()==World.Environment.NETHER)return;
        State s=state(p);s.stage=1;s.lastTick=Bukkit.getCurrentTick();s.anchor=e.getBlockPlaced().getLocation();s.switched=false;
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void interact(PlayerInteractEvent e){
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)||e.getAction()!=Action.RIGHT_CLICK_BLOCK||e.getClickedBlock()==null
                ||e.getClickedBlock().getType()!=Material.RESPAWN_ANCHOR
                ||p.getWorld().getEnvironment()==World.Environment.NETHER)return;
        State s=state(p);int tick=Bukkit.getCurrentTick();
        if(s.stage==0||tick-s.lastTick>plugin.num(checkName,"sequence-window-ticks",12)){s.reset();return;}
        Material item=e.getItem()==null?Material.AIR:e.getItem().getType();
        if(item==Material.GLOWSTONE){
            s.stage=2;s.lastTick=tick;return;
        }
        if(s.stage==2&&s.switched){
            s.streak++;
            if(s.streak>=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",3))){
                boolean cancel=flag(p,"repeated fast anchor place-charge-slot-switch-detonate sequence");
                if(cancel)e.setCancelled(true);
                s.streak=0;
            }
        }else s.streak=Math.max(0,s.streak-1);
        s.reset();
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void slot(PlayerItemHeldEvent e){
        State s=state(e.getPlayer());int tick=Bukkit.getCurrentTick();
        if(s.stage>0&&tick-s.lastTick<=plugin.num(checkName,"sequence-window-ticks",12)){
            s.switched=true;s.lastTick=tick;
        }
    }

    private State state(Player p){return plugin.data(p).state("anchoraura",State::new);}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("anchoraura");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("anchoraura");}
    private static final class State{
        int stage,streak,lastTick;boolean switched;org.bukkit.Location anchor;
        void reset(){stage=0;lastTick=0;switched=false;anchor=null;}
    }
}
