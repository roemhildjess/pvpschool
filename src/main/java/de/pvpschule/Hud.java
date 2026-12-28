
package de.pvpschule;
 
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
 
import java.util.ArrayList;
import java.util.List;
 
public final class Hud {
    private record Line(String text, int color) {}
 
    public static void render(GuiGraphicsExtractor ctx, boolean preview) {
        Store.Config c = Store.cfg;
        if (!c.hud && !preview) return;
        List<Line> lines = new ArrayList<>();
        if (Drills.active != null) {
            lines.add(new Line(Drills.active.name + ": " + Drills.ok + "/" + Drills.tries + " Treffer  [v1.0.2]", 0xFFF0B92B));
            lines.add(new Line(Drills.tries >= c.goal ? "Ziel erreicht: " + c.goal + " Versuche" : Drills.task(), 0xFFFFFFFF));
            lines.add(new Line((Drills.running() ? "Versuch läuft - " : "") + "Gesehen: " + Drills.seen, 0xFF8FC7F0));
            if (c.feedback && !Drills.feedback.isEmpty())
                lines.add(new Line(Drills.feedback, Drills.lastOk ? 0xFF6BE35B : 0xFFFF6B5E));
            if (c.mistake && !Drills.topMistake().isEmpty())
                lines.add(new Line("Häufigster Fehler: " + Drills.topMistake(), 0xFFB0C0D0));
        } else if (preview) {
            lines.add(new Line("Hit Select: 5/10 Treffer", 0xFFF0B92B));
            lines.add(new Line("Konter zu spät oder ausgeblieben", 0xFFFF6B5E));
        }
        if (c.analyzer && Analyzer.running) lines.add(new Line(Analyzer.live(), 0xFF8FC7F0));
        if (lines.isEmpty()) return;
 
        Font font = Minecraft.getInstance().font;
        int width = 0;
        for (Line l : lines) width = Math.max(width, font.width(l.text));
        float scale = c.scale / 100f;
        ctx.pose().pushMatrix();
        ctx.pose().translate((float) c.x, (float) c.y);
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
