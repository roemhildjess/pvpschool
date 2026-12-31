package de.pvpschule;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Website-Inhalte und gespeicherte Einstellungen. */
public final class Store {
    public static class Tech { public String mode, name, text, warn, steps; }
    public static class Data {
        public List<Tech> tech;
        public Map<String, List<String>> counters, pages, path;
        public List<String> quiz;
    }
    public static class Config {
        /** -1 = Wert aus Minecraft übernehmen. */
        public int aimSens = -1;
        public int x = 6, y = 6, scale = 100, goal = 10;
        public boolean hud = true, background = true, feedback = true, mistake = true, analyzer = true, autoAnalyze = true, strict = true, debug = false;
        public Set<String> known = new HashSet<>();
        public Map<String, Integer> best = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static Data data;
    public static Config cfg = new Config();

    public static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("pvpschule"); }

    /** Eine unlesbare Datei sichern, bevor das nächste Speichern sie ersetzt. */
    static void backup(String name) {
        try {
            Files.copy(dir().resolve(name), dir().resolve(name + ".defekt-" + System.currentTimeMillis()));
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Sicherung von " + name + " fehlgeschlagen: " + e);
        }
    }

    public static void load() {
        try (InputStream in = Store.class.getResourceAsStream("/assets/pvpschule/data.json");
             Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            data = GSON.fromJson(r, Data.class);
        } catch (Exception e) {
            throw new IllegalStateException("data.json fehlt", e);
        }
        try {
            Path file = dir().resolve("config.json");
            if (Files.exists(file)) {
                Config c = GSON.fromJson(Files.readString(file), Config.class);
                if (c != null) cfg = c;
                // Von Hand verstellte Werte abfangen.
                cfg.goal = Math.max(1, Math.min(100, cfg.goal));
                cfg.scale = Math.max(50, Math.min(200, cfg.scale));
            }
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Config nicht lesbar: " + e);
            backup("config.json");
        }
    }

    public static void save() {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve("config.json"), GSON.toJson(cfg));
        } catch (Exception e) {
            System.err.println("[PvP-Schule] Speichern fehlgeschlagen: " + e);
        }
    }

    public static Tech find(String name) {
        String q = name.trim().toLowerCase(Locale.ROOT);
        for (Tech t : data.tech) if (t.name.toLowerCase(Locale.ROOT).equals(q)) return t;
        for (Tech t : data.tech) if (t.name.toLowerCase(Locale.ROOT).contains(q)) return t;
        return null;
    }
}
