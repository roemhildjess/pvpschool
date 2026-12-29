package de.pvpschule;

import com.google.gson.Gson;

import java.nio.file.Files;
import java.util.*;

/** Gespeicherte Kämpfe und daraus abgeleitete Lernpläne. */
public final class Stats {
    public static final String[] MODES = {"Sword", "Axe", "UHC", "SMP", "DSMP", "Neth Pot", "Pot", "Mace", "Crystal", "Cart", "Spear"};
    public static final String[] CATEGORIES = {"Aim", "Timing", "Angriff", "Abwehr", "Heilung", "Tausch"};

    public static class Fight {
        public String mode = "Sword", result = "", date = "";
        public int[] scores = new int[6];
    }

    public static class Data {
        public List<Fight> fights = new ArrayList<>();
    }

    /** Ein Eintrag im Lernplan. */
    public record Task(Store.Tech tech, String reason) {}

    private static Data data;

    public static List<Fight> fights() {
        if (data == null) {
            data = new Data();
            try {
                var file = Store.dir().resolve("stats.json");
                if (Files.exists(file)) {
                    Data d = new Gson().fromJson(Files.readString(file), Data.class);
                    if (d != null && d.fights != null) data = d;
                }
            } catch (Exception e) {
                System.err.println("[PvP-Schule] Statistik nicht lesbar: " + e);
            }
        }
        return data.fights;
    }

    public static void add(Fight f) {
        fights().add(f);
        while (data.fights.size() > 200) data.fights.remove(0);
        try {
            Files.createDirectories(Store.dir());
            Files.writeString(Store.dir().resolve("stats.json"), new Gson().toJson(data));
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Statistik nicht gespeichert: " + e);
        }
    }

    /** Die letzten fünf Kämpfe eines Modus. */
    public static List<Fight> recent(String mode) {
        List<Fight> list = new ArrayList<>(fights().stream().filter(f -> f.mode.equals(mode)).toList());
        return list.subList(Math.max(0, list.size() - 5), list.size());
    }

    public static int average(List<Fight> list, int category) {
        int sum = 0, n = 0;
        for (Fight f : list) {
            if (f.scores[category] >= 0) {
                sum += f.scores[category];
                n++;
            }
        }
        return n == 0 ? -1 : sum / n;
    }

    public static List<String> techniques(String category, String mode) {
        return switch (category) {
            case "Aim" -> List.of("S-Tap", "Uppercut");
            case "Timing" -> List.of("Hit Select", "Standard-Crit");
            case "Angriff" -> List.of("W-Tap", "Standard-Crit");
            case "Abwehr" -> List.of("Jump Reset", "S-Crit");
            case "Heilung" -> mode.contains("Pot") ? List.of("Healing Potion", "Gapping") : List.of("Gapping", "Eating");
            default -> List.of("Hit Select", "S-Tap");
        };
    }

    private static List<String> basics(String mode) {
        return switch (mode) {
            case "Axe" -> List.of("Stun", "Autohit", "Instant Shield", "Standard-Crit", "Backstab");
            case "UHC" -> List.of("Stun-Web", "Lava", "Water", "W-Tap", "Predict-Web");
            case "SMP" -> List.of("W-Tap", "Pearl Catch", "Mending", "Gapping");
            case "DSMP" -> List.of("Stun-Web", "Cooldown Trick", "W-Tap", "Pearl Catch");
            case "Neth Pot", "Pot" -> List.of("W-Tap", "Healing Potion", "Potting", "Jump Reset");
            case "Mace" -> List.of("Stun Slam", "Attribute Swap", "Density Swap and Double Mace", "Pearl Catch");
            case "Crystal" -> List.of("Hit Crystal", "Safe Anchor", "Jump Reset", "Pearl Catch");
            case "Cart" -> List.of("Flame Cart", "Instant Cart", "W-Tap");
            case "Spear" -> List.of("Jab", "Charge Attack", "Lunge Jump", "Spear Mace");
            default -> List.of("W-Tap", "S-Tap", "Standard-Crit", "Jump Reset", "Hit Select");
        };
    }

    /** Schwächen zuerst, danach die Grundlagen des Modus, die noch nicht sitzen. */
    public static List<Task> plan(String mode) {
        Map<String, Task> out = new LinkedHashMap<>();
        List<Fight> list = recent(mode);
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5));
        order.sort(Comparator.comparingInt(i -> average(list, i)));
        for (int i : order) {
            int avg = average(list, i);
            if (avg < 0 || avg >= 70) continue;
            for (String name : techniques(CATEGORIES[i], mode)) {
                put(out, name, "Schwäche " + CATEGORIES[i] + ": " + avg + "/100 in " + list.size() + " Kämpfen");
            }
        }
        for (String name : basics(mode)) {
            if (!Store.cfg.known.contains(name)) put(out, name, "Grundlage für " + mode);
        }
        return new ArrayList<>(out.values());
    }

    private static void put(Map<String, Task> out, String name, String reason) {
        for (Store.Tech t : Store.data.tech) {
            if (t.name.equals(name)) {
                out.putIfAbsent(name, new Task(t, reason));
                return;
            }
        }
    }
}
