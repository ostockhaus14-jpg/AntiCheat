package dev.modtools;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TimeUtil {

    static final long PERMANENT = -1L;

    private static final Pattern FULL = Pattern.compile("(\\d+[smhdw])+");
    private static final Pattern PART = Pattern.compile("(\\d+)([smhdw])");

    private TimeUtil() {
    }

    /**
     * Wandelt z. B. "30m", "2h", "1d12h", "1w" in Millisekunden um.
     * "perm" liefert PERMANENT, ungültige Eingaben liefern null.
     */
    static Long parse(String input) {
        String s = input.trim().toLowerCase(Locale.ROOT);
        if (s.equals("perm") || s.equals("permanent") || s.equals("dauerhaft")) {
            return PERMANENT;
        }
        if (!FULL.matcher(s).matches()) {
            return null;
        }
        Matcher m = PART.matcher(s);
        long total = 0;
        try {
            while (m.find()) {
                long n = Long.parseLong(m.group(1));
                long unit = switch (m.group(2).charAt(0)) {
                    case 's' -> 1_000L;
                    case 'm' -> 60_000L;
                    case 'h' -> 3_600_000L;
                    case 'd' -> 86_400_000L;
                    default -> 604_800_000L; // w
                };
                total = Math.addExact(total, Math.multiplyExact(n, unit));
            }
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
        return total > 0 ? total : null;
    }

    static String format(long millis) {
        long s = Math.max(1, (millis + 999) / 1000);
        long d = s / 86_400;
        s %= 86_400;
        long h = s / 3_600;
        s %= 3_600;
        long m = s / 60;
        s %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (s > 0) sb.append(s).append("s");
        return sb.toString().trim();
    }
}
