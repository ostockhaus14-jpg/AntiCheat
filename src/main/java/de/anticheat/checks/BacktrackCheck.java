package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PacketTelemetry;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BacktrackCheck extends CheckBase {
    private final Map<UUID, ArrayDeque<PositionSample>> targetHistory = new ConcurrentHashMap<>();

    public BacktrackCheck(AntiCheatPlugin plugin){super(plugin,"backtrack");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void sample(PlayerMoveEvent e){
        Player moved=e.getPlayer();
        long tick=plugin.serverTick();
        ArrayDeque<PositionSample> history=targetHistory.computeIfAbsent(
                moved.getUniqueId(),ignored->new ArrayDeque<>());
        synchronized(history){
            PositionSample last=history.peekLast();
            if(last==null||last.tick()!=tick){
                history.addLast(new PositionSample(tick,moved.getLocation().clone().add(0,0.9,0)));
                while(!history.isEmpty()&&tick-history.peekFirst().tick()>10)history.removeFirst();
            }
        }

        if(!enabled(moved))return;
        State s=plugin.data(moved).state("backtrack",State::new);
        PacketTelemetry packets=plugin.data(moved).packets();
        double rtt=packets.latestRttMillis();
        if(rtt<0||!Double.isFinite(rtt)||tick-s.lastSampleTick<1)return;
        s.lastSampleTick=tick;
        s.pings.addLast(rtt);
        while(s.pings.size()>120)s.pings.removeFirst();

        // Learn baseline only outside recent combat, so combat spikes do not poison it.
        if(tick-s.lastCombatTick>60 && s.pings.size()>=20){
            double median=s.pings.stream().mapToDouble(Double::doubleValue).sorted()
                    .skip(s.pings.size()/2).findFirst().orElse(rtt);
            s.baseline=s.baseline<=0?median:s.baseline*0.95+median*0.05;
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hit(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||!(e.getEntity() instanceof Player target)
                ||!enabled(p)||networkUnstable(p))return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("backtrack",State::new);
        s.lastCombatTick=tick;
        double rtt=plugin.data(p).packets().latestRttMillis();
        if(s.baseline<=0||rtt<s.baseline+plugin.num(checkName,"ping-spike-ms",150.0))return;

        double current=p.getEyeLocation().distance(
                target.getBoundingBox().getCenter().toLocation(target.getWorld()));
        double reach=plugin.num(checkName,"reach-distance",4.2);
        if(current<=reach)return;

        ArrayDeque<PositionSample> history=targetHistory.get(target.getUniqueId());
        if(history==null)return;
        double bestHistorical=Double.MAX_VALUE;
        synchronized(history){
            for(PositionSample sample:history){
                if(tick-sample.tick()>10)continue;
                bestHistorical=Math.min(bestHistorical,p.getEyeLocation().distance(sample.location()));
            }
        }

        if(bestHistorical<=reach){
            s.evidence++;
            if(s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                flag(p,"measured RTT spike +"+Math.round(rtt-s.baseline)+"ms; current="
                        +String.format(java.util.Locale.ROOT,"%.2f",current)
                        +" historical="+String.format(java.util.Locale.ROOT,"%.2f",bestHistorical));
                s.evidence=0;
            }
        }else s.evidence=Math.max(0,s.evidence-1);
    }

    @EventHandler public void quit(PlayerQuitEvent e){
        targetHistory.remove(e.getPlayer().getUniqueId());
        plugin.data(e.getPlayer()).clearState("backtrack");
    }
    @EventHandler public void teleport(PlayerTeleportEvent e){
        targetHistory.remove(e.getPlayer().getUniqueId());
        plugin.data(e.getPlayer()).clearState("backtrack");
    }

    private record PositionSample(long tick, Location location){}
    private static final class State{
        final ArrayDeque<Double> pings=new ArrayDeque<>();
        long lastSampleTick=-1,lastCombatTick=-1000;
        double baseline;
        int evidence;
    }
}
