package de.pvpschule;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/** Die sechs Aim-Übungen der Website: 30 Sekunden pro Runde. */
public class AimTrainer extends Screens.Base {
    public static final String[] MODES = {"Flick", "Tracking", "Strafe", "Jump Crit", "Präzision", "Reaktions-Flick"};
    private static final String[] LEVELS = {"Leicht", "Mittel", "Schwer", "Profi"};
    private static final int[] SIZE = {60, 44, 30, 20};
    private static final double[] SPEED = {2, 3.5, 5, 7};
    private static int level = 1;

    private int mode;
    private boolean running;
    private String result = "30 Sekunden pro Runde. Esc bricht ab.";
    private double x, y, size, dx, dy, mx, my;
    private int ticks, wait, hits, misses, on;
    private long last;
    private final double[] rawX = new double[1], rawY = new double[1];
    private double lastRawX, lastRawY;
    private boolean firstMove;

    public AimTrainer(Screen parent, String wanted) {
        super("Aim Trainer", parent);
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(wanted)) mode = i;
    }

    public static String describe(String mode) {
        return switch (mode) {
            case "Tracking" -> "Nicht klicken. Halte das + die ganze Zeit auf dem Ziel, während es herumfliegt.";
            case "Strafe" -> "Nicht klicken. Das Ziel läuft links und rechts und ändert plötzlich die Richtung. Bleib mit dem + drauf.";
            case "Jump Crit" -> "Das Ziel springt wie ein Gegner. Fahr mit und klicke, wenn das + darauf ist.";
            case "Präzision" -> "Das Ziel wird immer kleiner. Triff es, bevor es zu klein ist, sonst zählt es als daneben.";
            case "Reaktions-Flick" -> "Warte, bis das Ziel auftaucht. Dann so schnell wie möglich hin und klicken.";
            default -> "Bewege das + schnell auf das rote Ziel und klicke. Danach erscheint das nächste.";
        };
    }

    private boolean following() { return mode == 1 || mode == 2; }

    /** Feld auf die Bildschirmgröße umgerechnet. */
    private double unit() { return width / 960.0; }

    private String key() { return "Aim " + MODES[mode] + " " + LEVELS[level]; }

    @Override int content(GuiGraphicsExtractor g, int top) {
        int w = (width0 - 6) / 3, yy = top;
        for (int i = 0; i < MODES.length; i++) {
            int n = i;
            button(g, left + (i % 3) * (w + 3), yy + (i / 3) * 21, w, MODES[i], mode == i ? Screens.HOVER : Screens.PANEL, () -> mode = n);
        }
        yy += 46;
        int lw = (width0 - 9) / 4;
        for (int i = 0; i < 4; i++) {
            int n = i;
            button(g, left + i * (lw + 3), yy, lw, LEVELS[i], level == i ? Screens.HOVER : Screens.PANEL, () -> level = n);
        }
        yy = text(g, describe(MODES[mode]), yy + 26, Screens.WHITE) + 4;
        Integer best = Store.cfg.best.get(key());
        if (best != null) yy = text(g, "Bestwert: " + best + (following() ? " % auf dem Ziel" : " Treffer"), yy, Screens.GREEN) + 2;
        // Sensitivity wie im Minecraft-Menü (0 bis 200 %).
        int sens = sensitivity();
        yy = text(g, "Minecraft Sensitivity: " + sens + " %" + (Store.cfg.aimSens < 0 ? " (aus deinen Einstellungen)" : ""), yy + 2, Screens.BLUE) + 2;
        int sw = (width0 - 12) / 5;
        int[] changes = {-10, -1, 1, 10};
        for (int i = 0; i < 4; i++) {
            int change = changes[i];
            button(g, left + i * (sw + 3), yy, sw, (change > 0 ? "+" : "") + change, Screens.PANEL, () -> setSensitivity(sensitivity() + change));
        }
        button(g, left + 4 * (sw + 3), yy, sw, "Wie MC", Screens.PANEL, () -> setSensitivity(-1));
        yy += 22;
        button(g, left, yy + 2, width0, "▶ Start", Screens.PANEL, this::begin);
        return text(g, result, yy + 26, Screens.ACCENT);
    }

    private int sensitivity() {
        return Store.cfg.aimSens >= 0 ? Store.cfg.aimSens : (int) Math.round(minecraft.options.sensitivity().get() * 200);
    }

    private void setSensitivity(int value) {
        Store.cfg.aimSens = value < 0 ? -1 : Math.min(200, value);
        Store.save();
    }

    /** Fadenkreuz wie im Spiel bewegen: gleiche Formel wie Minecraft, das Feld ist 90 Grad breit. */
    private void moveCrosshair() {
        GLFW.glfwGetCursorPos(minecraft.getWindow().handle(), rawX, rawY);
        double f = sensitivity() / 200.0 * 0.6 + 0.2;
        double k = f * f * f * 1.2 * width / 90.0;
        if (firstMove) {
            firstMove = rawX[0] == lastRawX && rawY[0] == lastRawY;
            lastRawX = rawX[0];
            lastRawY = rawY[0];
            return;
        }
        mx = Math.max(0, Math.min(width, mx + (rawX[0] - lastRawX) * k));
        my = Math.max(0, Math.min(height, my + (rawY[0] - lastRawY) * k));
        lastRawX = rawX[0];
        lastRawY = rawY[0];
    }

    /** Mauszeiger fangen, damit die Maus nicht am Fensterrand hängen bleibt. */
    private void grab(boolean grabbed) {
        long window = minecraft.getWindow().handle();
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, grabbed ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        if (grabbed) {
            GLFW.glfwGetCursorPos(window, rawX, rawY);
            lastRawX = rawX[0];
            lastRawY = rawY[0];
        }
    }

    @Override public void removed() {
        if (running) grab(false);
        running = false;
        super.removed();
    }

    private void begin() {
        grab(true);
        firstMove = true;
        mx = width / 2.0;
        my = height / 2.0;
        running = true;
        ticks = hits = misses = on = 0;
        dx = dy = 1;
        last = System.currentTimeMillis();
        spawn();
    }

    private void spawn() {
        size = SIZE[level] * unit();
        x = Math.random() * (width - size);
        y = Math.random() * (height - size);
        wait = mode == 5 ? 20 + (int) (Math.random() * 50) : 0;
    }

    private boolean over() {
        return wait <= 0 && mx >= x && mx <= x + size && my >= y && my <= y + size;
    }

    /** Ein Schritt von 30 ms, wie auf der Website. */
    private void step() {
        ticks++;
        double w = width - size, h = height - size, v = SPEED[level] * unit();
        if (wait > 0) wait--;
        if (following()) {
            x += v * dx;
            if (mode == 1) y += v * 0.7 * dy;
            else y = h / 2;
            if (Math.random() < (mode == 2 ? 0.06 : 0.02)) dx = -dx;
            if (x < 0 || x > w) dx = x < 0 ? 1 : -1;
            if (y < 0 || y > h) dy = y < 0 ? 1 : -1;
            if (over()) on++;
        }
        if (mode == 3) {
            x += v * dx;
            if (x < 0 || x > w) dx = x < 0 ? 1 : -1;
            y = h - Math.abs(Math.sin(ticks / 18.0)) * h * 0.8;
        }
        if (mode == 4) {
            size = Math.max(8 * unit(), size - v / 12);
            if (size <= 8 * unit()) {
                misses++;
                spawn();
            }
        }
        x = Math.max(0, Math.min(x, width - size));
        if (ticks >= 1000) stop("Fertig:");
    }

    private void stop(String prefix) {
        grab(false);
        running = false;
        int score = following() ? on * 100 / Math.max(1, ticks) : hits;
        result = prefix + " " + (following() ? score + " % auf dem Ziel"
                : hits + " Treffer, " + misses + " daneben, Genauigkeit " + hits * 100 / Math.max(1, hits + misses) + " %");
        // Nur ganze Runden zählen als Bestwert.
        if (ticks >= 1000) {
            Store.cfg.best.merge(key(), score, Math::max);
            Store.save();
            Extra.practised("Aim: " + MODES[mode]);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (!running) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            return;
        }
        moveCrosshair();
        long now = System.currentTimeMillis();
        for (int i = 0; running && i < 10 && now - last >= 30; i++) {
            step();
            last += 30;
        }
        if (now - last > 300) last = now;
        g.fill(0, 0, width, height, 0xFF101418);
        if (running && wait <= 0) {
            g.fill((int) x, (int) y, (int) (x + size), (int) (y + size), over() ? 0xFFFF8A80 : 0xFFE53935);
        }
        int cx = (int) mx, cy = (int) my;
        g.fill(cx - 5, cy, cx + 6, cy + 1, Screens.WHITE);
        g.fill(cx, cy - 5, cx + 1, cy + 6, Screens.WHITE);
        g.text(font, MODES[mode] + "  " + Math.max(0, (1000 - ticks) * 30 / 1000) + " s  "
                + (following() ? on * 100 / Math.max(1, ticks) + " %" : hits + " Treffer, " + misses + " daneben"), 6, 6, Screens.ACCENT);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!running) return super.mouseClicked(event, doubleClick);
        if (event.button() != 0 || following()) return true;
        moveCrosshair();
        if (over()) {
            hits++;
            spawn();
        } else misses++;
        return true;
    }

    @Override public void onClose() {
        if (running) stop("Abgebrochen:");
        else super.onClose();
    }
}
