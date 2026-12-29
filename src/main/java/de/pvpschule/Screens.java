package de.pvpschule;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

/** Eigene, flache Oberfläche: gezeichnet wird jedes Bild neu, Klicks treffen die gemerkten Flächen. */
public final class Screens {
    static final int BG = 0xF0101418, PANEL = 0xFF1B2128, HOVER = 0xFF2A333D, ACCENT = 0xFFF0B92B,
            WHITE = 0xFFFFFFFF, GREY = 0xFF9AA8B6, GREEN = 0xFF5FD068, RED = 0xFFFF6B5E, BLUE = 0xFF7CC4F5;

    private record Area(int x, int y, int w, int h, Runnable action) {}

    static abstract class Base extends Screen {
        final Screen parent;
        private final List<Area> areas = new ArrayList<>();
        int scroll, maxScroll, left, width0, mouseX, mouseY;
        private int top, bottom;

        Base(String title, Screen parent) {
            super(Component.literal(title));
            this.parent = parent;
        }

        /** Inhalt ab Höhe y zeichnen, Rückgabe: Ende des Inhalts. */
        abstract int content(GuiGraphicsExtractor g, int y);

        int header() { return 30; }

        void open(Screen s) { minecraft.gui.setScreen(s); }

        @Override public void onClose() { minecraft.gui.setScreen(parent); }
        @Override public boolean isPauseScreen() { return false; }

