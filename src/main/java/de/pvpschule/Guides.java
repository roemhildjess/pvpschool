package de.pvpschule;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Ausführliche Lösung je Fehler: Ursache, Schritte, Übung und nur wirklich passende Techniken. */
public final class Guides {
    public record Guide(String why, List<String> steps, String exercise, List<String> drills) {}

    private static Map<String, Guide> all;

    public static Guide get(String title) {
        if (all == null) load();
        return all.get(title);
    }

    private static void load() {
        all = new HashMap<>();
        try (InputStream in = Guides.class.getResourceAsStream("/assets/pvpschule/guides.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String title = null, why = "", exercise = "";
            List<String> steps = new ArrayList<>();
            for (String line; (line = r.readLine()) != null; ) {
                if (line.startsWith("# ")) {
                    title = line.substring(2).trim();
                    steps = new ArrayList<>();
                } else if (line.startsWith("why:")) why = line.substring(4).trim();
                else if (line.startsWith("step:")) steps.add(line.substring(5).trim());
                else if (line.startsWith("ex:")) exercise = line.substring(3).trim();
                else if (line.startsWith("drills:") && title != null) {
                    List<String> drills = Arrays.stream(line.substring(7).split(";")).map(String::trim).filter(s -> !s.isEmpty()).toList();
                    all.put(title, new Guide(why, steps, exercise, drills));
                }
            }
        } catch (Exception e) {
            System.err.println("[PvP-Schule] guides.txt nicht lesbar: " + e);
        }
    }

    /** Passende Übungen im Modus. Aim-Übungen hängen von der Art des Fehlschlags ab und kommen aus der Auswertung. */
    public static List<String> drills(String title, String mode, List<String> fallback) {
        Guide g = get(title);
        List<String> aim = fallback.stream().filter(n -> n.startsWith("Aim: ")).toList();
        if (g == null) return fallback;
        List<String> out = new ArrayList<>(aim);
        for (String name : g.drills) if (Recommend.allowed(name, mode)) out.add(name);
        return out;
    }
}
