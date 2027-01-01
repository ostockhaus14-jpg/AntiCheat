package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import de.anticheat.PacketTelemetry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class KillAuraMultiCheck extends CheckBase {
    public KillAuraMultiCheck(AntiCheatPlugin plugin){super(plugin,"killauramulti");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void attack(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p)||e.getCause()==EntityDamageByEntityEvent.DamageCause.ENTITY_SWEEP_ATTACK
                ||!enabled(p)||networkUnstable(p))return;
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("killaura_multi",State::new);
        UUID id=e.getEntity().getUniqueId();
        s.targets.entrySet().removeIf(entry->tick-entry.getValue()>3);
        s.targets.put(id,tick);
        boolean sameTick=s.targets.values().stream().filter(value->value==tick).count()>1;
        boolean rapidSwitch=s.targets.size()>=3 && s.lastTarget!=null && !s.lastTarget.equals(id);
        PacketTelemetry packets=plugin.data(p).packets();
        int packetTargets=packets.distinctAttackTargets(tick,3);
        boolean packetMultiTarget=packetTargets>=2;
        if((sameTick||rapidSwitch||packetMultiTarget)&&s.lastEvidenceTick!=tick){
            s.evidence++;
            s.lastEvidenceTick=tick;
        }else if(!sameTick&&!rapidSwitch&&!packetMultiTarget){
            s.evidence=Math.max(0,s.evidence-1);
        }
        s.lastTarget=id;
        if(s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
            flag(p,"multiple melee targets in 3-tick window; eventTargets="+s.targets.size()
                    +" packetTargets="+packetTargets+" sameTick="+sameTick);
            s.evidence=0;
        }
    }
    private static final class State { final Map<UUID,Long> targets=new LinkedHashMap<>(); UUID lastTarget; long lastEvidenceTick=-1; int evidence; }
}