        @Override public boolean mouseScrolled(double mx, double my, double h, double v) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (v * 24)));
            return true;
        }

        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            for (int i = areas.size() - 1; i >= 0; i--) {
                Area a = areas.get(i);
                if (event.x() >= a.x && event.x() < a.x + a.w && event.y() >= a.y && event.y() < a.y + a.h) {
                    a.action.run();
                    return true;
                }
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            mouseX = mx;
            mouseY = my;
            width0 = Math.min(380, width - 16);
            left = (width - width0) / 2;
            g.fill(left - 8, 0, left + width0 + 8, height, BG);
            super.extractRenderState(g, mx, my, delta);
            areas.clear();
            top = header();
            bottom = height - 6;
            g.text(font, getTitle(), left + 2, 9, ACCENT);
            button(g, left + width0 - 56, 3, 56, parent == null ? "Schließen" : "Zurück", PANEL, this::onClose);
            g.enableScissor(0, top, width, bottom);
            int end = content(g, top + 2 - scroll);
            g.disableScissor();
            maxScroll = Math.max(0, end + scroll - bottom);
            scroll = Math.min(scroll, maxScroll);
        }

        private void area(int x, int y, int w, int h, Runnable action) {
            areas.add(new Area(x, y, w, h, action));
        }

        /** Weggescrollte Flächen unter der Kopfzeile sind nicht klickbar; die Kopfzeile selbst (y < 22) schon. */
        private boolean visible(int y, int h) {
            return y == 3 || y + h > header() + 2 && y < height - 8 && y >= header() - 4;
        }

        private boolean over(int x, int y, int w, int h) {
            return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        }

        void button(GuiGraphicsExtractor g, int x, int y, int w, String label, int color, Runnable action) {
            boolean hover = over(x, y, w, 18);
            g.fill(x, y, x + w, y + 18, hover ? HOVER : color);
            g.fill(x, y + 17, x + w, y + 18, hover ? ACCENT : 0xFF333D48);
            g.text(font, label, x + (w - font.width(label)) / 2, y + 5, WHITE);
            if (visible(y, 18)) area(x, y, w, 18, action);
        }

        /** Klickbare Karte mit Farbstreifen. */
        void card(GuiGraphicsExtractor g, int x, int y, int w, String title, String sub, int stripe, Runnable action) {
            boolean hover = action != null && over(x, y, w, 32);
            g.fill(x, y, x + w, y + 32, hover ? HOVER : PANEL);
            g.fill(x, y, x + 3, y + 32, stripe);
            g.text(font, title, x + 9, y + 6, WHITE);
            g.text(font, clip(sub, w - 14), x + 9, y + 19, GREY);
            if (action != null && visible(y, 32)) area(x, y, w, 32, action);
        }

        private String clip(String s, int w) {
            if (font.width(s) <= w) return s;
            while (!s.isEmpty() && font.width(s + "...") > w) s = s.substring(0, s.length() - 1);
            return s + "...";
        }

        int text(GuiGraphicsExtractor g, String s, int y, int color) {
            for (FormattedCharSequence line : font.split(Component.literal(s), width0 - 12)) {
                g.text(font, line, left + 6, y, color);
                y += 11;
            }
            return y;
        }

        int heading(GuiGraphicsExtractor g, String s, int y) {
            g.text(font, s, left + 2, y + 6, BLUE);
            g.fill(left, y + 17, left + width0, y + 18, 0xFF333D48);
            return y + 24;
        }

        int bar(GuiGraphicsExtractor g, String label, int value, int y) {
            g.text(font, label, left + 6, y, WHITE);
            int x = left + 80, w = width0 - 130;
            g.fill(x, y, x + w, y + 8, PANEL);
            if (value >= 0) g.fill(x, y, x + w * value / 100, y + 8, value >= 70 ? GREEN : value >= 45 ? ACCENT : RED);
            g.text(font, value < 0 ? "-" : value + "", x + w + 8, y, GREY);
            return y + 13;
        }
    }

    public static class Main extends Base {
        public Main() { super("Die PvP-Schule", null); }

        @Override int content(GuiGraphicsExtractor g, int y) {
            int w = (width0 - 6) / 2, right = left + w + 6;
            if (Drills.active != null) {
                card(g, left, y, width0, "■ Übung beenden", Drills.active.name + ": " + Drills.ok + "/" + Drills.tries + " richtig", RED, Drills::stop);
                y += 36;
            }
            if (Analyzer.running) {
                card(g, left, y, width0, "■ Kampf-Analyse beenden und auswerten", Analyzer.live(), RED, () -> {
                    Analyzer.finish(Minecraft.getInstance(), "Von Hand beendet");
                });
            } else {
                card(g, left, y, width0, "▶ 1v1-Analyse starten", "Beobachtet dich und deinen Gegner bis Sieg oder Niederlage", GREEN, () -> {
                    Analyzer.start(true);
                    minecraft.gui.setScreen(null);
                });
            }
            y += 36;
            card(g, left, y, w, "Techniken", "Alle Techniken mit Üben", ACCENT, () -> open(new Techniques(this)));
            card(g, right, y, w, "Mein Lernplan", "Pro Modus, aus deinen Kämpfen", ACCENT, () -> open(new PlanScreen(this)));
            y += 36;
            card(g, left, y, w, "Auswertungen heute", Stats.today().isEmpty() ? "Noch kein Kampf" : Stats.today().size() + " Kämpfe", BLUE, () -> open(report(this)));
            card(g, right, y, w, "Übungsversuche", Drills.history.size() + " gespeichert", BLUE, () -> open(history(this)));
            y += 36;
            card(g, left, y, w, "Konter", "Er macht das, du machst das", GREY, () -> open(new Pages(this, "Konter", Store.data.counters)));
            card(g, right, y, w, "Wissen", "Items, Fehler, Wörterbuch", GREY, () -> open(new Pages(this, "Wissen", Store.data.pages)));
            y += 36;
            card(g, left, y, w, "Aim Trainer", "6 Übungen von der Website", ACCENT, () -> open(new AimTrainer(this, "Flick")));
            card(g, right, y, w, "Quiz", "Teste dein Wissen", GREY, () -> open(new Quiz(this)));
            y += 36;
            card(g, left, y, width0, "Einstellungen", "HUD, Debug, Analyse", GREY, () -> open(new HudSettings(this)));
            return y + 36;
        }
    }

    public static Screen report(Screen parent) { return new ReportScreen(parent); }

    static class ReportScreen extends Base {
        private int tab, index = -1;
        private boolean list;

        ReportScreen(Screen parent) { super("Kampf-Auswertung", parent); }

        @Override int content(GuiGraphicsExtractor g, int y) {
            List<Analyzer.Report> all = Stats.today();
            if (all.isEmpty()) return text(g, "Heute noch keine Auswertung. Starte im Menü die 1v1-Analyse.", y + 6, WHITE);
            if (index < 0 || index >= all.size()) index = all.size() - 1;
            int third = (width0 - 6) / 3;
            button(g, left, y, third, "◀ Früher", PANEL, () -> { index = Math.max(0, index - 1); list = false; scroll = 0; });
            button(g, left + third + 3, y, third, list ? "Zurück zum Kampf" : "Alle heute (" + all.size() + ")", list ? HOVER : PANEL,
                    () -> { list = !list; scroll = 0; });
            button(g, left + 2 * (third + 3), y, third, "Später ▶", PANEL, () -> { index = Math.min(all.size() - 1, index + 1); list = false; scroll = 0; });
            y += 24;
            if (list) {
                String common = Stats.commonProblem();
                if (!common.isEmpty()) y = text(g, "Heute am häufigsten: " + common, y, ACCENT) + 4;
                for (int i = all.size() - 1; i >= 0; i--) {
                    int n = i;
                    Analyzer.Report other = all.get(i);
                    card(g, left, y, width0, other.time + "  " + other.result + " gegen " + other.opponent + " (" + other.mode + ")",
                            other.problems.isEmpty() ? "Keine groben Fehler" : other.problems.size() + " Fehler, zuerst: " + other.problems.get(0).title(),
                            other.result.equals("Sieg") ? GREEN : other.result.equals("Niederlage") ? RED : GREY,
                            () -> { index = n; list = false; scroll = 0; });
                    y += 36;
                }
                return y;
            }
            Analyzer.Report r = all.get(index);
            y = text(g, "Kampf " + (index + 1) + " von " + all.size() + " um " + r.time + " Uhr", y, GREY) + 2;
            y = text(g, r.headline, y, ACCENT) + 4;
            String[] tabs = {"Fehler", "Modus", "Vergleich", "Verlauf", "Konter"};
            int w = (width0 - 12) / 5;
            for (int i = 0; i < 5; i++) {
                int n = i;
                button(g, left + i * (w + 3), y, w, tabs[i], tab == i ? HOVER : PANEL, () -> { tab = n; scroll = 0; });
            }
            y += 24;
            if (tab == 0) {
                for (int i = 0; i < 6; i++) {
                    if (i != 4 || !Stats.noHealing(r.mode)) y = bar(g, Stats.CATEGORIES[i], r.scores[i], y);
                }
                y = heading(g, r.problems.isEmpty() ? "Keine groben Fehler erkannt" : "Das lief falsch (klicken zum Üben)", y);
                int number = 1;
                for (Analyzer.Problem p : r.problems) {
                    String level = p.severity() == 3 ? " (wichtig)" : p.severity() == 2 ? " (mittel)" : " (klein)";
                    y = text(g, number++ + ". " + p.title() + level, y, p.severity() == 3 ? RED : ACCENT);
                    y = text(g, p.text(), y, WHITE);
                    y = text(g, "Besser: " + p.fix(), y, GREEN) + 2;
                    if (!p.technique().isEmpty()) {
                        button(g, left + 6, y, width0 - 12, "Üben: " + p.technique(), PANEL, () -> practise(p.technique()));
                        y += 24;
                    } else y += 6;
                }
                if (!r.strengths.isEmpty()) {
                    y = heading(g, "Das war gut", y);
                    for (String s : r.strengths) y = text(g, "✔ " + s, y, GREEN) + 2;
                    y += 4;
                }
                button(g, left, y, width0, "Lernplan für " + r.mode + " ansehen", PANEL, () -> open(new PlanScreen(this)));
                y += 22;
            } else if (tab == 1) {
                for (String s : r.details) y = s.contains(":") ? text(g, s, y, WHITE) + 3 : heading(g, s, y);
            } else if (tab == 2) {
                y = row(g, "", "Du", r.opponent, y, GREY);
                for (Analyzer.Row row : r.rows) y = row(g, row.label(), row.mine(), row.theirs(), y, WHITE);
                y = text(g, "~ = geschätzt, - = nicht messbar", y + 4, GREY);
            } else {
                for (String s : tab == 3 ? r.timeline : r.counters) y = text(g, s, y, WHITE) + 3;
            }
            return y;
        }

        private int row(GuiGraphicsExtractor g, String a, String b, String c, int y, int color) {
            g.fill(left, y - 2, left + width0, y + 10, PANEL);
            g.text(font, a, left + 6, y, color);
            g.text(font, b, left + width0 / 2, y, GREEN);
            g.text(font, c, left + width0 * 3 / 4, y, RED);
            return y + 14;
        }
    }

    static void practise(String name) {
        if (name.startsWith("Aim: ")) {
            Minecraft mc = Minecraft.getInstance();
            mc.gui.setScreen(new AimTrainer(mc.gui.screen(), name.substring(5)));
            return;
        }
        Store.Tech t = Store.find(name);
        if (t == null) return;
        Drills.start(t);
        Minecraft.getInstance().gui.setScreen(null);
    }

    static class PlanScreen extends Base {
        private static int mode = -1;

        PlanScreen(Screen parent) {
            super("Mein Lernplan", parent);
            if (mode < 0 || Analyzer.last != null) {
                String wanted = Analyzer.last != null ? Analyzer.last.mode : "Sword";
                mode = Math.max(0, List.of(Stats.MODES).indexOf(wanted));
            }
        }

        @Override int content(GuiGraphicsExtractor g, int y) {
            int w = (width0 - 15) / 6;
            for (int i = 0; i < Stats.MODES.length; i++) {
                int n = i;
                button(g, left + (i % 6) * (w + 3), y + (i / 6) * 21, w, Stats.MODES[i], mode == i ? HOVER : PANEL, () -> { mode = n; scroll = 0; });
            }
            y += 44;
            String name = Stats.MODES[mode];
            List<Stats.Fight> list = Stats.recent(name);
            long wins = list.stream().filter(f -> f.result.equals("Sieg")).count();
            y = text(g, list.isEmpty() ? "Noch keine Kämpfe in " + name + ". Der Plan zeigt die Grundlagen."
                    : "Letzte " + list.size() + " Kämpfe, " + wins + " Siege", y, GREY) + 3;
            if (!list.isEmpty()) {
                for (int i = 0; i < 6; i++) {
                    if (i != 4 || !Stats.noHealing(name)) y = bar(g, Stats.CATEGORIES[i], Stats.average(list, i), y);
                }
            }
            y = heading(g, "Als Nächstes üben", y);
            List<Stats.Task> plan = Stats.plan(name);
            if (plan.isEmpty()) y = text(g, "Alles abgehakt. Kämpfe weiter, dann kommen neue Aufgaben.", y, GREEN);
            int n = 1;
            for (Stats.Task t : plan) {
                Integer best = Store.cfg.best.get(t.tech().name);
                String title = n++ + ". " + t.tech().name + (best == null ? "" : "  (Bestwert " + best + " %)");
                card(g, left, y, width0, title, t.reason(), t.reason().startsWith("Schwäche") ? RED : ACCENT, () -> {
                    if (t.tech().name.startsWith("Aim: ")) practise(t.tech().name);
                    else open(detail(this, t.tech()));
                });
                y += 36;
            }
            List<String> path = Store.data.path.get(name);
            if (path != null) {
                y = heading(g, "Lernpfad " + name, y);
                for (String s : path) y = text(g, "• " + s, y, WHITE) + 2;
            }
            return y;
        }
    }

    static class Techniques extends Base {
        private static String mode = "Sword", query = "";

        Techniques(Screen parent) { super("Techniken", parent); }

        @Override int header() { return 52; }

        @Override protected void init() {
            int w = Math.min(380, width - 16);
            EditBox search = new EditBox(font, (width - w) / 2, 28, w, 18, Component.literal("Suche"));
            search.setValue(query);
            search.setHint(Component.literal("Suchen..."));
            search.setResponder(s -> { query = s; scroll = 0; });
            addRenderableWidget(search);
        }

        @Override int content(GuiGraphicsExtractor g, int y) {
            List<String> modes = Store.data.tech.stream().map(t -> t.mode).distinct().toList();
            button(g, left, y, width0, "Modus: " + mode + "  (klicken zum Wechseln)", PANEL, () -> {
                mode = modes.get((modes.indexOf(mode) + 1) % modes.size());
                query = "";
                scroll = 0;
                rebuildWidgets();
            });
            y += 24;
            String q = query.toLowerCase(Locale.ROOT);
            for (Store.Tech t : Store.data.tech) {
                if (q.isEmpty() ? !t.mode.equals(mode) : !(t.name + " " + t.text).toLowerCase(Locale.ROOT).contains(q)) continue;
                boolean known = Store.cfg.known.contains(t.name);
                card(g, left, y, width0, (known ? "✔ " : "") + t.name, (Drills.hasRule(t.name) ? "Automatisch: " : "Selbst zählen: ") + t.text,
                        known ? GREEN : Drills.hasRule(t.name) ? ACCENT : GREY, () -> open(detail(this, t)));
                y += 36;
            }
            return y;
        }
    }

    static Screen detail(Screen parent, Store.Tech tech) {
        return new Base(tech.name, parent) {
            @Override int content(GuiGraphicsExtractor g, int y) {
                int w = (width0 - 6) / 2;
                button(g, left, y, w, "▶ Üben", PANEL, () -> practise(tech.name));
                boolean known = Store.cfg.known.contains(tech.name);
                button(g, left + w + 6, y, w, known ? "✔ Kann ich" : "Als gekonnt markieren", PANEL, () -> {
                    if (!Store.cfg.known.remove(tech.name)) Store.cfg.known.add(tech.name);
                    Store.save();
                });
                y = heading(g, "So geht's", y + 20);
                y = text(g, tech.text, y, WHITE) + 3;
                if (!tech.warn.isEmpty()) y = text(g, "Vorsicht: " + tech.warn, y, RED) + 3;
                int i = 1;
                for (String s : tech.steps.split(";")) {
                    String[] p = s.split("=", 2);
                    if (p.length == 2) y = text(g, i++ + ". " + (p[0].isEmpty() ? "" : "[" + p[0] + "] ") + p[1], y, WHITE) + 3;
                }
                Integer best = Store.cfg.best.get(tech.name);
                if (best != null) y = text(g, "Dein Bestwert: " + best + " %", y, GREEN);
                return y;
            }
        };
    }

    public static Screen history(Screen parent) {
        return lines(parent, "Übungsversuche", Drills.history.isEmpty()
                ? List.of("Noch keine Versuche. Starte eine Übung.") : Drills.history);
    }

    private static Screen lines(Screen parent, String title, List<String> lines) {
        return new Base(title, parent) {
            @Override int content(GuiGraphicsExtractor g, int y) {
                for (String line : lines) {
                    String[] part = line.split("\\|", 2);
                    if (part.length == 2) y = text(g, part[0].trim(), y + 2, BLUE);
                    y = text(g, part[part.length - 1].trim(), y, WHITE) + 5;
                }
                return y;
            }
        };
    }

    static class Pages extends Base {
        private final Map<String, List<String>> pages;

        Pages(Screen parent, String title, Map<String, List<String>> pages) {
            super(title, parent);
            this.pages = pages;
        }

        @Override int content(GuiGraphicsExtractor g, int y) {
            for (var e : pages.entrySet()) {
                button(g, left, y, width0, e.getKey(), PANEL, () ->
                        open(lines(this, e.getKey(), e.getValue().stream().map(s -> s.replace("=", " | ")).toList())));
                y += 22;
            }
            return y;
        }
    }

    static class Quiz extends Base {
        private static int index, points;
        private static String answer = "";

        Quiz(Screen parent) { super("Quiz", parent); }

        @Override int content(GuiGraphicsExtractor g, int y) {
            if (index >= Store.data.quiz.size()) {
                y = text(g, "Fertig: " + points + " von " + index + " richtig", y + 8, ACCENT);
                button(g, left, y + 8, width0, "Nochmal", PANEL, () -> { index = points = 0; answer = ""; });
                return y + 30;
            }
            String[] q = Store.data.quiz.get(index).split("\\|");
            y = text(g, (index + 1) + "/" + Store.data.quiz.size() + ": " + q[1], y + 6, WHITE) + 6;
            List<String> options = new ArrayList<>(List.of(q[2], q[3], q[4]));
            Collections.shuffle(options, new Random(index * 31L + 7));
            for (String o : options) {
                button(g, left, y, width0, o, PANEL, () -> {
                    boolean right = o.equals(q[2]);
                    if (right) points++;
                    answer = (right ? "Richtig! " : "Falsch, richtig: " + q[2] + ". ") + q[5];
                    index++;
                });
                y += 22;
            }
            return text(g, answer, y + 6, BLUE);
        }
    }

    public static class HudSettings extends Base {
        public HudSettings(Screen parent) { super("Einstellungen", parent); }

        @Override int content(GuiGraphicsExtractor g, int y) {
            Store.Config c = Store.cfg;
            int w = (width0 - 6) / 2, r = left + w + 6;
            toggle(g, "HUD", c.hud, left, y, w, () -> c.hud = !c.hud);
            toggle(g, "Hintergrund", c.background, r, y, w, () -> c.background = !c.background);
            toggle(g, "Debug-Nachrichten", c.debug, left, y += 22, w, () -> c.debug = !c.debug);
            toggle(g, "Strenger Modus", c.strict, r, y, w, () -> c.strict = !c.strict);
            toggle(g, "Fehlerhinweis", c.feedback, left, y += 22, w, () -> c.feedback = !c.feedback);
            toggle(g, "Häufigster Fehler", c.mistake, r, y, w, () -> c.mistake = !c.mistake);
            toggle(g, "Analyse-Zeile", c.analyzer, left, y += 22, w, () -> c.analyzer = !c.analyzer);
            toggle(g, "Auto-Analyse", c.autoAnalyze, r, y, w, () -> c.autoAnalyze = !c.autoAnalyze);
            change(g, "Ziel: " + c.goal + " Versuche", left, y += 22, width0, () -> c.goal = c.goal >= 30 ? 5 : c.goal + 5);
            y = heading(g, "HUD-Position und Größe", y + 18);
            change(g, "← Links", left, y, w, () -> c.x = Math.max(0, c.x - 10));
            change(g, "Rechts →", r, y, w, () -> c.x = Math.min(width - 40, c.x + 10));
            change(g, "↑ Hoch", left, y += 22, w, () -> c.y = Math.max(0, c.y - 10));
            change(g, "↓ Runter", r, y, w, () -> c.y = Math.min(height - 20, c.y + 10));
            change(g, "Kleiner (" + c.scale + " %)", left, y += 22, w, () -> c.scale = Math.max(50, c.scale - 10));
            change(g, "Größer", r, y, w, () -> c.scale = Math.min(200, c.scale + 10));
            change(g, "Zurücksetzen", left, y += 22, width0, () -> { c.x = 6; c.y = 6; c.scale = 100; });
            return y + 22;
        }

        private void toggle(GuiGraphicsExtractor g, String label, boolean on, int x, int y, int w, Runnable action) {
            change(g, label + ": " + (on ? "§aan" : "§caus"), x, y, w, action);
        }

        private void change(GuiGraphicsExtractor g, String label, int x, int y, int w, Runnable action) {
            button(g, x, y, w, label, PANEL, () -> {
                action.run();
                Store.save();
            });
        }

        @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            super.extractRenderState(g, mx, my, delta);
            Hud.render(g, true);
        }
    }
}
