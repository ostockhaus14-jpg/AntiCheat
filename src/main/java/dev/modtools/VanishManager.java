package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Vanish (Stufe 1, Recht vanish.use) und Supervanish (Stufe 2, Recht supervanish.use).
 * Wer das Recht der jeweiligen Stufe hat, kann Spieler dieser Stufe sehen, alle anderen nicht.
 * Der Zustand wird dauerhaft gespeichert und ständig neu durchgesetzt, damit kein Bug
 * (Gamemode-Wechsel, Weltwechsel, Respawn, andere Plugins ...) den Spieler sichtbar macht.
 */
public final class VanishManager {

    public enum Level {
        NONE("", "", ""),
        VANISH("Vanish", "vanish.use", "vanish"),
        SUPER("Supervanish", "supervanish.use", "supervanish");

        final String display;
        final String permission;
        final String command;

        Level(String display, String permission, String command) {
            this.display = display;
            this.permission = permission;
            this.command = command;
        }
    }

    private static volatile VanishManager instance;

    private final ModTools plugin;
    private final File file;
    private final Map<UUID, Level> levels = new ConcurrentHashMap<>();
    /** Vanish-Spieler, die gerade online sind (thread-sicher, für die Serverliste). */
    private final Set<UUID> onlineVanished = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Integer> missingPermission = new ConcurrentHashMap<>();
    private int tickCount;
    /** Fallschutz (bis Zeitpunkt in ms) nach dem Verlassen von Vanish in der Luft. */
    private final Map<UUID, Long> fallProtection = new ConcurrentHashMap<>();

