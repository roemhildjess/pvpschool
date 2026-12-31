package de.pvpschule;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

public final class Hud {
    private record Line(String text, int color) {}

    /** Lange Texte auf die Panelbreite umbrechen. */
    private static void add(List<Line> lines, Font font, String text, int color) {
        StringBuilder row = new StringBuilder();
        for (String word : text.split(" ")) {
            if (row.length() > 0 && font.width(row + " " + word) > 260) {
                lines.add(new Line(row.toString(), color));
                row = new StringBuilder("  ");
            }
            if (row.length() > 0 && !row.toString().equals("  ")) row.append(' ');
            row.append(word);
        }
        lines.add(new Line(row.toString(), color));
    }

    public static void render(GuiGraphicsExtractor ctx, boolean preview) {
        Store.Config c = Store.cfg;
        if (!c.hud && !preview) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        List<Line> lines = new ArrayList<>();
        if (Drills.active != null) {
            add(lines, font, Drills.active.name + ": " + Drills.ok + "/" + Drills.tries + " richtig  [v4.6.0]", 0xFFF0B92B);
            add(lines, font, Drills.task(), 0xFFFFFFFF);
            Extra.Daily daily = Extra.daily();
            if (daily.tasks.contains(Drills.active.name))
                add(lines, font, "Tagesziel " + daily.done.size() + "/" + daily.tasks.size() + (daily.done.contains(Drills.active.name) ? " (diese Übung erledigt)" : ""), 0xFFB0C0D0);
            if (c.debug) {
                add(lines, font, Tracker.opponentLine(mc), 0xFF8FC7F0);
                add(lines, font, "Zuletzt: " + Drills.seen, 0xFF8FC7F0);
            }
            if (Drills.running()) add(lines, font, Drills.progress() + "läuft", 0xFF8FC7F0);
            if (c.feedback && !Drills.feedback.isEmpty()) {
                add(lines, font, Drills.feedback, Drills.lastOk ? 0xFF6BE35B : 0xFFFF6B5E);
                for (String d : Drills.detail) {
                    if (c.debug || !(d.startsWith("Schlag:") || d.startsWith("Deine Eingaben:"))) add(lines, font, d, 0xFFDDDDDD);
                }
            }
            if (c.mistake && !Drills.topMistake().isEmpty())
                add(lines, font, "Häufigster Fehler: " + Drills.topMistake(), 0xFFB0C0D0);
        } else if (preview) {
            add(lines, font, "Hit Select: 5/10 richtig", 0xFFF0B92B);
            add(lines, font, "FALSCH: Konter zu spät oder ausgeblieben", 0xFFFF6B5E);
        }
        if (c.debug && (Drills.active != null || preview)) add(lines, font, "Tasten: " + Tracker.recent(5), 0xFFAAAAAA);
        if (c.analyzer && Analyzer.running) add(lines, font, Analyzer.live(), 0xFF8FC7F0);
        if (lines.isEmpty()) return;

        int width = 0;
        for (Line l : lines) width = Math.max(width, font.width(l.text));
        float scale = c.scale / 100f;
        // Lange Erklärungen dürfen nicht über den Bildschirm hinauswachsen.
        int fits = Math.max(3, (int) ((mc.getWindow().getGuiScaledHeight() - c.y - 6) / (11 * scale)));
        if (lines.size() > fits) {
            lines = new ArrayList<>(lines.subList(0, fits - 1));
            lines.add(new Line("... mehr unter /pvp versuche", 0xFFAAAAAA));
        }
        ctx.pose().pushMatrix();
        ctx.pose().translate((float) Math.min(c.x, Math.max(0, mc.getWindow().getGuiScaledWidth() - 60)),
                (float) Math.min(c.y, Math.max(0, mc.getWindow().getGuiScaledHeight() - 30)));
        ctx.pose().scale(scale, scale);
        if (c.background) ctx.fill(0, 0, width + 8, lines.size() * 11 + 6, 0x90000000);
        int y = 4;
        for (Line l : lines) {
            ctx.text(font, l.text, 4, y, l.color);
            y += 11;
        }
        ctx.pose().popMatrix();
    }
}
