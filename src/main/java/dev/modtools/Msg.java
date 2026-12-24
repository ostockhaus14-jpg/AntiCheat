package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

final class Msg {

    private static final Component PREFIX = Component.text("[", NamedTextColor.DARK_GRAY)
            .append(Component.text("GlowSMP", NamedTextColor.AQUA))
            .append(Component.text("] ", NamedTextColor.DARK_GRAY));

    /** "[GlowSMP] " fuer Meldungen, die nicht ueber ok/err/info/warn laufen. */
    static Component prefix() {
        return PREFIX;
    }

    private Msg() {
    }

    static Component ok(String text) {
        return PREFIX.append(Component.text(text, NamedTextColor.GREEN));
    }

    static Component err(String text) {
        return PREFIX.append(Component.text(text, NamedTextColor.RED));
    }

    static Component info(String text) {
        return PREFIX.append(Component.text(text, NamedTextColor.GRAY));
    }

    static Component warn(String text) {
        return PREFIX.append(Component.text(text, NamedTextColor.GOLD));
    }

    /** Namen der Online-Spieler für Tab-Completion. */
    static List<String> online(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p))
                .toList();
    }
}
