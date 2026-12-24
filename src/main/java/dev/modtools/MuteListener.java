package dev.modtools;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class MuteListener implements Listener {

    private final ModTools plugin;
    private final MuteManager mutes;

    public MuteListener(ModTools plugin, MuteManager mutes) {
        this.plugin = plugin;
        this.mutes = mutes;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        MuteManager.Mute mute = mutes.get(player.getUniqueId());
        if (mute == null) {
            return;
        }
        event.setCancelled(true);
        player.sendMessage(muteMessage(mute));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        MuteManager.Mute mute = mutes.get(player.getUniqueId());
        if (mute == null) {
            return;
        }
        String msg = event.getMessage();
        if (msg.startsWith("/")) {
            msg = msg.substring(1);
        }
        String label = msg.split(" ", 2)[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        Set<String> blocked = new HashSet<>();
        for (String s : plugin.getConfig().getStringList("mute.blocked-commands")) {
            blocked.add(s.toLowerCase(Locale.ROOT));
        }
        if (blocked.contains(label)) {
            event.setCancelled(true);
            player.sendMessage(muteMessage(mute));
        }
    }

    private net.kyori.adventure.text.Component muteMessage(MuteManager.Mute mute) {
        String reason = mute.reason().isBlank() ? "Kein Grund angegeben" : mute.reason();
        String duration = mute.permanent() ? "permanent" : "noch " + TimeUtil.format(mute.remaining());
        return Msg.err("Du bist gemutet (" + duration + "). Grund: " + reason);
    }
}
