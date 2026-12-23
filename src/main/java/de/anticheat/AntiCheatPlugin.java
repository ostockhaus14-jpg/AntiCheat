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

public final class AntiCheatPlugin extends JavaPlugin {

    private final Map<UUID, PlayerData> data = new ConcurrentHashMap<>();
    private ViolationManager violations;
    private long lastTick;
    private long lastStall;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        violations = new ViolationManager(this);
        violations.start();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new StateListener(this), this);
        pm.registerEvents(new MovementListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(new WorldListener(this), this);

        PluginCommand cmd = getCommand("anticheat");
        if (cmd != null) {
            AcCommand handler = new AcCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        // Server-Lag erkennen (fuer den Timer-Check)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long n = System.currentTimeMillis();
            if (lastTick != 0 && n - lastTick > 100) lastStall = n;
            lastTick = n;
        }, 1L, 1L);

        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) data(p).lastTeleport = now;
        getLogger().info("AntiCheat aktiviert.");
    }

    @Override
    public void onDisable() {
        if (violations != null) violations.stop();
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
