package dev.modtools;

import java.util.Arrays;

/**
 * Wertet die Argumente nach dem Spielernamen für /ban und /masban aus:
 * <pre>
 *   /ban Spieler                  -> permanent, ohne Grund
 *   /ban Spieler Grund...         -> permanent, mit Grund
 *   /ban Spieler Grund... Zeit    -> auf Zeit, mit Grund (Zeit = letztes Wort, z. B. 12h, 1d, 2w)
 *   /ban Spieler Zeit             -> auf Zeit, ohne Grund
 * </pre>
 */
final class BanArgs {

    static final long MAX_MILLIS = 3650L * 86_400_000L; // ca. 10 Jahre

    /** duration: -1 = permanent, sonst Dauer in Millisekunden (bereits auf das Maximum begrenzt). */
    record Parsed(String reason, long duration) {
        boolean permanent() {
            return duration < 0;
        }
    }

    private BanArgs() {
    }

    /** args[0] ist der Spielername, alles danach wird ausgewertet. */
    static Parsed parse(String[] args) {
        int n = args.length;
        if (n <= 1) {
            return new Parsed("", -1L);
        }

        Long time = TimeUtil.parse(args[n - 1]);
        if (time != null) {
            // letztes Wort ist eine Zeitangabe: alles dazwischen ist der Grund
            String reason = n > 2 ? String.join(" ", Arrays.copyOfRange(args, 1, n - 1)) : "";
            return new Parsed(reason, cap(time));
        }

        // keine Zeitangabe: alles ist der Grund, Bann ist permanent
        return new Parsed(String.join(" ", Arrays.copyOfRange(args, 1, n)), -1L);
    }

    private static long cap(long time) {
        return time == TimeUtil.PERMANENT ? -1L : Math.min(time, MAX_MILLIS);
    }
}
