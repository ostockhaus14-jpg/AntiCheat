package dev.modtools;

import de.anticheat.AntiCheatPlugin;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Passive client-signal detector.
 *
 * Reads only Paper's client brand and the plugin channels announced by the
 * connected client. It never sends probes or opens any client-side screen.
 */
public final class ModDetectorManager {

    private final AntiCheatPlugin plugin;
    private final File databaseFile;
    private final Map<UUID, PlayerScan> scans = new ConcurrentHashMap<>();
    private final Set<UUID> alertsDisabled = ConcurrentHashMap.newKeySet();
    private final List<ModRule> rules = new ArrayList<>();

    private BukkitTask pollTask;
    private boolean started;
    private boolean enabled = true;
    private boolean notifyConsole = true;
    private String notifyPermission = "moddetector.alerts";
    private int maxChannelsPerPlayer = 128;

    public ModDetectorManager(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.databaseFile = new File(plugin.getDataFolder(), "moddetector.yml");
    }

    public void start() {
        if (started) {
            return;
        }

        reload();
        started = true;

        // Start on the next server tick and read the connection state regularly.
        // This is read-only: no plugin message is sent to the client.
        pollPlayers();
        pollTask = Bukkit.getScheduler().runTaskTimer(plugin, (Runnable) this::pollPlayers, 1L, 10L);

        plugin.getLogger().info("ModDetector gestartet (passiv, ohne Client-UI oder aktive Probes).");
    }

    public void stop() {
        if (pollTask != null) {
            pollTask.cancel();
            pollTask = null;
        }
        scans.clear();
        alertsDisabled.clear();
        started = false;
    }

