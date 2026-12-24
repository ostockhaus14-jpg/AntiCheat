package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verwaltet eingefrorene Spieler. Der Freeze bleibt auch nach Disconnect/Neustart bestehen
 * (frozen.yml), damit man ihm nicht durch Ausloggen entkommt.
 */
public final class FreezeManager {

    private static final float DEFAULT_WALK_SPEED = 0.2f;
    private static final float DEFAULT_FLY_SPEED = 0.1f;

    private final ModTools plugin;
    private final File file;
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public FreezeManager(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "frozen.yml");
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String s : y.getStringList("frozen")) {
            try {
                frozen.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> list = new ArrayList<>();
        for (UUID id : frozen) {
            list.add(id.toString());
        }
        y.set("frozen", list);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("frozen.yml konnte nicht gespeichert werden: " + e.getMessage());
        }
    }

    /** Startet die regelmäßige Hinweis-Anzeige und wendet den Freeze auf Online-Spieler an. */
    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isFrozen(p.getUniqueId())) {
                apply(p);
            }
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::remind, 20L, 20L);
    }

    private void remind() {
        for (UUID id : frozen) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.sendActionBar(Component.text("Du bist eingefroren - Chat und Voicechat sind erlaubt.",
                        NamedTextColor.RED));
            }
        }
    }

    public boolean isFrozen(UUID id) {
        return frozen.contains(id);
    }

    public void freeze(Player p) {
        frozen.add(p.getUniqueId());
        save();
        apply(p);
    }

    public void unfreeze(UUID id) {
        if (frozen.remove(id)) {
            save();
        }
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            restore(p);
        }
    }

    /** Sperrt Laufen, Fliegen und Springen. */
    public void apply(Player p) {
        p.leaveVehicle();
        p.setSprinting(false);
        p.setWalkSpeed(0f);
        p.setFlySpeed(0f);
        AttributeInstance jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) {
            jump.setBaseValue(0.0);
        }
    }

    /** Stellt Geschwindigkeit und Sprungkraft wieder her. */
    public void restore(Player p) {
        p.setWalkSpeed(DEFAULT_WALK_SPEED);
        p.setFlySpeed(DEFAULT_FLY_SPEED);
        AttributeInstance jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) {
            jump.setBaseValue(jump.getDefaultValue());
        }
    }

    public List<String> frozenNames(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (UUID id : frozen) {
            String n = Bukkit.getOfflinePlayer(id).getName();
            if (n != null && n.toLowerCase(Locale.ROOT).startsWith(p)) {
                names.add(n);
            }
        }
        return names;
    }
}
