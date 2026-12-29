package de.pvpschule;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;

import java.util.*;

public final class Screens {
    /** Gemeinsame Basis: Titel, Zurück, Button-Helfer. */
    static abstract class Base extends Screen {
        final Screen parent;

        Base(String title, Screen parent) {
            super(Component.literal(title));
            this.parent = parent;
        }

        void button(String label, int x, int y, int w, Runnable action) {
            addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
        }

        void open(Screen s) { minecraft.gui.setScreen(s); }
        void back() { button(parent == null ? "Schließen" : "Zurück", width / 2 - 50, height - 26, 100, this::onClose); }

        @Override public void onClose() { minecraft.gui.setScreen(parent); }
        @Override public boolean isPauseScreen() { return false; }

        @Override public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
            super.extractRenderState(ctx, mx, my, delta);
            ctx.text(font, getTitle(), (width - font.width(getTitle())) / 2, 8, 0xFFF0B92B);
        }
    }

    public static class Main extends Base {
        public Main() { super("Die PvP-Schule", null); }

        @Override protected void init() {
            int x = width / 2 - 100, y = 28;
            button("Alle Techniken + Üben", x, y, 200, () -> open(new Techniques(this)));
            button("Lernpfad", x, y += 22, 200, () -> open(new Pages(this, "Lernpfad", Store.data.path)));
            button("Konter: Er macht das, du machst das", x, y += 22, 200, () -> open(new Pages(this, "Konter", Store.data.counters)));
            button("Wissen", x, y += 22, 200, () -> open(new Pages(this, "Wissen", Store.data.pages)));
            button("Quiz", x, y += 22, 200, () -> open(new Quiz(this)));
            button("Letzte Kampf-Analyse", x, y += 22, 200, () -> open(report(this)));
            button("Letzte Übungsversuche", x, y += 22, 200, () -> open(history(this)));
            button("HUD-Einstellungen", x, y += 22, 200, () -> open(new HudSettings(this)));
            back();
        }
    }

    public static Screen report(Screen parent) {
        List<String> lines = Analyzer.report.isEmpty()
                ? List.of("Noch keine Analyse | Kämpfe gegen einen Spieler oder nutze /pvp analyse start")
                : Analyzer.report;
        return new TextView(parent, "Kampf-Analyse", lines, null);
    }

    public static Screen history(Screen parent) {
        List<String> lines = Drills.history.isEmpty() ? List.of("Noch keine Versuche | Starte eine Übung.") : Drills.history;
        return new TextView(parent, "Letzte Übungsversuche (neueste oben)", lines, null);
    }

    /** Scrollbarer Component. Zeilen im Format "Titel | Inhalt". */
    static class TextView extends Base {
        private final List<String> lines;
        private final Store.Tech tech;
        private int scroll, max;

        TextView(Screen parent, String title, List<String> lines, Store.Tech tech) {
            super(title, parent);
            this.lines = lines;
            this.tech = tech;
        }

        @Override protected void init() {
            if (tech == null) {
                back();
                return;
            }
            int y = height - 26, x = width / 2 - 154;
            button("Üben", x, y, 100, () -> {
                Drills.start(tech);
                minecraft.gui.setScreen(null);
            });
            button(Store.cfg.known.contains(tech.name) ? "✔ Kann ich" : "Kann ich?", x + 104, y, 100, () -> {
                if (!Store.cfg.known.remove(tech.name)) Store.cfg.known.add(tech.name);
                Store.save();
                rebuildWidgets();
            });
            button("Zurück", x + 208, y, 100, this::onClose);
        }

        @Override public boolean mouseScrolled(double mx, double my, double h, double v) {
            scroll = Math.max(0, Math.min(max, scroll - (int) (v * 22)));
            return true;
        }

        @Override public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
            super.extractRenderState(ctx, mx, my, delta);
            int w = Math.min(360, width - 20), x = (width - w) / 2, top = 24, bottom = height - 32, y = top - scroll;
            ctx.enableScissor(0, top, width, bottom);
            for (String line : lines) {
                String[] part = line.split("\\|", 2);
                for (int i = 0; i < part.length; i++) {
                    int color = i == 0 && part.length > 1 ? 0xFF8FC7F0 : 0xFFFFFFFF;
                    for (FormattedCharSequence t : font.split(Component.literal(part[i].trim()), w)) {
                        ctx.text(font, t, x, y, color);
                        y += 11;
                    }
                }
                y += 5;
            }
            ctx.disableScissor();
            max = Math.max(0, y + scroll - bottom);
        }
    }

    /** Auswahlliste von Textseiten. */
    static class Pages extends Base {
        private final Map<String, List<String>> pages;

        Pages(Screen parent, String title, Map<String, List<String>> pages) {
            super(title, parent);
            this.pages = pages;
        }

        @Override protected void init() {
            int i = 0;
            for (var e : pages.entrySet()) {
                button(e.getKey(), width / 2 - 154 + (i % 2) * 156, 28 + (i / 2) * 22, 152, () -> {
                    List<String> lines = e.getValue().stream().map(s -> s.replace("=", " | ")).toList();
                    open(new TextView(this, e.getKey(), lines, null));
                });
                i++;
            }
            back();
        }
    }

    static class Techniques extends Base {
        private static String mode = "Sword", query = "";
        private static int page;
        private final List<Button> rows = new ArrayList<>();

        Techniques(Screen parent) { super("Alle Techniken (● = automatisch erkannt nach Start)", parent); }

        @Override protected void init() {
            List<String> modes = Store.data.tech.stream().map(t -> t.mode).distinct().toList();
            button("Modus: " + mode, width / 2 - 154, 24, 152, () -> {
                mode = modes.get((modes.indexOf(mode) + 1) % modes.size());
                page = 0;
                query = "";
                rebuildWidgets();
            });
            EditBox search = new EditBox(font, width / 2 + 2, 24, 152, 20, Component.literal("Suche"));
            search.setValue(query);
            search.setHint(Component.literal("Suchen..."));
            search.setResponder(s -> {
                query = s;
                page = 0;
                fill();
            });
            addRenderableWidget(search);
            rows.clear();
            button("<", width / 2 - 154, height - 26, 40, () -> { page--; fill(); });
            button(">", width / 2 + 114, height - 26, 40, () -> { page++; fill(); });
            back();
            fill();
        }

        private void fill() {
            rows.forEach(this::removeWidget);
            rows.clear();
            String q = query.toLowerCase(Locale.ROOT);
            List<Store.Tech> list = Store.data.tech.stream()
                    .filter(t -> q.isEmpty() ? t.mode.equals(mode) : (t.name + " " + t.text).toLowerCase(Locale.ROOT).contains(q))
                    .toList();
            int per = Math.max(2, (height - 80) / 22) * 2;
            int pages = Math.max(1, (list.size() + per - 1) / per);
            page = Math.floorMod(page, pages);
            for (int i = page * per; i < Math.min(list.size(), (page + 1) * per); i++) {
                Store.Tech t = list.get(i);
                int n = i - page * per;
                String label = (Drills.hasRule(t.name) ? "● " : "") + (Store.cfg.known.contains(t.name) ? "✔ " : "") + t.name;
                Button b = Button.builder(Component.literal(label), x -> open(detail(this, t)))
                        .bounds(width / 2 - 154 + (n % 2) * 156, 48 + (n / 2) * 22, 152, 20).build();
                rows.add(addRenderableWidget(b));
            }
        }

        private static Screen detail(Screen parent, Store.Tech t) {
            List<String> l = new ArrayList<>();
            l.add("So geht's | " + t.text);
            if (!t.warn.isEmpty()) l.add("Vorsicht | " + t.warn);
            int i = 1;
            for (String s : t.steps.split(";")) {
                String[] p = s.split("=", 2);
                if (p.length == 2) l.add("Schritt " + i++ + (p[0].isEmpty() ? "" : " [" + p[0] + "]") + " | " + p[1]);
            }
            Integer best = Store.cfg.best.get(t.name);
            if (best != null) l.add("Bestwert | " + best + " %");
            return new TextView(parent, t.name + " (" + t.mode + ")", l, t);
        }
    }

    static class Quiz extends Base {
        private static int index, points;
        private static String answer = "";

        Quiz(Screen parent) { super("Quiz", parent); }

        @Override protected void init() {
            if (index >= Store.data.quiz.size()) {
                button("Nochmal", width / 2 - 100, 100, 200, () -> { index = points = 0; answer = ""; rebuildWidgets(); });
            } else {
                String[] q = Store.data.quiz.get(index).split("\\|");
                List<String> options = new ArrayList<>(List.of(q[2], q[3], q[4]));
                Collections.shuffle(options, new Random(index * 31L + 7));
                int y = 80;
                for (String o : options) {
                    button(o, width / 2 - 100, y, 200, () -> {
                        boolean right = o.equals(q[2]);
                        if (right) points++;
                        answer = (right ? "Richtig! " : "Falsch, richtig: " + q[2] + ". ") + q[5];
                        index++;
                        rebuildWidgets();
                    });
                    y += 24;
                }
            }
            back();
        }

        @Override public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
            super.extractRenderState(ctx, mx, my, delta);
            String question = index < Store.data.quiz.size()
                    ? (index + 1) + "/" + Store.data.quiz.size() + ": " + Store.data.quiz.get(index).split("\\|")[1]
                    : "Fertig: " + points + " von " + index + " richtig";
            draw(ctx, question, 40, 0xFFFFFFFF);
            draw(ctx, answer, 160, 0xFF8FC7F0);
        }

        private void draw(GuiGraphicsExtractor ctx, String s, int y, int color) {
            for (FormattedCharSequence t : font.split(Component.literal(s), Math.min(360, width - 20))) {
                ctx.text(font, t, (width - font.width(t)) / 2, y, color);
                y += 11;
            }
        }
    }

    public static class HudSettings extends Base {
        public HudSettings(Screen parent) { super("HUD-Einstellungen", parent); }

        @Override protected void init() {
            Store.Config c = Store.cfg;
            int l = width / 2 - 154, r = width / 2 + 2, y = height / 2 - 84;
            toggle("HUD", c.hud, l, y, () -> c.hud = !c.hud);
            toggle("Hintergrund", c.background, r, y, () -> c.background = !c.background);
            toggle("Fehlerhinweis", c.feedback, l, y += 22, () -> c.feedback = !c.feedback);
            toggle("Häufigster Fehler", c.mistake, r, y, () -> c.mistake = !c.mistake);
            toggle("Analyse-Zeile", c.analyzer, l, y += 22, () -> c.analyzer = !c.analyzer);
            toggle("Auto-Analyse", c.autoAnalyze, r, y, () -> c.autoAnalyze = !c.autoAnalyze);
            change("← Links", l, y += 22, () -> c.x = Math.max(0, c.x - 10));
            change("Rechts →", r, y, () -> c.x = Math.min(width - 40, c.x + 10));
            change("↑ Hoch", l, y += 22, () -> c.y = Math.max(0, c.y - 10));
            change("↓ Runter", r, y, () -> c.y = Math.min(height - 20, c.y + 10));
            change("Kleiner (" + c.scale + " %)", l, y += 22, () -> c.scale = Math.max(50, c.scale - 10));
            change("Größer", r, y, () -> c.scale = Math.min(200, c.scale + 10));
            change("Ziel: " + c.goal + " Versuche", l, y += 22, () -> c.goal = c.goal >= 30 ? 5 : c.goal + 5);
            change("Position zurücksetzen", r, y, () -> { c.x = 6; c.y = 6; c.scale = 100; });
            toggle("Strenger Modus", c.strict, l, y += 22, () -> c.strict = !c.strict);
            toggle("Debug-Nachrichten", c.debug, r, y, () -> c.debug = !c.debug);
            back();
        }

        private void toggle(String label, boolean on, int x, int y, Runnable action) {
            change(label + ": " + (on ? "an" : "aus"), x, y, action);
        }

        private void change(String label, int x, int y, Runnable action) {
            button(label, x, y, 152, () -> {
                action.run();
                Store.save();
                rebuildWidgets();
            });
        }

        @Override public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
            super.extractRenderState(ctx, mx, my, delta);
            Hud.render(ctx, true);
        }
    }
}