    public void reload() {
        if (!databaseFile.exists()) {
            plugin.saveResource("moddetector.yml", false);
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(databaseFile);
        enabled = config.getBoolean("enabled", true);
        notifyConsole = config.getBoolean("notifications.console", true);
        notifyPermission = config.getString("notifications.permission", "moddetector.alerts");
        if (notifyPermission == null || notifyPermission.isBlank()) {
            notifyPermission = "moddetector.alerts";
        }
        maxChannelsPerPlayer = Math.max(0, Math.min(512,
                config.getInt("limits.max-announced-channels-per-player", 128)));

        rules.clear();
        ConfigurationSection section = config.getConfigurationSection("mods");
        if (section == null) {
            plugin.getLogger().warning("moddetector.yml enthaelt keinen mods-Abschnitt.");
            return;
        }

        for (String id : section.getKeys(false)) {
            ConfigurationSection mod = section.getConfigurationSection(id);
            if (mod == null) {
                continue;
            }

            String displayName = mod.getString("display-name", id);
            String category = mod.getString("category", "UNKNOWN").toUpperCase(Locale.ROOT);
            List<SignalRule> signals = new ArrayList<>();

            for (Map<?, ?> rawSignal : mod.getMapList("signals")) {
                Object sourceValue = rawSignal.get("source");
                if (sourceValue == null) {
                    continue;
                }

                SignalSource source;
                try {
                    source = SignalSource.valueOf(String.valueOf(sourceValue).toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException exception) {
                    // TRANSLATE / KEYBIND / METEOR_VARIANT require active client
                    // queries and are deliberately excluded by the no-UI rule.
                    plugin.getLogger().fine("ModDetector ueberspringt nicht-passive Signalquelle bei " + id);
                    continue;
                }

                Object matchesValue = rawSignal.get("matches");
                List<String> expressions = new ArrayList<>();
                if (matchesValue instanceof List<?> list) {
                    for (Object value : list) {
                        if (value != null) {
                            expressions.add(String.valueOf(value));
                        }
                    }
                } else if (matchesValue instanceof String value) {
                    expressions.add(value);
                }

                List<Pattern> patterns = new ArrayList<>();
                for (String expression : expressions) {
                    try {
                        patterns.add(Pattern.compile(expression,
                                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
                    } catch (PatternSyntaxException exception) {
                        plugin.getLogger().warning("Ungueltiges ModDetector-Muster bei " + id + ": " + expression);
                    }
                }
                if (!patterns.isEmpty()) {
                    signals.add(new SignalRule(source, List.copyOf(patterns)));
                }
            }

            if (!signals.isEmpty()) {
                rules.add(new ModRule(id, displayName, category, List.copyOf(signals)));
            }
        }

        plugin.getLogger().info("ModDetector-Datenbank geladen: " + rules.size() + " passive Regeln.");

        if (started) {
            for (PlayerScan scan : scans.values()) {
                scan.hits.clear();
            }
            pollPlayers(false);
        }
    }

    private void pollPlayers() {
        pollPlayers(true);
    }

    private void pollPlayers(boolean notify) {
        if (!enabled) {
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.isBypassed(player)) {
                continue;
            }

            PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());

            // Paper exposes the brand directly; null means that the client did
            // not provide one. The value is supplied by the client and can be spoofed.
            String brand = player.getClientBrandName();
            if (brand != null && !brand.isBlank()) {
                brand = safe(brand);
                if (!brand.equals(scan.brand)) {
                    scan.brand = brand;
                }
                evaluate(player, scan, SignalSource.BRAND, brand, notify);
            }

            // This set contains channels the client announced that it listens to.
            // Copy it before iterating so the detector never mutates Paper's view.
            Set<String> announcedChannels = new LinkedHashSet<>(player.getListeningPluginChannels());
            scan.channels.retainAll(announcedChannels);

            for (String channel : announcedChannels) {
                observeChannel(player, scan, channel, notify);
            }
        }
    }

    public boolean toggleAlerts(Player player) {
        UUID id = player.getUniqueId();
        if (alertsDisabled.remove(id)) {
            return true;
        }
        alertsDisabled.add(id);
        return false;
    }

    public boolean alertsEnabled(Player player) {
        return !alertsDisabled.contains(player.getUniqueId());
    }

    public List<String> infoLines(Player player) {
        PlayerScan scan = scans.get(player.getUniqueId());
        List<String> lines = new ArrayList<>();
        if (scan == null) {
            lines.add("&7Noch keine passiven Client-Daten empfangen.");
            return lines;
        }

        lines.add("&7Client-Brand: &f" + safe(scan.brand.isBlank() ? "unbekannt" : scan.brand));
        lines.add("&7Gemeldete Plugin-Channels: &f" + scan.channels.size());
        lines.add("&7Erkennung: nur passive Paper-Verbindungsdaten; keine GUI-Probes.");

        if (scan.hits.isEmpty()) {
            lines.add("&aKeine bekannten passiven Mod-Signale erkannt.");
            return lines;
        }

        List<Hit> hits = new ArrayList<>(scan.hits.values());
        hits.sort(Comparator.comparing(hit -> hit.displayName.toLowerCase(Locale.ROOT)));
        lines.add("&7Erkannte Eintraege:");
        for (Hit hit : hits) {
            lines.add("&8- &f" + safe(hit.displayName)
                    + " &8[" + safe(hit.category) + ", " + hit.confidence() + "]");
            lines.add("&8  &7Signal: &f" + String.join(", ", hit.sources));
        }
        return lines;
    }

    private void observeChannel(Player player, PlayerScan scan, String channel, boolean notify) {
        if (channel == null || channel.isBlank()) {
            return;
        }

        if (!scan.channels.contains(channel) && scan.channels.size() >= maxChannelsPerPlayer) {
            return;
        }

        scan.channels.add(channel);
        evaluate(player, scan, SignalSource.CHANNEL, channel, notify);
    }

    private void evaluate(Player player, PlayerScan scan, SignalSource source, String value, boolean notify) {
        for (ModRule rule : rules) {
            for (SignalRule signal : rule.signals) {
                if (signal.source != source || !signal.matches(value)) {
                    continue;
                }

                Hit hit = scan.hits.computeIfAbsent(rule.id,
                        ignored -> new Hit(rule.displayName, rule.category));
                boolean newSource = hit.sources.add(source.name());
                hit.values.add(safe(value));

                if (newSource && notify) {
                    alertStaff(player, hit, source);
                }
            }
        }
    }

    private void alertStaff(Player player, Hit hit, SignalSource source) {
        String text = "&e[GlowAC] &bModDetector &8» &f" + safe(plugin.nameOf(player))
                + " &7→ &c" + safe(hit.displayName)
                + " &8(" + safe(hit.category) + ", " + hit.confidence()
                + ", " + source.name() + ")";
        var component = LegacyComponentSerializer.legacyAmpersand().deserialize(text);

        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission(notifyPermission) && alertsEnabled(staff)) {
                staff.sendMessage(component);
            }
        }
        if (notifyConsole) {
            plugin.getLogger().info(LegacyComponentSerializer.legacyAmpersand().serialize(component)
                    .replaceAll("&[0-9a-fk-or]", ""));
        }
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replaceAll("[\\r\\n\\t]", " ").replaceAll("[\\p{Cntrl}]", "");
        return cleaned.length() > 96 ? cleaned.substring(0, 96) : cleaned;
    }

    private enum SignalSource {
        BRAND,
        CHANNEL
    }

    private record ModRule(String id, String displayName, String category, List<SignalRule> signals) {
    }

    private record SignalRule(SignalSource source, List<Pattern> patterns) {
        private boolean matches(String value) {
            for (Pattern pattern : patterns) {
                if (pattern.matcher(value).find()) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class PlayerScan {
        private String brand = "";
        private final Set<String> channels = new LinkedHashSet<>();
        private final Map<String, Hit> hits = new LinkedHashMap<>();
    }

    private static final class Hit {
        private final String displayName;
        private final String category;
        private final Set<String> sources = new LinkedHashSet<>();
        private final Set<String> values = new LinkedHashSet<>();

        private Hit(String displayName, String category) {
            this.displayName = displayName;
            this.category = category;
        }

        private String confidence() {
            if (sources.contains("BRAND") && sources.contains("CHANNEL")) {
                return "HOCH";
            }
            return sources.contains("CHANNEL") ? "MITTEL" : "NIEDRIG";
        }
    }
}
