package dev.modtools;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anbindung an Simple Voice Chat: Mikrofon-Pakete gemuteter Spieler werden verworfen.
 * Empfangen (Hören) bleibt unverändert möglich.
 */
public final class VoicechatIntegration implements VoicechatPlugin {

    private final ModTools plugin;
    private final MuteManager mutes;
    private final Map<UUID, Long> lastNotice = new ConcurrentHashMap<>();

    private VoicechatIntegration(ModTools plugin, MuteManager mutes) {
        this.plugin = plugin;
        this.mutes = mutes;
    }

    /** Wird nur aufgerufen, wenn das Voicechat-Plugin installiert ist. */
    static void register(ModTools plugin, MuteManager mutes) {
        BukkitVoicechatService service = Bukkit.getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            plugin.getLogger().warning("Voicechat-Service nicht verfügbar.");
            return;
        }
        service.registerPlugin(new VoicechatIntegration(plugin, mutes));
    }

    @Override
    public String getPluginId() {
        return "modtools";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        if (!plugin.getConfig().getBoolean("mute.voicechat", true)) {
            return;
        }
        VoicechatConnection connection = event.getSenderConnection();
        if (connection == null) {
            return;
        }
        UUID uuid = connection.getPlayer().getUuid();
        if (mutes.get(uuid) == null) {
            return;
        }

        event.cancel();

        // Hinweis höchstens alle 5 Sekunden, auf dem Haupt-Thread senden
        long now = System.currentTimeMillis();
        Long last = lastNotice.get(uuid);
        if (last == null || now - last > 5000) {
            lastNotice.put(uuid, now);
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) {
                    p.sendActionBar(Msg.err("Du bist gemutet und kannst nicht sprechen."));
                }
            });
        }
    }
}
