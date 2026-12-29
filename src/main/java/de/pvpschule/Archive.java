package de.pvpschule;

import com.google.gson.Gson;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Dauerhaftes Kampfarchiv. Wird nie gekürzt. */
public final class Archive {
    public static class Entry {
        public String date = "", time = "", mode = "Sword", result = "", opponent = "";
        public int[] scores = {-1, -1, -1, -1, -1, -1};
        public int hits, taken, combo, seconds;
        /** "Fehler|Technik" */
        public List<String> problems = new ArrayList<>();
    }

    public static class Data {
        public List<Entry> fights = new ArrayList<>();
        /** Datum -> abgeschlossene Übungsrunden. */
        public Map<String, Integer> rounds = new HashMap<>();
    }

    public static final String[] PERIODS = {"Tag", "Woche", "Monat", "Jahr", "Alles"};
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static Data data;

    private static Path file() { return Store.dir().resolve("archiv.json"); }

    public static Data data() {
        if (data != null) return data;
        data = new Data();
        try {
            if (Files.exists(file())) {
                Data d = new Gson().fromJson(Files.readString(file()), Data.class);
                if (d != null) data = d;
            } else {
                migrate();
            }
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Archiv nicht lesbar: " + e);
            try {
                // Kaputte Datei aufheben, statt sie beim nächsten Speichern zu überschreiben.
                Files.copy(file(), Store.dir().resolve("archiv-defekt-" + System.currentTimeMillis() + ".json"));
            } catch (Exception copy) {
                System.err.println("[PvP-Schule] Sicherung fehlgeschlagen: " + copy);
            }
        }
        return data;
    }

    /** Kämpfe aus früheren Versionen übernehmen. Deren Datum hat kein Jahr. */
    private static void migrate() {
        LocalDate today = LocalDate.now();
        for (Stats.Fight f : Stats.fights()) {
            if (f.date.length() < 12) continue;
            int day = Integer.parseInt(f.date.substring(0, 2)), month = Integer.parseInt(f.date.substring(3, 5));
            LocalDate date = LocalDate.of(today.getYear(), month, day);
            if (date.isAfter(today)) date = date.minusYears(1);
            Entry e = new Entry();
            e.date = date.toString();
            e.time = f.date.substring(7);
            e.mode = f.mode;
            e.result = f.result;
            e.scores = f.scores;
            data.fights.add(e);
        }
    }

    private static void save() {
        try {
            Files.createDirectories(Store.dir());
            Path tmp = Store.dir().resolve("archiv.tmp");
            Files.writeString(tmp, new Gson().toJson(data));
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Archiv nicht gespeichert: " + e);
        }
    }

    static void add(Analyzer.Report r, int hits, int taken, int combo, int seconds) {
        Entry e = new Entry();
        e.date = r.date;
        e.time = r.time;
        e.mode = r.mode;
        e.result = r.result;
        e.opponent = r.opponent;
        e.scores = r.scores;
        e.hits = hits;
        e.taken = taken;
        e.combo = combo;
        e.seconds = seconds;
        for (Analyzer.Problem p : r.problems) {
            e.problems.add(p.title() + "|" + (p.techniques().isEmpty() ? "" : p.techniques().get(0)));
        }
        data().fights.add(e);
        save();
    }

    static void round() {
        data().rounds.merge(LocalDate.now().toString(), 1, Integer::sum);
        save();
    }

    /** Erster Tag des Zeitraums; back = wie viele Zeiträume zurück. */
    public static LocalDate from(int period, int back) {
        LocalDate today = LocalDate.now();
        return switch (period) {
            case 0 -> today.minusDays(back);
            case 1 -> today.minusWeeks(back).with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
            case 2 -> today.minusMonths(back).withDayOfMonth(1);
            case 3 -> today.minusYears(back).withDayOfYear(1);
            default -> LocalDate.of(2000, 1, 1);
        };
    }

    /** Erster Tag nach dem Zeitraum. */
    private static LocalDate to(int period, LocalDate from) {
        return switch (period) {
            case 0 -> from.plusDays(1);
            case 1 -> from.plusWeeks(1);
            case 2 -> from.plusMonths(1);
            case 3 -> from.plusYears(1);
            default -> LocalDate.of(3000, 1, 1);
        };
    }