    public VanishManager(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "vanished.yml");
        instance = this;
    }

    // ---------- Speicher ----------

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("vanished");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            try {
                int lvl = sec.getInt(key, 0);
                if (lvl == 1) {
                    levels.put(UUID.fromString(key), Level.VANISH);
                } else if (lvl == 2) {
                    levels.put(UUID.fromString(key), Level.SUPER);
                }
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Level> e : levels.entrySet()) {
            y.set("vanished." + e.getKey(), e.getValue() == Level.SUPER ? 2 : 1);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("vanished.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    // ---------- Abfragen ----------

    public Level level(UUID id) {
        return levels.getOrDefault(id, Level.NONE);
    }

    public Set<UUID> onlineVanishedIds() {
        return onlineVanished;
    }

    /** Darf der Betrachter den Ziel-Spieler sehen? */
    public boolean shouldSee(Player viewer, Player target) {
        Level l = level(target.getUniqueId());
        if (l == Level.NONE || viewer.equals(target)) {
            return true;
        }
        return viewer.hasPermission(l.permission);
    }

    /** Für Befehle: Spieler, die der Absender nicht sehen darf, gelten als nicht online. */
    public static boolean canSee(CommandSender sender, Player target) {
        VanishManager m = instance;
        if (m == null || !(sender instanceof Player viewer)) {
            return true;
        }
        return m.shouldSee(viewer, target);
    }

    // ---------- Start / Dauerschleife ----------

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (level(p.getUniqueId()) != Level.NONE) {
                onlineVanished.add(p.getUniqueId());
                applyFlags(p);
            }
        }
        // alle 5 Ticks: Sichtbarkeit durchsetzen, Rechte prüfen; jede Sekunde Actionbar
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
    }

    private void tick() {
        tickCount++;
        boolean bar = tickCount % 4 == 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Level l = level(id);
            if (l == Level.NONE) {
                continue;
            }
            if (!p.hasPermission(l.permission)) {
                // kurze Toleranz, falls Rechte gerade neu geladen werden
                if (missingPermission.merge(id, 1, Integer::sum) >= 20) {
                    missingPermission.remove(id);
                    set(p, Level.NONE);
                    p.sendMessage(Msg.warn("Dir fehlt das Recht " + l.permission + ", du bist nicht mehr im " + l.display + "."));
                    continue;
                }
            } else {
                missingPermission.remove(id);
            }
            onlineVanished.add(id);
            applyFlags(p);
            enforce(p);
            if (bar) {
                p.sendActionBar(Component.text("Du bist im " + l.display, NamedTextColor.AQUA));
            }
        }
    }

    // ---------- Sichtbarkeit ----------

    private void apply(Player viewer, Player target) {
        if (viewer.equals(target)) {
            return;
        }
        boolean should = shouldSee(viewer, target);
        boolean can = viewer.canSee(target);
        if (should && !can) {
            viewer.showPlayer(plugin, target);
        } else if (!should && can) {
            viewer.hidePlayer(plugin, target);
        }
    }

    /** Setzt die Sichtbarkeit des Ziel-Spielers für alle Betrachter durch. */
    public void enforce(Player target) {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            apply(viewer, target);
        }
    }

    /** Für einen neu beigetretenen Betrachter: alle Vanish-Spieler verstecken, die er nicht sehen darf. */
    public void hideVanishedFrom(Player viewer) {
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (level(target.getUniqueId()) != Level.NONE) {
                apply(viewer, target);
            }
        }
    }

    public void enforceAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (level(p.getUniqueId()) != Level.NONE) {
                applyFlags(p);
                enforce(p);
            }
        }
    }

    /** Nach Gamemode-, Welt-, Respawn- oder Teleport-Ereignissen mehrfach neu durchsetzen. */
    public void scheduleEnforce() {
        Bukkit.getScheduler().runTask(plugin, this::enforceAll);
        Bukkit.getScheduler().runTaskLater(plugin, this::enforceAll, 3L);
    }

    private void applyFlags(Player p) {
        p.setSleepingIgnored(true);
        p.setCollidable(false);
        p.setAffectsSpawning(false);
        p.setAllowFlight(true);
        p.setFireTicks(0);
    }

    private void restoreFlags(Player p) {
        p.setSleepingIgnored(false);
        p.setCollidable(true);
        p.setAffectsSpawning(true);
        // Creative und Zuschauer behalten ihr normales Fliegen
        if (p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
            p.setFlying(false);
            p.setAllowFlight(false);
            p.setFallDistance(0f);
            fallProtection.put(p.getUniqueId(), System.currentTimeMillis() + 10_000L);
        }
    }

    /** Verbraucht den einmaligen Fallschutz; true, wenn er noch gueltig war. */
    public boolean useFallProtection(UUID id) {
        Long until = fallProtection.remove(id);
        return until != null && System.currentTimeMillis() <= until;
    }

    // ---------- Ein- und Ausschalten ----------

    public void set(Player p, Level newLevel) {
        UUID id = p.getUniqueId();
        Level old = level(id);
        if (old == newLevel) {
            return;
        }
        boolean fake = plugin.getConfig().getBoolean("vanish.fake-messages", true);

        if (newLevel == Level.NONE) {
            List<Player> blind = blindViewers(p, old);
            levels.remove(id);
            onlineVanished.remove(id);
            save();
            restoreFlags(p);
            enforce(p);
            if (fake) {
                fakeMessage(blind, "multiplayer.player.joined", p);
            }
        } else {
            levels.put(id, newLevel);
            onlineVanished.add(id);
            save();
            applyFlags(p);
            enforce(p);
            if (fake) {
                fakeMessage(blindViewers(p, newLevel), "multiplayer.player.left", p);
            }
            p.sendActionBar(Component.text("Du bist im " + newLevel.display, NamedTextColor.AQUA));
        }
    }

    /** Beim Beitritt: nur Zustand setzen, ohne Meldungen. */
    public void onJoinVanished(Player p) {
        onlineVanished.add(p.getUniqueId());
        applyFlags(p);
        // wer in der Luft ausgeloggt ist, schwebt beim Beitritt weiter
        if (p.getLocation().subtract(0, 0.1, 0).getBlock().isPassable()) {
            p.setFlying(true);
        }
        enforce(p);
    }

    /** Ohne Meldungen aufheben (z. B. wenn das Recht fehlt). */
    public void clearSilently(Player p) {
        UUID id = p.getUniqueId();
        levels.remove(id);
        onlineVanished.remove(id);
        save();
        restoreFlags(p);
        enforce(p);
    }

    public void onQuit(UUID id) {
        onlineVanished.remove(id);
        missingPermission.remove(id);
    }

    private List<Player> blindViewers(Player p, Level level) {
        List<Player> list = new ArrayList<>();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.equals(p) && !viewer.hasPermission(level.permission)) {
                list.add(viewer);
            }
        }
        return list;
    }

    private void fakeMessage(List<Player> viewers, String key, Player p) {
        Component msg = Component.translatable(key, NamedTextColor.YELLOW, p.displayName());
        for (Player v : viewers) {
            v.sendMessage(msg);
        }
    }
}
