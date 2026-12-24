package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MuteManager {

    public record Mute(UUID uuid, String name, long until, String reason, String by) {
        boolean permanent() {
            return until < 0;
        }

        boolean expired() {
            return until >= 0 && System.currentTimeMillis() >= until;
        }

        long remaining() {
            return until - System.currentTimeMillis();
        }
    }

    private final ModTools plugin;
    private final File file;
    private final Map<UUID, Mute> mutes = new ConcurrentHashMap<>();

    public MuteManager(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "mutes.yml");
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("mutes");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null) {
                continue;
            }
            try {
                UUID id = UUID.fromString(key);
                Mute m = new Mute(id, c.getString("name", key), c.getLong("until", -1L),
                        c.getString("reason", ""), c.getString("by", "?"));
                if (!m.expired()) {
                    mutes.put(id, m);
                }
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Mute m : mutes.values()) {
            String p = "mutes." + m.uuid();
            y.set(p + ".name", m.name());
            y.set(p + ".until", m.until());
            y.set(p + ".reason", m.reason());
            y.set(p + ".by", m.by());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("mutes.yml konnte nicht gespeichert werden: " + e.getMessage());
        }
    }

    /** Aktiven Mute holen; abgelaufene werden automatisch entfernt. */
    public Mute get(UUID id) {
        Mute m = mutes.get(id);
        if (m == null) {
            return null;
        }
        if (m.expired()) {
            if (mutes.remove(id, m)) {
                save();
            }
            return null;
        }
        return m;
    }

    public void add(Mute mute) {
        mutes.put(mute.uuid(), mute);
        save();
    }

    public Mute remove(UUID id) {
        Mute m = mutes.remove(id);
        if (m != null) {
            save();
        }
        return m;
    }

    public UUID idByName(String name) {
        for (Mute m : mutes.values()) {
            if (!m.expired() && m.name().equalsIgnoreCase(name)) {
                return m.uuid();
            }
        }
        return null;
    }

    public List<String> mutedNames(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return mutes.values().stream()
                .filter(m -> !m.expired())
                .map(Mute::name)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p))
                .toList();
    }

    /** Sucht einen Spieler (online oder offline) ohne Netzwerk-Abfrage. */
    public static OfflinePlayer findPlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            return cached;
        }
        for (OfflinePlayer o : Bukkit.getOfflinePlayers()) {
            if (name.equalsIgnoreCase(o.getName())) {
                return o;
            }
        }
        return null;
    }
}
