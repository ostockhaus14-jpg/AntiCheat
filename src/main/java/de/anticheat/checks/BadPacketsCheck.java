package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Main-thread consumer for impossible values rejected by PacketTelemetryListener. */
public final class BadPacketsCheck extends CheckBase implements Runnable {
    public BadPacketsCheck(AntiCheatPlugin plugin){super(plugin,"badpackets");}

    @Override
    public void run(){
        if(!plugin.enabled(checkName))return;
        for(Player p:Bukkit.getOnlinePlayers()){
            if(!enabled(p))continue;
            String reason=plugin.data(p).packets().consumeBadPacket();
            if(reason!=null)flag(p,reason);
        }
    }
}
