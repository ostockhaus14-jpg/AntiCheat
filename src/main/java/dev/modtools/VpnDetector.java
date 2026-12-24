package dev.modtools;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fragt einen IP-Reputationsdienst (proxycheck.io oder ip-api.com), ob eine IP
 * ein VPN/Proxy/Rechenzentrum ist. Ergebnisse werden zwischengespeichert.
 * Muss von einem Async-Thread aufgerufen werden (blockiert bis zum Timeout).
 */
public final class VpnDetector {

    private record Result(boolean vpn, long time) {
    }

    private final ModTools plugin;
    private final Map<String, Result> cache = new ConcurrentHashMap<>();
    private volatile HttpClient http;
    private volatile int httpTimeout = -1;

    public VpnDetector(ModTools plugin) {
        this.plugin = plugin;
    }

    private HttpClient client(int timeoutMs) {
        if (http == null || httpTimeout != timeoutMs) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            httpTimeout = timeoutMs;
        }
        return http;
    }

    /** true = VPN/Proxy, false = unauffällig, null = Abfrage fehlgeschlagen. */
    public Boolean check(String rawIp) {
        String ip = rawIp.split("%")[0];
        long ttl = plugin.getConfig().getLong("vpn.cache-hours", 24L) * 3_600_000L;
        Result cached = cache.get(ip);
        if (cached != null && System.currentTimeMillis() - cached.time() < ttl) {
            return cached.vpn();
        }
        try {
            boolean vpn = query(ip);
            cache.put(ip, new Result(vpn, System.currentTimeMillis()));
            return vpn;
        } catch (Exception e) {
            plugin.getLogger().warning("VPN-Prüfung für " + ip + " fehlgeschlagen: " + e.getMessage());
            return null;
        }
    }

    private boolean query(String ip) throws IOException, InterruptedException {
        String provider = plugin.getConfig().getString("vpn.provider", "proxycheck").toLowerCase(Locale.ROOT);
        String key = plugin.getConfig().getString("vpn.api-key", "");
        int timeout = Math.max(500, plugin.getConfig().getInt("vpn.timeout-ms", 3000));

        String url;
        if (provider.equals("ip-api")) {
            url = "http://ip-api.com/json/" + ip + "?fields=status,message,proxy,hosting";
        } else {
            url = "https://proxycheck.io/v2/" + ip + "?vpn=1&asn=1" + (key.isBlank() ? "" : "&key=" + key);
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeout))
                .header("User-Agent", "ModTools")
                .GET()
                .build();
        HttpResponse<String> response = client(timeout).send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }

        JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();

        if (provider.equals("ip-api")) {
            if (!root.has("status") || !root.get("status").getAsString().equals("success")) {
                throw new IOException("ip-api: " + (root.has("message") ? root.get("message").getAsString() : "Fehler"));
            }
            boolean proxy = root.has("proxy") && root.get("proxy").getAsBoolean();
            boolean hosting = root.has("hosting") && root.get("hosting").getAsBoolean();
            return proxy || (hosting && plugin.getConfig().getBoolean("vpn.block-hosting", true));
        }

        // proxycheck.io
        String status = root.has("status") ? root.get("status").getAsString() : "error";
        if (status.equals("error") || status.equals("denied") || !root.has(ip) || !root.get(ip).isJsonObject()) {
            String msg = root.has("message") ? root.get("message").getAsString() : status;
            throw new IOException("proxycheck: " + msg);
        }
        JsonObject entry = root.getAsJsonObject(ip);
        return entry.has("proxy") && entry.get("proxy").getAsString().equalsIgnoreCase("yes");
    }
}
