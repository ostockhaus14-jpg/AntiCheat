package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.ArrayDeque;
import java.util.Deque;

/** Tick-window placement rate detector; multi-place structures count as one action. */
public final class FastPlaceCheck extends CheckBase {
    public FastPlaceCheck(AntiCheatPlugin plugin){super(plugin,"fastplace");}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onPlace(BlockPlaceEvent event){
        if(event instanceof BlockMultiPlaceEvent)return;
        var p=event.getPlayer();
        if(!enabled(p)||p.getGameMode()==GameMode.CREATIVE||networkUnstable(p)
                ||MovementCheckUtil.exempt(p,plugin))return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("fastplace_tick",State::new);
        while(!s.ticks.isEmpty()&&tick-s.ticks.peekFirst()>10)s.ticks.removeFirst();
        s.ticks.addLast(tick);
        if(s.lastTick==tick)s.sameTick++;else{s.lastTick=tick;s.sameTick=1;}
        if(s.sameTick>1)s.sameTickViolations++;
        if(s.ticks.size()>10)s.windowViolations++;
        if(s.sameTickViolations>=3||s.windowViolations>=3){
            boolean cancel=flag(p,"rapid placements within 10-tick window="+s.ticks.size()
                    +" same-tick-actions="+s.sameTickViolations);
            if(cancel)event.setCancelled(true);
            s.sameTickViolations=0;s.windowViolations=0;s.ticks.clear();
        }
    }

    private static final class State{
        final Deque<Long> ticks=new ArrayDeque<>();
        long lastTick=-1;
        int sameTick=0,sameTickViolations,windowViolations;
    }
}
