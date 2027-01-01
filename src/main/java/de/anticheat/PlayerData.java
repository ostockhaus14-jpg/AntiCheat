package de.anticheat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class PlayerData {
    public final UUID uuid;
    public final Map<String, Double> vl = new ConcurrentHashMap<>();
    public final Map<String, Long> lastAlert = new ConcurrentHashMap<>();
    private final Map<String, Object> checkStates = new ConcurrentHashMap<>();
    private final PacketTelemetry packets = new PacketTelemetry();

    public boolean alerts = true;
    public long lastInvClick;
    public long lastSlotChange;
    public long lastAttack;
    public String lastClickAction;
    public long shieldBreakTime;
    public UUID shieldVictim;
    public double hoverY;
    public int hoverTicks;
    public long flyExemptUntil;
    public volatile long impulseExemptUntilTick = -1;
    public volatile long lastTeleportTick = -1;

    public PlayerData(UUID uuid) { this.uuid = uuid; }

    public PacketTelemetry packets() { return packets; }

    @SuppressWarnings("unchecked")
    public <T> T state(String key, Supplier<T> factory) {
        return (T) checkStates.computeIfAbsent(key, ignored -> factory.get());
    }

    public void clearState(String key) { checkStates.remove(key); }
    public void clearCheckStates() { checkStates.clear(); }
    public void clearAllTransient() {
        clearCheckStates();
        packets.reset();
        impulseExemptUntilTick = -1;
    }
}
