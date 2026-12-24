package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BanManager {

    public record Ban(UUID uuid, String name, long until, String reason, String by) {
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
    private final Map<UUID, Ban> bans = new ConcurrentHashMap<>();

    public BanManager(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "bans.yml");
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("bans");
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
                Ban b = new Ban(id, c.getString("name", key), c.getLong("until", -1L),
                        c.getString("reason", ""), c.getString("by", "?"));
                if (!b.expired()) {
                    bans.put(id, b);
                }
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Ban b : bans.values()) {
            String p = "bans." + b.uuid();
            y.set(p + ".name", b.name());
            y.set(p + ".until", b.until());
            y.set(p + ".reason", b.reason());
            y.set(p + ".by", b.by());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("bans.yml konnte nicht gespeichert werden: " + e.getMessage());
        }
    }

    /** Aktiven Ban holen; abgelaufene werden automatisch entfernt. */
    public Ban get(UUID id) {
        Ban b = bans.get(id);
        if (b == null) {
            return null;
        }
        if (b.expired()) {
            if (bans.remove(id, b)) {
                save();
            }
            return null;
        }
        return b;
    }

    public void add(Ban ban) {
        bans.put(ban.uuid(), ban);
        save();
    }

    public Ban remove(UUID id) {
        Ban b = bans.remove(id);
        if (b != null) {
            save();
        }
        return b;
    }

    public UUID idByName(String name) {
        for (Ban b : bans.values()) {
            if (!b.expired() && b.name().equalsIgnoreCase(name)) {
                return b.uuid();
            }
        }
        return null;
    }

    public List<String> bannedNames(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return bans.values().stream()
                .filter(b -> !b.expired())
                .map(Ban::name)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p))
                .toList();
    }

    /** Text, der dem gebannten Spieler beim Kick / Login angezeigt wird. */
    static Component kickMessage(Ban b) {
        String reason = b.reason().isBlank() ? "Kein Grund angegeben" : b.reason();
        String duration = b.permanent() ? "Permanent" : "Noch " + TimeUtil.format(b.remaining());
        return Component.text("Du wurdest vom Server gebannt.", NamedTextColor.RED)
                .appendNewline().appendNewline()
                .append(Component.text("Grund: ", NamedTextColor.GRAY))
                .append(Component.text(reason, NamedTextColor.WHITE))
                .appendNewline()
                .append(Component.text("Dauer: ", NamedTextColor.GRAY))
                .append(Component.text(duration, NamedTextColor.WHITE));
    }
}
