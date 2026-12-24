package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Merkt sich, mit welchen IPs sich welcher Account angemeldet hat (iplog.yml)
 * und welche IPs als VPN/Proxy erkannt wurden.
 * VPN-IPs werden beim Zweitaccount-Abgleich ignoriert, weil sich dort fremde Spieler
 * dieselbe IP teilen. Daten gibt es nur ab Installation des Plugins.
 */
public final class IpLog {

    public static final class Entry {
        volatile String name;
        volatile long last;
        final Set<String> ips = ConcurrentHashMap.newKeySet();
    }

    public record Alt(UUID uuid, String name, int sharedIps) {
    }

    private final ModTools plugin;
    private final File file;
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private final Set<String> vpnIps = ConcurrentHashMap.newKeySet();

    public IpLog(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "iplog.yml");
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        vpnIps.addAll(y.getStringList("vpn-ips"));
        ConfigurationSection sec = y.getConfigurationSection("players");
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
                Entry e = new Entry();
                e.name = c.getString("name", key);
                e.last = c.getLong("last", 0L);
                e.ips.addAll(c.getStringList("ips"));
                entries.put(id, e);
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("vpn-ips", new ArrayList<>(vpnIps));
        for (Map.Entry<UUID, Entry> me : entries.entrySet()) {
            String p = "players." + me.getKey();
            Entry e = me.getValue();
            y.set(p + ".name", e.name);
            y.set(p + ".last", e.last);
            y.set(p + ".ips", new ArrayList<>(e.ips));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("iplog.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    private void saveAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::save);
    }

    public void record(UUID id, String name, String ip) {
        Entry e = entries.computeIfAbsent(id, k -> new Entry());
        e.name = name;
        e.last = System.currentTimeMillis();
        e.ips.add(ip);
        saveAsync();
    }

    /** Markiert eine IP als VPN/Proxy (true) bzw. hebt die Markierung auf (false). */
    public void setVpn(String ip, boolean vpn) {
        boolean changed = vpn ? vpnIps.add(ip) : vpnIps.remove(ip);
        if (changed) {
            saveAsync();
        }
    }

    public boolean isVpn(String ip) {
        return vpnIps.contains(ip);
    }

    public Set<String> ips(UUID id) {
        Entry e = entries.get(id);
        return e == null ? Collections.emptySet() : Set.copyOf(e.ips);
    }

    /** Alle anderen Accounts, die mindestens eine Nicht-VPN-IP mit dem Spieler teilen. */
    public List<Alt> alts(UUID id) {
        Set<String> mine = new HashSet<>(ips(id));
        mine.removeIf(vpnIps::contains);
        List<Alt> result = new ArrayList<>();
        if (mine.isEmpty()) {
            return result;
        }
        for (Map.Entry<UUID, Entry> me : entries.entrySet()) {
            if (me.getKey().equals(id)) {
                continue;
            }
            int shared = 0;
            for (String ip : me.getValue().ips) {
                if (mine.contains(ip)) {
                    shared++;
                }
            }
            if (shared > 0) {
                result.add(new Alt(me.getKey(), me.getValue().name, shared));
            }
        }
        result.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return result;
    }
}
