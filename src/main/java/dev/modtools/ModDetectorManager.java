package dev.modtools;

import de.anticheat.AntiCheatPlugin;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Passive client-signal detector.
 *
 * It never opens a client screen and never sends translation/keybind probes.
 * Only client brand and client-announced plugin channels are inspected.
 */
public final class ModDetectorManager implements PluginMessageListener {

    private static final String BRAND_CHANNEL = "minecraft:brand";
    private static final String REGISTER_CHANNEL = "minecraft:register";
    private static final String UNREGISTER_CHANNEL = "minecraft:unregister";
    private static final Pattern VALID_CHANNEL =
            Pattern.compile("^[a-z0-9._-]+:[a-z0-9/._-]+$");

    private final AntiCheatPlugin plugin;
    private final Messenger messenger;
    private final File databaseFile;
    private final Set<String> registeredChannels = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlayerScan> scans = new ConcurrentHashMap<>();
    private final Set<UUID> alertsDisabled = ConcurrentHashMap.newKeySet();
    private final List<ModRule> rules = new ArrayList<>();

    private boolean started;
    private boolean enabled = true;
    private boolean notifyConsole = true;
    private String notifyPermission = "moddetector.alerts";
    private int maxDynamicChannels = 128;

    public ModDetectorManager(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        this.messenger = plugin.getServer().getMessenger();
        this.databaseFile = new File(plugin.getDataFolder(), "moddetector.yml");
    }

    public void start() {
        if (started) {
            return;
        }

        reload();
        registerCoreChannel(BRAND_CHANNEL);
        registerCoreChannel(REGISTER_CHANNEL);
        registerCoreChannel(UNREGISTER_CHANNEL);
        started = true;

        // Brand- und Channel-Daten koennen bei einem Plugin-Reload bereits vorliegen.
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());
            recheck(player, scan);
        }
        plugin.getLogger().info("ModDetector gestartet (passiv, ohne Client-UI oder aktive Probes).");
    }

    public void stop() {
        for (String channel : new ArrayList<>(registeredChannels)) {
            try {
                messenger.unregisterIncomingPluginChannel(plugin, channel, this);
            } catch (IllegalArgumentException ignored) {
                // Der Channel wurde zwischenzeitlich bereits entfernt.
            }
        }
        registeredChannels.clear();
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
        maxDynamicChannels = Math.max(0, Math.min(512,
                config.getInt("limits.max-dynamic-channels", 128)));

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
                    // TRANSLATE / KEYBIND / METEOR_VARIANT deliberately remain unsupported:
                    // they require active client queries and would violate the no-UI policy.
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
                        patterns.add(Pattern.compile(expression, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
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
            for (Player player : Bukkit.getOnlinePlayers()) {
                PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());
                scan.hits.clear();
                recheck(player, scan);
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
        lines.add("&7Erste Signale werden nur passiv ausgewertet; keine GUI-Probes.");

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

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!enabled || plugin.isBypassed(player)) {
            return;
        }

        if (BRAND_CHANNEL.equals(channel)) {
            String brand = decodeBrand(message);
            if (!brand.isBlank()) {
                PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());
                scan.brand = brand;
                evaluate(player, scan, SignalSource.BRAND, brand, true);
            }
            return;
        }

        if (REGISTER_CHANNEL.equals(channel) || "REGISTER".equalsIgnoreCase(channel)) {
            handleChannelList(player, message, false);
            return;
        }

        if (UNREGISTER_CHANNEL.equals(channel) || "UNREGISTER".equalsIgnoreCase(channel)) {
            handleChannelList(player, message, true);
            return;
        }

        observeChannel(player, channel);
    }

    private void registerCoreChannel(String channel) {
        if (registeredChannels.add(channel)) {
            messenger.registerIncomingPluginChannel(plugin, channel, this);
        }
    }

    private void handleChannelList(Player player, byte[] payload, boolean unregister) {
        String body = new String(payload, StandardCharsets.UTF_8);
        String[] channels = body.split("\u0000");
        PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());

        for (String raw : channels) {
            String channel = raw.trim();
            if (channel.isEmpty()) {
                continue;
            }

            if (unregister) {
                scan.channels.remove(channel);
            } else {
                scan.channels.add(channel);
                observeChannel(player, channel);
            }
        }
    }

    private void observeChannel(Player player, String channel) {
        if (channel == null || channel.isBlank()) {
            return;
        }

        PlayerScan scan = scans.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerScan());
        scan.channels.add(channel);
        boolean matched = evaluate(player, scan, SignalSource.CHANNEL, channel, true);

        // Only register channels that match a configured passive rule. This prevents
        // arbitrary clients from making the plugin subscribe to unlimited channels.
        if (matched && VALID_CHANNEL.matcher(channel).matches()) {
            String normalized = channel.toLowerCase(Locale.ROOT);
            if (!registeredChannels.contains(normalized)
                    && registeredChannels.size() < maxDynamicChannels + 3) {
                try {
                    registerCoreChannel(normalized);
                } catch (IllegalArgumentException exception) {
                    plugin.getLogger().fine("ModDetector konnte Channel nicht registrieren: " + normalized);
                }
            }
        }
    }

    private boolean evaluate(Player player, PlayerScan scan, SignalSource source, String value, boolean notify) {
        boolean anyMatch = false;
        for (ModRule rule : rules) {
            for (SignalRule signal : rule.signals) {
                if (signal.source != source || !signal.matches(value)) {
                    continue;
                }
                anyMatch = true;
                Hit hit = scan.hits.computeIfAbsent(rule.id,
                        ignored -> new Hit(rule.displayName, rule.category));
                boolean newSource = hit.sources.add(source.name());
                hit.values.add(safe(value));
                if (newSource && notify) {
                    alertStaff(player, hit, source);
                }
            }
        }
        return anyMatch;
    }

    private void recheck(Player player, PlayerScan scan) {
        if (!enabled || plugin.isBypassed(player)) {
            return;
        }
        if (!scan.brand.isBlank()) {
            evaluate(player, scan, SignalSource.BRAND, scan.brand, false);
        }
        for (String channel : scan.channels) {
            evaluate(player, scan, SignalSource.CHANNEL, channel, false);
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

    private String decodeBrand(byte[] data) {
        if (data.length == 0) {
            return "";
        }

        int index = 0;
        int length = 0;
        int shift = 0;
        while (index < data.length && shift < 35) {
            int current = data[index++] & 0xFF;
            length |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                if (length >= 0 && length <= data.length - index) {
                    return new String(data, index, length, StandardCharsets.UTF_8).trim();
                }
                break;
            }
            shift += 7;
        }

        return new String(data, StandardCharsets.UTF_8).replace("\u0000", "").trim();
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
