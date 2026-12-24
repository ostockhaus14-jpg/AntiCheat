package dev.modtools;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.context.Context;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Setzt beim Nicken die LuckPerms-Gruppe auf "member" und stellt danach die alten Gruppen wieder her.
 * Die alten Gruppen stehen in nick-ranks.yml, damit sie auch einen Neustart ueberstehen.
 * Nur laden, wenn LuckPerms installiert ist.
 */
final class NickRanks {

    private final ModTools plugin;
    private final File file;

    NickRanks(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "nick-ranks.yml");
    }

    /** Namen aller LuckPerms-Gruppen. */
    static List<String> groups() {
        return LuckPermsProvider.get().getGroupManager().getLoadedGroups().stream()
                .map(g -> g.getName())
                .sorted()
                .toList();
    }

    void hide(Player p) {
        String rank = plugin.getConfig().getString("nick.rank", "member");
        if (rank == null || rank.isBlank()) {
            return;
        }
        LuckPerms lp = LuckPermsProvider.get();
        if (lp.getGroupManager().getGroup(rank) == null) {
            plugin.getLogger().warning("LuckPerms-Gruppe '" + rank + "' gibt es nicht, Rolle bleibt unveraendert.");
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String key = p.getUniqueId().toString();
        if (y.contains(key)) {
            return; // schon versteckt: gespeicherte Gruppen nie ueberschreiben
        }
        User user = lp.getPlayerAdapter(Player.class).getUser(p);
        List<InheritanceNode> old = new ArrayList<>(user.getNodes(NodeType.INHERITANCE));

        List<Map<String, Object>> stored = new ArrayList<>();
        for (InheritanceNode n : old) {
            List<String> contexts = new ArrayList<>();
            for (Context c : n.getContexts()) {
                contexts.add(c.getKey() + "=" + c.getValue());
            }
            stored.add(Map.of(
                    "group", n.getGroupName(),
                    "expiry", n.hasExpiry() ? n.getExpiry().getEpochSecond() : 0L,
                    "contexts", contexts));
        }
        y.set(key, stored);
        if (!save(y)) {
            return; // ohne Sicherung nichts entfernen
        }
        old.forEach(n -> user.data().remove(n));
        user.data().add(InheritanceNode.builder(rank).build());
        lp.getUserManager().saveUser(user);
    }

    void restore(Player p) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String key = p.getUniqueId().toString();
        if (!y.contains(key)) {
            return;
        }
        LuckPerms lp = LuckPermsProvider.get();
        User user = lp.getPlayerAdapter(Player.class).getUser(p);
        new ArrayList<>(user.getNodes(NodeType.INHERITANCE)).forEach(n -> user.data().remove(n));

        for (Map<?, ?> m : y.getMapList(key)) {
            long expiry = ((Number) m.get("expiry")).longValue();
            if (expiry != 0 && expiry <= Instant.now().getEpochSecond()) {
                continue; // inzwischen abgelaufen
            }
            InheritanceNode.Builder b = InheritanceNode.builder((String) m.get("group"));
            if (expiry != 0) {
                b.expiry(expiry);
            }
            for (Object o : (List<?>) m.get("contexts")) {
                String[] kv = o.toString().split("=", 2);
                b.withContext(kv[0], kv[1]);
            }
            user.data().add(b.build());
        }
        lp.getUserManager().saveUser(user);
        y.set(key, null);
        save(y);
    }

    private boolean save(YamlConfiguration y) {
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("nick-ranks.yml konnte nicht gespeichert werden: " + e.getMessage());
            return false;
        }
    }
}
