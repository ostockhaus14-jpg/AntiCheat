package de.anticheat;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional Geyser/Floodgate platform detection without a hard API dependency.
 *
 * Floodgate is preferred because it can identify Bedrock users forwarded by a
 * proxy when Floodgate is also installed on the backend and forwarding is set up.
 * The local Geyser API is used as a fallback for same-server Geyser installs.
 */
public final class BedrockSupport implements Listener {
    private static final long BEDROCK_CACHE_MS = 30_000L;
    private static final long JAVA_CACHE_MS = 15_000L;
    private static final long UNKNOWN_CACHE_MS = 2_000L;

    private final AntiCheatPlugin plugin;
    private final Map<UUID, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Set<UUID> loggedPlayers = ConcurrentHashMap.newKeySet();
    private final Set<String> warnedAdapters = ConcurrentHashMap.newKeySet();

    public BedrockSupport(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isBedrock(Player player) {
        if (player == null || !player.isOnline()
                || !plugin.getConfig().getBoolean("bedrock.enabled", true)) {
            return false;
        }

        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        CacheEntry cached = cache.get(uuid);
        if (cached != null && cached.expiresAtMillis > now) {
            return cached.bedrock;
        }

        Detection detection = detect(uuid);
        long ttl = detection.bedrock ? BEDROCK_CACHE_MS
                : detection.apiAvailable ? JAVA_CACHE_MS : UNKNOWN_CACHE_MS;
        cache.put(uuid, new CacheEntry(detection.bedrock, now + ttl));
        return detection.bedrock;
    }

    public String status() {
        List<String> providers = new ArrayList<>();
        if (isPluginEnabled("floodgate")) providers.add("Floodgate");
        if (isPluginEnabled("Geyser-Spigot") || isPluginEnabled("Geyser")) providers.add("Geyser");
        return providers.isEmpty()
                ? "no local API detected (install Floodgate on the backend for proxy setups)"
                : String.join(" + ", providers) + " API provider(s) detected";
    }

    private Detection detect(UUID uuid) {
        Boolean floodgate = detectFloodgate(uuid);
        if (Boolean.TRUE.equals(floodgate)) {
            return new Detection(true, true);
        }

        Boolean geyser = detectGeyser(uuid);
        if (Boolean.TRUE.equals(geyser)) {
            return new Detection(true, true);
        }

        return new Detection(false, floodgate != null || geyser != null);
    }

    private Boolean detectFloodgate(UUID uuid) {
        Plugin owner = Bukkit.getPluginManager().getPlugin("floodgate");
        if (owner == null || !owner.isEnabled()) return null;
        return invokeDetector(owner,
                "org.geysermc.floodgate.api.FloodgateApi",
                "getInstance", "isFloodgatePlayer", uuid, "Floodgate");
    }

    private Boolean detectGeyser(UUID uuid) {
        Plugin owner = Bukkit.getPluginManager().getPlugin("Geyser-Spigot");
        if (owner == null) owner = Bukkit.getPluginManager().getPlugin("Geyser");
        if (owner == null || !owner.isEnabled()) return null;
        return invokeDetector(owner,
                "org.geysermc.geyser.api.GeyserApi",
                "api", "isBedrockPlayer", uuid, "Geyser");
    }

    private Boolean invokeDetector(Plugin owner, String apiClassName,
                                   String accessorName, String detectorName,
                                   UUID uuid, String providerName) {
        try {
            ClassLoader loader = owner.getClass().getClassLoader();
            Class<?> apiClass = Class.forName(apiClassName, true, loader);
            Method accessor = apiClass.getMethod(accessorName);
            Object api = accessor.invoke(null);
            if (api == null) return null;

            Method detector = apiClass.getMethod(detectorName, UUID.class);
            Object result = detector.invoke(api, uuid);
            return result instanceof Boolean value ? value : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            if (warnedAdapters.add(providerName)) {
                plugin.getLogger().warning(providerName
                        + " is installed but its public API could not be queried: "
                        + exception.getClass().getSimpleName() + ": " + exception.getMessage());
            }
            return null;
        }
    }

    private boolean isPluginEnabled(String name) {
        Plugin found = Bukkit.getPluginManager().getPlugin(name);
        return found != null && found.isEnabled();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Floodgate/Geyser APIs may finish initializing the connection just
        // after Bukkit's join event. Retry once after a short server-side delay.
        Bukkit.getScheduler().runTaskLater(plugin, () -> refresh(player), 1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> refresh(player), 20L);
    }

    private void refresh(Player player) {
        if (!player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        cache.remove(uuid);
        if (isBedrock(player) && loggedPlayers.add(uuid)
                && plugin.getConfig().getBoolean("bedrock.detection-log", true)) {
            plugin.getLogger().info("Geyser/Floodgate Bedrock profile enabled for " + player.getName() + ".");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cache.remove(uuid);
        loggedPlayers.remove(uuid);
    }

    public void clear() {
        cache.clear();
        loggedPlayers.clear();
        warnedAdapters.clear();
    }

    private record CacheEntry(boolean bedrock, long expiresAtMillis) { }
    private record Detection(boolean bedrock, boolean apiAvailable) { }
}
