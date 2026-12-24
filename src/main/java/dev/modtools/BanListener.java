package dev.modtools;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public final class BanListener implements Listener {

    private final BanManager bans;

    public BanListener(BanManager bans) {
        this.bans = bans;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        BanManager.Ban ban = bans.get(event.getUniqueId());
        if (ban != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, BanManager.kickMessage(ban));
        }
    }
}
