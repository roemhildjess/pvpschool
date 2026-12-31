package de.pvpschule;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.time.LocalDate;
import java.util.*;

/** Tagesziele und Gegner-Notizbuch. */
public final class Extra {
    public static class Daily {
        public String date = "", completed = "";
        public List<String> tasks = new ArrayList<>(), done = new ArrayList<>();
        public int streak;
    }

    public static class Rival {
        public String name = "", mode = "Sword";
        public int wins, losses;
        public Map<String, Integer> moves = new HashMap<>();
    }

    public static class Save {
        public Daily daily = new Daily();
        public Map<String, Rival> rivals = new LinkedHashMap<>();
    }

    private static Save data;

    public static Save data() {
        if (data == null) {
            data = new Save();
            try {
                var file = Store.dir().resolve("extra.json");
                if (Files.exists(file)) {
                    Save s = new Gson().fromJson(Files.readString(file), Save.class);
                    if (s != null) data = s;
                }
            } catch (Exception e) {
                System.err.println("[PvP-Schule] extra.json nicht lesbar: " + e);
                Store.backup("extra.json");
            }
        }
        return data;
    }

    public static void save() {
        try {
            Files.createDirectories(Store.dir());
            Files.writeString(Store.dir().resolve("extra.json"), new Gson().toJson(data()));
        } catch (Exception e) {
            System.err.println("[PvP-Schule] extra.json nicht gespeichert: " + e);
        }
    }

    /** Drei Übungen pro Tag aus dem Lernplan des zuletzt gespielten Modus. */
    public static Daily daily() {
        Daily d = data().daily;
        String today = LocalDate.now().toString();
        // Serie verfällt, wenn gestern nichts abgeschlossen wurde.
        if (!d.completed.equals(today) && !d.completed.equals(LocalDate.now().minusDays(1).toString())) d.streak = 0;
        if (!today.equals(d.date)) {
            d.date = today;
            d.done.clear();
            d.tasks.clear();
            List<Stats.Fight> fights = Stats.fights();
            String mode = fights.isEmpty() ? "Sword" : fights.get(fights.size() - 1).mode;
            for (Stats.Task t : Stats.plan(mode)) {
                if (d.tasks.size() < 3) d.tasks.add(t.tech().name);
            }
            save();
        }
        return d;
    }

    /** Eine volle Übungs- oder Trainerrunde ist fertig. */
    public static void practised(String name) {
        Archive.round();
        Daily d = daily();
        if (!d.tasks.contains(name) || d.done.contains(name)) return;
        d.done.add(name);
        boolean all = d.done.size() == d.tasks.size();
        if (all) {
            d.streak++;
            d.completed = d.date;
        }
        save();
        say(all ? "Tagesziel geschafft! Serie: " + d.streak + " Tage" : "Tagesziel " + d.done.size() + "/" + d.tasks.size());
    }

    static void say(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(Component.literal("§6[PvP-Schule] §f" + text));
    }

    /** Häufigste Aktion eines Gegners, sonst leer. */
    public static List<String> topMoves(Rival r) {
        return r.moves.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(3).map(Map.Entry::getKey).toList();
    }

    /** Zu Kampfbeginn: was du gegen diesen Gegner schon weißt. */
    static void announce(String name) {
        Rival r = data().rivals.get(name);
        if (r == null) return;
        String text = name + ": bisher " + r.wins + " Siege, " + r.losses + " Niederlagen.";
        List<String> top = topMoves(r);
        if (!top.isEmpty()) text += " Er nutzt oft " + top.get(0) + " -> " + Moves.counter(top.get(0), r.mode);
        say(text);
    }

    static void record(Analyzer.Report report) {
        if (report.opponent.equals("unbekannt")) return;
        Rival r = data().rivals.computeIfAbsent(report.opponent, k -> new Rival());
        r.name = report.opponent;
        r.mode = report.mode;
        if (report.result.equals("Sieg")) r.wins++;
        if (report.result.equals("Niederlage")) r.losses++;
        for (Moves.Move m : report.moves) r.moves.merge(m.what(), 1, Integer::sum);
        save();
    }
}
