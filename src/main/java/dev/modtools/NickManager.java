package dev.modtools;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Nicknames: Der Spieler bekommt Name + Skin eines echten, vergebenen Minecraft-Accounts
 * (per Mojang geprüft). Der Nick bleibt über Relogs bestehen (nicks.yml).
 */
public final class NickManager {

    public record NickData(String name, String texValue, String texSignature) {
    }

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private static final List<String> PREFIX = List.of("", "", "", "x", "Itz", "iTz", "The", "Der", "Its", "Real", "Pro", "Dark", "Lil");
    private static final List<String> BASE = List.of("Luca", "Noah", "Finn", "Jonas", "Leon", "Paul", "Felix", "Max",
            "Tim", "Ben", "Lukas", "Elias", "Niklas", "Jan", "Tom", "Emil", "Moritz", "Jannik", "Fabian", "Kilian",
            "Simon", "Nico", "Marvin", "Dennis", "Robin", "Kevin", "Tobi", "Mika", "Theo", "Luis", "Julian", "Marlon",
            "Samuel", "David", "Philipp", "Alex", "Chris", "Lennard", "Henri", "Oskar");
    private static final List<String> SUFFIX = List.of("", "", "", "MC", "YT", "_", "_YT", "_MC", "HD", "xD", "gg",
            "pvp", "Gamer", "Plays", "_Real", "2008", "2009", "2010", "07", "08", "09", "10", "11", "123", "01", "_1",
            "FTW", "Pro", "TV", "_BW", "Zocker");

    private final ModTools plugin;
    private final File file;
    private final Map<UUID, NickData> nicks = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerProfile> originals = new ConcurrentHashMap<>();
    private final Set<UUID> searching = ConcurrentHashMap.newKeySet();
    private final Random random = new Random();

    private final NickRanks ranks;

