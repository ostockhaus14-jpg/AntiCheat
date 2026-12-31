package de.anticheat;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** AntiCheat-Teil; die Plugin-Hauptklasse (ModTools) erbt davon. */
public abstract class AntiCheatPlugin extends JavaPlugin {

    private final Map<UUID, PlayerData> data = new ConcurrentHashMap<>();
    private ViolationManager violations;
    private long lastTick;
    private long lastStall;

    protected void enableAntiCheat() {
        violations = new ViolationManager(this);
        violations.start();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new StateListener(this), this);
        pm.registerEvents(new CombatListener(this), this);

        pm.registerEvents(new AutoTotemListener(this), this);

        FlyCheck fly = new FlyCheck(this);
        pm.registerEvents(fly, this);
        Bukkit.getScheduler().runTaskTimer(this, fly, 1L, 1L);

        PluginCommand cmd = getCommand("anticheat");
        if (cmd != null) {
            AcCommand handler = new AcCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        // Server-Lag erkennen (fuer das AutoTotem-Zeitfenster)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long n = System.currentTimeMillis();
            if (lastTick != 0 && n - lastTick > 100) lastStall = n;
            lastTick = n;
        }, 1L, 1L);

        getLogger().info("AntiCheat aktiviert.");
    }

    protected void disableAntiCheat() {
        if (violations != null) violations.stop();
    }

    /** Name fuer Meldungen ans Team (bei /nick der echte Name). */
    public String nameOf(Player p) {
        return p.getName();
    }

    /**
     * Checks the explicit GlowAC bypass nodes.
     * OP status alone does not grant either node; the legacy typo remains supported.
     */
    public boolean isBypassed(Player player) {
        return player.hasPermission("glowac.bypass") || player.hasPermission("glowac.imune");
    }

    public PlayerData data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), PlayerData::new);
    }

    public void remove(UUID id) {
        data.remove(id);
    }

    public Collection<PlayerData> all() {
        return data.values();
    }

    public ViolationManager violations() {
        return violations;
    }

    public boolean enabled(String check) {
        return getConfig().getBoolean("checks." + check + ".enabled", true);
    }

    public double num(String check, String key, double def) {
        return getConfig().getDouble("checks." + check + "." + key, def);
    }

    public long lastStall() {
        return lastStall;
    }

    public void reload() {
        reloadConfig();
        violations.stop();
        violations.start();
    }
}
