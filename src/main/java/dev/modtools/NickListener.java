package dev.modtools;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public final class NickListener implements Listener {

    private final ModTools plugin;
    private final NickManager nicks;

    public NickListener(ModTools plugin, NickManager nicks) {
        this.plugin = plugin;
        this.nicks = nicks;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();

        // Trägt ein anderer genau den Namen des Beitretenden als Nick? -> der bekommt einen neuen Nick
        nicks.checkCollisions(p);

        UUID id = p.getUniqueId();
        if (nicks.isNicked(id)) {
            nicks.rememberOriginal(p);
            // Beitrittsmeldung im Vanilla-Stil mit dem Nick statt dem echten Namen
            event.joinMessage(Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW,
                    Component.text(nicks.nickName(id))));
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    nicks.restoreOnJoin(p);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        String nick = nicks.nickName(p.getUniqueId());
        if (nick != null) {
            event.quitMessage(Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW,
                    Component.text(nick)));
        }
        nicks.forget(p.getUniqueId());
    }

    /** Chat im normalen Vanilla-Format "<Nick> Nachricht", ohne Rang/Prefix. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String nick = nicks.nickName(event.getPlayer().getUniqueId());
        if (nick == null) {
            return;
        }
        event.renderer(ChatRenderer.viewerUnaware((source, sourceDisplayName, message) ->
                Component.translatable("chat.type.text", Component.text(nick), message)));
    }
}