    public static String label(int period, int back) {
        LocalDate f = from(period, back);
        return switch (period) {
            case 0 -> f.format(DAY);
            case 1 -> f.format(DAY) + " - " + f.plusDays(6).format(DAY);
            case 2 -> String.format("%02d/%d", f.getMonthValue(), f.getYear());
            case 3 -> "" + f.getYear();
            default -> "Gesamte Zeit";
        };
    }

    private static boolean inside(String date, int period, int back) {
        LocalDate f = from(period, back);
        return date.compareTo(f.toString()) >= 0 && date.compareTo(to(period, f).toString()) < 0;
    }

    /** mode = null bedeutet alle Modi. */
    public static List<Entry> select(int period, int back, String mode) {
        return data().fights.stream().filter(e -> inside(e.date, period, back) && (mode == null || e.mode.equals(mode))).toList();
    }

    public static int rounds(int period, int back) {
        return data().rounds.entrySet().stream().filter(e -> inside(e.getKey(), period, back)).mapToInt(Map.Entry::getValue).sum();
    }

    public static int wins(List<Entry> list) {
        return (int) list.stream().filter(e -> e.result.equals("Sieg")).count();
    }

    /** Siegquote nur aus entschiedenen Kämpfen, -1 ohne solche. */
    public static int winRate(List<Entry> list) {
        int decided = (int) list.stream().filter(e -> e.result.equals("Sieg") || e.result.equals("Niederlage")).count();
        return decided == 0 ? -1 : wins(list) * 100 / decided;
    }

    public static int average(List<Entry> list, int category) {
        return (int) Math.round(list.stream().mapToInt(e -> e.scores[category]).filter(v -> v >= 0).average().orElse(-1));
    }

    /** Häufigste Fehler: "Fehler|Technik" nach Anzahl sortiert. */
    public static List<Map.Entry<String, Integer>> mistakes(List<Entry> list) {
        Map<String, Integer> count = new HashMap<>();
        Map<String, String> drill = new HashMap<>();
        for (Entry e : list) {
            for (String p : e.problems) {
                String[] part = p.split("\\|", 2);
                count.merge(part[0], 1, Integer::sum);
                if (part.length > 1) drill.put(part[0], part[1]);
            }
        }
        return count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                .map(e -> Map.entry(e.getKey() + "|" + drill.getOrDefault(e.getKey(), ""), e.getValue())).toList();
    }

    public static int longestWinStreak() {
        int best = 0, now = 0;
        for (Entry e : data().fights) {
            if (e.result.equals("Sieg")) best = Math.max(best, ++now);
            else if (e.result.equals("Niederlage")) now = 0;
        }
        return best;
    }

    public static int currentWinStreak() {
        int now = 0;
        for (Entry e : data().fights) {
            if (e.result.equals("Sieg")) now++;
            else if (e.result.equals("Niederlage")) now = 0;
        }
        return now;
    }

    /** Als Tabelle für Excel o. Ä. speichern. */
    public static String export() {
        StringBuilder out = new StringBuilder("\uFEFFDatum;Zeit;Modus;Ergebnis;Gegner;Treffer;Kassiert;Combo;Sekunden;" + String.join(";", Stats.CATEGORIES) + "\n");
        for (Entry e : data().fights) {
            out.append(String.join(";", e.date, e.time, e.mode, e.result, e.opponent.replace(";", ",")))
                    .append(';').append(e.hits).append(';').append(e.taken).append(';').append(e.combo).append(';').append(e.seconds);
            for (int v : e.scores) out.append(';').append(v < 0 ? "" : v);
            out.append('\n');
        }
        try {
            Files.createDirectories(Store.dir());
            Files.writeString(Store.dir().resolve("kaempfe.csv"), out.toString());
            return "Gespeichert: config/pvpschule/kaempfe.csv";
        } catch (Exception ex) {
            return "Export fehlgeschlagen (Datei noch geöffnet?)";
        }
    }
}
