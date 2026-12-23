package de.anticheat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerData {

    public record Hit(UUID target, long time) {}

    public final UUID uuid;
    public final Map<String, Double> vl = new ConcurrentHashMap<>();
    public final Map<String, Double> buffers = new ConcurrentHashMap<>();
    public final Map<String, Long> lastAlert = new ConcurrentHashMap<>();

    public final Deque<Long> clicks = new ArrayDeque<>();
    public final Deque<Long> breaks = new ArrayDeque<>();
    public final Deque<Long> places = new ArrayDeque<>();
    public final Deque<Hit> hits = new ArrayDeque<>();

    public boolean alerts = true;

    // Bewegung
    public boolean lastGround = true;
    public int airTicks;
    public double lastDeltaY;
    public int liquidWalk;
    public double timerBalance;
    public long lastTimerTime;

    // Zeitstempel fuer Ausnahmen
    public long lastTeleport;
    public long lastVelocity;
    public long lastBounce;
    public long lastCeiling;
    public long lastIce;
    public long lastHardExempt;

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
    }

    public double addBuffer(String key, double amount) {
        return buffers.merge(key, amount, Double::sum);
    }

    public void setBuffer(String key, double value) {
        buffers.put(key, value);
    }

    public void decayBuffer(String key, double amount) {
        buffers.computeIfPresent(key, (k, v) -> Math.max(0, v - amount));
    }

    public void resetMovement() {
        airTicks = 0;
        lastDeltaY = 0;
        liquidWalk = 0;
        timerBalance = 0;
        lastTimerTime = 0;
    }
}