    public NickManager(ModTools plugin) {
        this.ranks = Bukkit.getPluginManager().getPlugin("LuckPerms") != null ? new NickRanks(plugin) : null;
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "nicks.yml");
    }

    // ---------- Speicher ----------

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("nicks");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null || c.getString("name") == null) {
                continue;
            }
            try {
                nicks.put(UUID.fromString(key),
                        new NickData(c.getString("name"), c.getString("value"), c.getString("signature")));
            } catch (IllegalArgumentException ignored) {
                // ungültige UUID überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, NickData> e : nicks.entrySet()) {
            String p = "nicks." + e.getKey();
            y.set(p + ".name", e.getValue().name());
            y.set(p + ".value", e.getValue().texValue());
            y.set(p + ".signature", e.getValue().texSignature());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("nicks.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    // ---------- Abfragen ----------

    public boolean isNicked(UUID id) {
        return nicks.containsKey(id);
    }

    public String nickName(UUID id) {
        NickData d = nicks.get(id);
        return d == null ? null : d.name();
    }

    public String realName(Player p) {
        PlayerProfile o = originals.get(p.getUniqueId());
        return o != null && o.getName() != null ? o.getName() : p.getName();
    }

    /** Beim Join aufrufen, bevor ein Nick angewendet wird: merkt sich das echte Profil. */
    public void rememberOriginal(Player p) {
        originals.put(p.getUniqueId(), p.getPlayerProfile());
    }

    public void forget(UUID id) {
        originals.remove(id);
    }

    // ---------- Nick vergeben ----------

    /**
     * Sucht asynchron einen neuen Namen und wendet ihn an.
     * Der Callback läuft auf dem Haupt-Thread (Daten oder null, wenn nichts gefunden wurde).
     *
     * @return false, wenn für den Spieler schon gesucht wird
     */
    public boolean assignNew(Player p, Consumer<NickData> callback) {
        UUID id = p.getUniqueId();
        if (!searching.add(id)) {
            return false;
        }
        boolean first = !nicks.containsKey(id);
        if (first) {
            originals.putIfAbsent(id, p.getPlayerProfile());
        }

        Set<String> blocked = blockedNames();
        int attempts = Math.max(1, plugin.getConfig().getInt("nick.max-attempts", 15));
        boolean verify = plugin.getConfig().getBoolean("nick.verify-mojang", true);
        List<String> custom = new ArrayList<>(plugin.getConfig().getStringList("nick.names"));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            NickData data = pick(blocked, custom, attempts, verify);
            Bukkit.getScheduler().runTask(plugin, () -> {
                searching.remove(id);
                if (data != null) {
                    nicks.put(id, data);
                    save();
                    Player online = Bukkit.getPlayer(id);
                    if (online != null) {
                        apply(online, data, first);
                    }
                }
                callback.accept(data);
            });
        });
        return true;
    }

    /** Namen, die nicht als Nick verwendet werden dürfen (bekannte Spieler, andere Nicks). */
    private Set<String> blockedNames() {
        Set<String> blocked = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            blocked.add(p.getName().toLowerCase(Locale.ROOT));
        }
        for (PlayerProfile o : originals.values()) {
            if (o.getName() != null) {
                blocked.add(o.getName().toLowerCase(Locale.ROOT));
            }
        }
        for (OfflinePlayer o : Bukkit.getOfflinePlayers()) {
            if (o.getName() != null) {
                blocked.add(o.getName().toLowerCase(Locale.ROOT));
            }
        }
        for (NickData d : nicks.values()) {
            blocked.add(d.name().toLowerCase(Locale.ROOT));
        }
        return blocked;
    }

    private NickData pick(Set<String> blocked, List<String> custom, int maxAttempts, boolean verify) {
        List<String> candidates = new ArrayList<>(custom);
        Collections.shuffle(candidates, random);

        Set<String> generated = new LinkedHashSet<>();
        for (int guard = 0; generated.size() < 200 && guard < 2000; guard++) {
            String n = PREFIX.get(random.nextInt(PREFIX.size()))
                    + BASE.get(random.nextInt(BASE.size()))
                    + SUFFIX.get(random.nextInt(SUFFIX.size()));
            if (VALID.matcher(n).matches()) {
                generated.add(n);
            }
        }
        candidates.addAll(generated);

        int tries = 0;
        String fallback = null; // falls Mojang nichts liefert
        for (String name : candidates) {
            if (!VALID.matcher(name).matches() || blocked.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!verify) {
                return new NickData(name, null, null);
            }
            if (fallback == null) {
                fallback = name;
            }
            if (tries++ >= maxAttempts) {
                break;
            }
            try {
                PlayerProfile profile = Bukkit.createProfile(name);
                // fragt Mojang: existiert der Account (= Name vergeben) und wie sieht sein Skin aus?
                if (profile.complete(true) && profile.hasTextures()) {
                    String exact = profile.getName() != null ? profile.getName() : name;
                    if (blocked.contains(exact.toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    String value = null;
                    String signature = null;
                    for (ProfileProperty pp : profile.getProperties()) {
                        if (pp.getName().equals("textures")) {
                            value = pp.getValue();
                            signature = pp.getSignature();
                        }
                    }
                    if (value != null) {
                        return new NickData(exact, value, signature);
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Nick-Prüfung für '" + name + "' fehlgeschlagen: " + e.getMessage());
            }
        }
        if (fallback != null) {
            plugin.getLogger().warning("Mojang-Pruefung ohne Treffer (offline-mode, Limit oder kein Internet?). "
                    + "Nick ohne Skin: " + fallback);
            return new NickData(fallback, null, null);
        }
        return null;
    }

    // ---------- Anwenden / Zurücksetzen ----------

    public void apply(Player p, NickData d, boolean runCommands) {
        PlayerProfile profile = Bukkit.createProfile(p.getUniqueId(), d.name());
        if (d.texValue() != null) {
            profile.setProperty(new ProfileProperty("textures", d.texValue(), d.texSignature()));
        }
        p.setPlayerProfile(profile);
        p.displayName(Component.text(d.name()));
        p.playerListName(Component.text(d.name()));
        if (runCommands) {
            if (ranks != null) {
                ranks.hide(p);
            }
            runCommands("nick.commands-on", realName(p));
        }
    }

    /** @return false, wenn das echte Profil nicht mehr bekannt war (dann hilft ein Neu-Verbinden) */
    public boolean disable(Player p) {
        UUID id = p.getUniqueId();
        String real = realName(p);
        nicks.remove(id);
        save();
        PlayerProfile original = originals.remove(id);
        if (original != null) {
            p.setPlayerProfile(original);
        }
        p.displayName(null);
        p.playerListName(null);
        if (ranks != null) {
            ranks.restore(p);
        }
        runCommands("nick.commands-off", real);
        return original != null;
    }

    /** Nach dem Join: gespeicherten Nick wieder anwenden (oder neu würfeln, falls der Name belegt ist). */
    public void restoreOnJoin(Player p) {
        NickData d = nicks.get(p.getUniqueId());
        if (d == null) {
            return;
        }
        Player other = Bukkit.getPlayerExact(d.name());
        if (other != null && !other.equals(p)) {
            assignNew(p, nd -> p.sendMessage(nd != null
                    ? Msg.warn("Dein Nickname war belegt. Neuer Nickname: " + nd.name())
                    : Msg.err("Kein neuer Nickname gefunden. Mit /nick kannst du den Nick ausschalten.")));
        } else {
            apply(p, d, false);
        }
    }

    /** Ein Spieler tritt bei: Wer genau seinen Namen als Nick trägt, bekommt einen neuen Nick. */
    public void checkCollisions(Player joiner) {
        String joinName = joiner.getName();
        for (Player q : Bukkit.getOnlinePlayers()) {
            if (q.equals(joiner)) {
                continue;
            }
            NickData d = nicks.get(q.getUniqueId());
            if (d != null && d.name().equalsIgnoreCase(joinName)) {
                assignNew(q, nd -> q.sendMessage(nd != null
                        ? Msg.warn("Ein Spieler mit deinem Nicknamen ist beigetreten. Neuer Nickname: " + nd.name())
                        : Msg.err("Kein neuer Nickname gefunden. Mit /nick kannst du den Nick ausschalten.")));
            }
        }
    }

    private void runCommands(String path, String realName) {
        for (String cmd : plugin.getConfig().getStringList(path)) {
            if (!cmd.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", realName));
            }
        }
    }
}
