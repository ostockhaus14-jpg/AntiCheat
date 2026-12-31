package de.anticheat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class PlayerData {

    public final UUID uuid;
    public final Map<String, Double> vl = new ConcurrentHashMap<>();
    public final Map<String, Long> lastAlert = new ConcurrentHashMap<>();
    /** Small per-check state objects; all are cleared on teleport and quit. */
    private final Map<String, Object> checkStates = new ConcurrentHashMap<>();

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

    public PlayerData(UUID uuid) { this.uuid = uuid; }

    @SuppressWarnings("unchecked")
    public <T> T state(String key, Supplier<T> factory) {
        return (T) checkStates.computeIfAbsent(key, ignored -> factory.get());
    }

    public void clearState(String key) { checkStates.remove(key); }
    public void clearCheckStates() { checkStates.clear(); }
}
