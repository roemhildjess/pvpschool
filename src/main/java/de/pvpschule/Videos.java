package de.pvpschule;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Video-Player: Einzelbilder werden im Hintergrund entschlüsselt, damit das Spiel flüssig bleibt. */
public final class Videos {
    public record Clip(String file, String title, List<String> techniques) {}

    private static Clip clip(String file, String title, String... techniques) {
        return new Clip(file, title, List.of(techniques));
    }

    public static final List<Clip> ALL = List.of(
            clip("w_tap", "W-Tap", "W-Tap"),
            clip("pausing_w_taps", "Pausing W-Taps", "Pausing W-Tap"),
            clip("s_taps", "S-Taps", "S-Tap"),
            clip("standard_crits", "Standard Crits", "Standard-Crit"),
            clip("w_release_crits", "W-Release Crits", "Standard-Crit"),
            clip("nokb_crits", "No Knockback Crits", "No Knockback Crit"),
            clip("nokb_sprinthit", "NoKB Crit mit Sprinthit danach", "No Knockback Crit"),
            clip("nokb_s_hold", "NoKB Crits in S-Hold", "No Knockback Crit", "S-Hold Deflection"),
            clip("punish_crits", "Punish Crits", "Punish Crit"),
            clip("double_crits", "Double Crits", "Double Crit"),
            clip("doublecrit_showcase", "Double Crit Showcase", "Double Crit"),
            clip("crit_deflection", "Crit Deflection", "Crit Deflection"),
            clip("hit_select", "Hit Select", "Hit Select"),
            clip("hit_select_combo", "Hit Select in Combo", "Hit Select"),
            clip("uppercuts", "Uppercuts", "Uppercut"),
            clip("s_tap_uppercuts", "S-Tap Uppercuts", "Uppercut", "S-Tap"),
            clip("uppercut_extension", "Uppercut Combo Extension", "Uppercut"),
            clip("uppercut_back_off", "Uppercut wenn er zurückweicht", "Uppercut"),
            clip("falling_sprinthit", "Falling Sprinthit", "Falling Sprinthit"),
            clip("five_hits", "5 verschiedene Treffer", "Hit Types", "Pick Hit", "Sweep and Single Sweep"),
            clip("pick_usage", "Pick Hit richtig einsetzen", "Pick Hit"),
            clip("pick_kyla", "Pick Hit (Kyla)", "Pick Hit"),
            clip("pick_koki", "Pick Hit (Koki)", "Pick Hit"),
            clip("delayed_vs_jr", "Verzögerter Treffer gegen Jump Resets", "Jump Reset"),
            clip("kyla_vs_jr", "Kyla gegen Jump Resets", "Jump Reset"),
            clip("nokb_jump", "NoKB Jump", "Jump Reset"),
            clip("repo_prusso", "Repositioning (prusso)", "Repositioning"),
            clip("repo_s_hold", "Repositioning in S-Hold Deflect", "Repositioning", "S-Hold Deflection"),
            clip("s_hold", "S-Hold Deflection", "S-Hold Deflection"),
            clip("s_hold_combo", "S-Hold in Combo", "S-Hold Deflection"),
            clip("deflect_combo", "Deflect in Combo", "Crit Deflection"),
            clip("scrit", "S-Crit", "S-Crit"),
            clip("scrit_crit", "S-Crit in Crit", "S-Crit"),
            clip("scrit_combo", "S-Crit in Combo", "S-Crit"),
            clip("fsh_combo", "Falling Sprinthit Combo", "Falling Sprinthit"),
            clip("fsh_vs_s_hold", "Falling Sprinthit gegen S-Holds", "Falling Sprinthit"),
            clip("sprint_crit", "Sprint Crit", "Sprint Crit"),
            clip("sprintcrit_nokb", "Sprint Crit und NoKB Crit", "Sprint Crit", "No Knockback Crit"),
            clip("nokb_followup", "NoKB Crit mit Sprinthit (2)", "No Knockback Crit"),
            clip("nokb_combo", "NoKB Combo", "No Knockback Combo"),
            clip("nokb_combo_counters", "NoKB Combo kontern", "No Knockback Combo"),
            clip("fsh_first_deflect", "Falling Sprinthit First Hit Deflection", "Falling Sprinthit Deflection", "Falling Sprinthit"),
            clip("fsh_deflect", "Falling Sprinthit Deflection", "Falling Sprinthit Deflection"),
            clip("fsh_into_combo", "Falling Sprinthit in Combo", "Falling Sprinthit"),
            clip("dc_reaction", "Doublecrit Reaction", "Double Crit", "Punish Crit Reaction"),
            clip("movement", "Movement Beispiele", "Strafing and Movement"),
            clip("uppercut_into_combo", "Uppercut in Combo", "Uppercut"),
            clip("turn_back", "Turn Back Movement", "Escaping Combos", "Hit Dodging"),
            clip("turn_back_stun", "Umdrehen aus dem Sprinthit-Stun", "Escaping Combos"),
            clip("escape_stun", "Sprinthit-Stun entkommen", "Escaping Combos"),
            clip("s_hold_jump", "S-Hold Jump (parahani)", "Escaping Combos"),
            clip("baits", "Baits", "Baits"),
            clip("dodge_first", "First Hit ausweichen", "Hit Dodging"),
            clip("dodge_first_parahani", "First Hit ausweichen (parahani)", "Hit Dodging"),
            clip("fc_deflect_combo", "Falling Crit Deflection in Combo", "Crit Deflection"),
            clip("back_sweep_combo", "Back Sweep in Combo", "Back Sweep"),
            clip("crouch_dodge", "Crouch Dodge", "Crouch Dodge"),
            clip("crouch_dodge_x2", "Crouch Dodge x2", "Crouch Dodge"),
            clip("backaway1", "Backaway Sweep", "Backaway Sweep"),
            clip("backaway2", "Backaway Sweep (2)", "Backaway Sweep"),
            clip("hs_counter", "Hit Select kontern", "Hit Select"),
            clip("punish_sweep", "Punish Sweep", "Punish Sweep"),
            clip("sweep_combo1", "Sweep Combo", "Sweep Combo"),
            clip("sweep_combo3", "Sweep Combo (2)", "Sweep Combo"),
            clip("single_sweep1", "Single Sweep", "Sweep and Single Sweep"),
            clip("single_sweep2", "Single Sweep (2)", "Sweep and Single Sweep"),
            clip("sweeps1", "Sweeps", "Sweep and Single Sweep"),
            clip("sweeps2", "Sweeps (2)", "Sweep and Single Sweep"),
            clip("stun_reaction", "Stun Reaction", "Stun-Hit Prediction"),
            clip("stun_prediction", "Stun Prediction", "Stun-Hit Prediction"),
            clip("crouch_dodge3", "Crouch Dodge (3)", "Crouch Dodge"),
            clip("combos1", "Combos Zusammenschnitt Teil 1", "Crit Chain and Combo"),
            clip("combos2", "Combos Zusammenschnitt Teil 2", "Crit Chain and Combo"),
            clip("combos3", "Combos Zusammenschnitt Teil 3", "Crit Chain and Combo"),
            clip("side_sweep", "Side Sweep", "Side Sweep"),
            clip("side_sweep_move", "Side Sweep Movement", "Side Sweep"),
            clip("back_sweep2", "Back Sweep", "Back Sweep"),
            clip("followup2", "Followup Sweep", "Followup Sweep"),
            clip("followup3", "Followup Sweep (2)", "Followup Sweep"),
            clip("followup_wrong", "Followup Sweep falsch vorhergesagt", "Followup Sweep"),
            clip("sham", "Sham", "Sham"),
            clip("momentum_break", "Momentum Break", "Momentum Break"),
            clip("stuns", "Stuns", "Stun"),
            clip("predictions", "Predictions", "Predictions"),
            clip("shield_dance", "Shield Dancing", "Shield Dancing"),
            clip("swaeshie", "Swaeshies", "Swaeshie"),
            clip("backstab", "Backstabs", "Backstab"),
            clip("autohit", "Autohitting", "Autohit"),
            clip("sidesweep3", "Side Sweep (3)", "Side Sweep"),
            clip("sidesweep_combo", "Side Sweep in Sweep Combo", "Side Sweep", "Sweep Combo"),
            clip("arrows_reload", "Pfeilen ausweichen (beim Nachladen)", "Dodging Arrows"),
            clip("arrows_aggro", "Pfeilen ausweichen (offensiv)", "Dodging Arrows"),
            clip("bow_bait", "Bow Bait", "Crossbow, Bow and Reload Bait"),
            clip("crossbow_bait", "Crossbow Bait", "Crossbow, Bow and Reload Bait"),
            clip("running", "Running und Disengagement", "Spacing and Running"),
            clip("punish_crits2", "Punish Crits (2)", "Punish Crit"),
            clip("niiners_hook", "Niiners Hook", "Niiners Hook"),
            clip("ching_woks", "Ching Woks Salad Tosser", "Ching Woks Salad Tosser"),
            clip("instant_shield", "Instant Shielding", "Instant Shield"),
            clip("offhand_xbow", "Offhand Crossbow Finisher", "Offhand Crossbow"),
            clip("disengaging", "Disengaging", "Pearl Escape and Disengaging"),
            clip("pearl_chasing", "Pearl Chasing", "Pressure and Pearl Chase"),
            clip("mending1", "Mending", "Mending", "First and Second Mend"),
            clip("mending2", "Mending (2)", "Mending"),
            clip("shield_dance2", "Shield Dancing (2)", "Shield Dancing"),
            clip("aggressive_shields", "Aggressive Shields", "Shield Use", "Shield Tricks"),
            clip("defensive_shields", "Defensive Shields", "Shield Use", "Shield Tricks"),
            clip("shielding1", "Shielding", "Shield Use", "Shielding in 1.21"),
            clip("shielding2", "Shielding (2)", "Shield Use", "Shielding in 1.21"),
            clip("bowing", "Bowing", "Bow and Crossbow"),
            clip("head_web", "Head Webbing", "Head Web"),
            clip("water", "Water Placement", "Water"),
            clip("stun_web", "Stun Webbing", "Stun-Web"),
            clip("punish_heals", "Heilen bestrafen", "Healing and Game Sense"),
            clip("reload_bait", "Reload Bait", "Crossbow, Bow and Reload Bait"),
            clip("axe_bait", "Axe Baiting", "Axe Bait and Pearl Drag"),
            clip("jump_pearl", "Jump Pearling", "Pearl Catch and Pearl Tricks"),
            clip("nokb_swap", "No Knockback Swapping", "No Knockback Swap"),
            clip("agro_mend", "Agro Mending", "Agro Mending"),
            clip("cooldown_trick", "Cooldown Trick", "Cooldown Trick"),
            clip("shield_piercing", "Shield Piercing", "Elytra Attacks"),
            clip("backslam", "Backslam", "Backslam and Jump Boost"),
            clip("force_grapple", "Force Grappling", "Force Grapple and Wind Burst Counter"),
            clip("pearl_horizontal", "Horizontal Pearl Catching", "Pearl Catch and Pearl Tricks", "Pearl Catch"),
            clip("pearl_down", "Downwards Pearl Catching", "Pearl Catch and Pearl Tricks", "Pearl Catch"),
            clip("pearl_vertical", "Vertical Pearl Catching", "Pearl Catch and Pearl Tricks", "Pearl Catch"),
            clip("elytra_offhand", "Elytra in der Zweithand", "Elytra Swap"),
            clip("elytra_drain", "Elytra Shield Draining", "Shield Draining", "Elytra Attacks"),
            clip("elytra_backstab", "Elytra Backstab", "Elytra Attacks"),
            clip("elytra_stun", "Elytra Stun Slamming", "Elytra Attacks", "Stun Slam"),
            clip("elytra_swap", "Elytra Swapping", "Elytra Swap"),
            clip("density_swap", "Density Swap", "Density Swap and Double Mace"),
            clip("breach_swap", "Breach Swap", "Attribute Swap"),
            clip("stun_slam", "Stun Slamming", "Stun Slam"),
            clip("pearl_drag", "Pearl Drag", "Axe Bait and Pearl Drag"),
            clip("pearl_catch", "Pearl Catch", "Pearl Catch"),
            clip("safe_anchor", "Safe Anchoring", "Safe Anchor"),
            clip("how_to_shield", "How to Shield", "Shield Use"),
            clip("hit_crystal", "Hit Crystal", "Hit Crystal"),
            clip("wind_potting", "Wind Charge Potting", "Potting"),
            clip("ledge_dash", "Ledge Dash", "Ledge Dash"),
            clip("no_damage_tick", "No Damage Tick", "No Damage Tick and Fire Tick"),
            clip("fire_tick", "Fire Tick", "No Damage Tick and Fire Tick"),
            clip("fake_pearl", "Fake Pearl", "Fake Pearl"));

    public static List<Clip> of(String technique) {
        return ALL.stream().filter(c -> c.techniques.contains(technique)).toList();
    }

    /** Sucht die Datei im Video-Ordner: lose (auch in Unterordnern) oder direkt in einer ZIP. */
    private static InputStream find(String name) throws IOException {
        Path dir = Store.dir().resolve("videos");
        Files.createDirectories(dir);
        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir, 8)) {
            files = walk.filter(Files::isRegularFile).toList();
        }
        for (Path file : files) {
            if (file.getFileName().toString().equals(name)) return Files.newInputStream(file);
        }
        for (Path file : files) {
            if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
            try (ZipFile zip = new ZipFile(file.toFile())) {
                var entry = zip.stream().filter(e -> e.getName().equals(name) || e.getName().endsWith("/" + name)).findFirst();
                if (entry.isPresent()) {
                    try (InputStream in = zip.getInputStream(entry.get())) {
                        return new ByteArrayInputStream(in.readAllBytes());
                    }
                }
            } catch (IOException broken) {
                System.err.println("[PvP-Schule] ZIP nicht lesbar: " + file.getFileName() + " " + broken.getMessage());
            }
        }
        return null;
    }

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("pvpschule", "video");

    public static class Player extends Screens.Base {
        private static final double[] SPEEDS = {0.1, 0.25, 0.5, 0.75, 1};
        private static double speed = 1;
        private static int volume = 80;
        private static final int RATE = 32000;
        private volatile double seconds;
        private volatile boolean audible;
        private Thread sound;

        private record Frame(int index, int[] pixels) {}

        private final Clip clip;
        private final AtomicReference<Frame> ready = new AtomicReference<>();
        private volatile byte[][] frames;
        private volatile int wanted;
        private volatile boolean closed;
        private volatile String error;
        private int fps = 30, videoWidth = 640, videoHeight = 360;
        private Thread worker;
        private DynamicTexture texture;
        private NativeImage image;
        private boolean playing = true, hasPicture;
        private double position;
        private long lastNanos;

        public Player(Screen parent, Clip clip) {
            super(clip.title, parent);
            this.clip = clip;
        }

        private void load() {
            InputStream found = null;
            try {
                // Erst die HD-Fassung, sonst die alte.
                found = find(clip.file + ".pv2");
                if (found == null) found = find(clip.file + ".pvpv");
            } catch (IOException e) {
                System.err.println("[PvP-Schule] Video-Ordner nicht lesbar: " + e);
            }
            try (InputStream raw = found) {
                if (raw == null) throw new FileNotFoundException(clip.file + ".pvpv fehlt. Lege die Video-ZIPs in den Ordner config/pvpschule/videos");
                DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
                fps = in.readInt();
                videoWidth = in.readInt();
                videoHeight = in.readInt();
                byte[][] all = new byte[in.readInt()][];
                for (int i = 0; i < all.length; i++) {
                    all[i] = new byte[in.readInt()];
                    in.readFully(all[i]);
                }
                frames = all;
                int decoded = -1;
                while (!closed) {
                    int next = wanted;
                    if (next == decoded) {
                        Thread.sleep(3);
                        continue;
                    }
                    BufferedImage picture = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(all[next])));
                    ready.set(new Frame(next, picture.getRGB(0, 0, videoWidth, videoHeight, null, 0, videoWidth)));
                    decoded = next;
                }
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                error = "Video kann nicht abgespielt werden: " + e.getMessage();
                System.err.println("[PvP-Schule] " + error);
            }
        }

        /** Ton in kleinen Stücken ausgeben; weicht er vom Bild ab, springt er nach. */
        private void playSound() {
            try (InputStream raw = find(clip.file + ".pcm")) {
                if (raw == null) return;
                byte[] bytes = raw.readAllBytes();
                short[] pcm = new short[bytes.length / 2];
                for (int i = 0; i < pcm.length; i++) pcm[i] = (short) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] << 8));
                if (pcm.length < 2) return;
                AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
                try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                    line.open(format, 6400);
                    line.start();
                    byte[] out = new byte[1280];
                    double at = 0;
                    while (!closed) {
                        if (!audible || volume == 0) {
                            line.flush();
                            Thread.sleep(10);
                            continue;
                        }
                        double target = seconds * RATE;
                        if (Math.abs(at - target) > RATE * 0.2) at = target;
                        double step = speed;
                        for (int i = 0; i < out.length / 2; i++) {
                            int index = (int) at;
                            int value = 0;
                            if (index >= 0 && index + 1 < pcm.length) {
                                double part = at - index;
                                value = (int) ((pcm[index] * (1 - part) + pcm[index + 1] * part) * volume / 100.0);
                            }
                            out[2 * i] = (byte) value;
                            out[2 * i + 1] = (byte) (value >> 8);
                            at += step;
                        }
                        line.write(out, 0, out.length);
                    }
                    line.flush();
                }
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                System.err.println("[PvP-Schule] Ton nicht abspielbar: " + e);
            }
        }

        /** Läuft nur im Zeichen-Thread: neues Bild in die Textur kopieren. */
        private void upload() {
            Frame frame = ready.getAndSet(null);
            if (frame == null) return;
            if (texture == null) {
                image = new NativeImage(videoWidth, videoHeight, false);
                texture = new DynamicTexture(() -> "pvpschule video", image);
                minecraft.getTextureManager().register(TEXTURE, texture);
            }
            for (int y = 0; y < videoHeight; y++) {
                for (int x = 0; x < videoWidth; x++) image.setPixel(x, y, frame.pixels[y * videoWidth + x]);
            }
            texture.upload();
            hasPicture = true;
        }

        @Override int content(GuiGraphicsExtractor g, int y) {
            if (worker == null) {
                closed = false;
                worker = new Thread(this::load, "pvpschule-video");
                worker.setDaemon(true);
                worker.start();
                sound = new Thread(this::playSound, "pvpschule-ton");
                sound.setDaemon(true);
                sound.start();
            }
            if (error != null) return text(g, error, y + 8, Screens.RED);

            byte[][] all = frames;
            long now = System.nanoTime();
            if (all != null) {
                if (playing && hasPicture && lastNanos != 0) {
                    position = (position + Math.min(0.1, (now - lastNanos) / 1e9) * fps * speed) % all.length;
                }
                wanted = (int) position;
            }
            lastNanos = now;
            upload();
            seconds = position / fps;
            audible = playing && hasPicture;

            // Bild so groß wie möglich, die Knöpfe bleiben darunter sichtbar.
            int w = width0;
            int h = w * 9 / 16;
            int room = height - header() - 86;
            if (h > room && room > 60) {
                h = room;
                w = h * 16 / 9;
            }
            int x = left + (width0 - w) / 2;
            g.fill(x, y, x + w, y + h, 0xFF000000);
            if (hasPicture) {
                g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, w, h, videoWidth, videoHeight, videoWidth, videoHeight);
            } else {
                g.text(font, "Lädt...", x + w / 2 - 18, y + h / 2, Screens.GREY);
            }
            y += h + 4;
            if (all == null) return y;

            // Zeitleiste: in 40 Abschnitten anklickbar.
            for (int i = 0; i < 40; i++) {
                int from = left + i * width0 / 40, to = left + (i + 1) * width0 / 40, part = i;
                area(from, y, to - from, 8, () -> position = part * all.length / 40.0);
            }
            g.fill(left, y + 2, left + width0, y + 6, Screens.PANEL);
            g.fill(left, y + 2, left + (int) (width0 * position / all.length), y + 6, Screens.ACCENT);
            y += 12;

            int bw = (width0 - 9) / 4;
            button(g, left, y, bw, playing ? "Pause" : "Abspielen", Screens.PANEL, () -> playing = !playing);
            button(g, left + bw + 3, y, bw, "◀ Bild", Screens.PANEL, () -> { playing = false; position = Math.floorMod((int) position - 1, all.length); });
            button(g, left + 2 * (bw + 3), y, bw, "Bild ▶", Screens.PANEL, () -> { playing = false; position = ((int) position + 1) % all.length; });
            button(g, left + 3 * (bw + 3), y, bw, "Von vorn", Screens.PANEL, () -> { position = 0; playing = true; });
            y += 21;
            int sw = (width0 - 12) / 5;
            for (int i = 0; i < SPEEDS.length; i++) {
                double value = SPEEDS[i];
                String label = value == 1 ? "1x" : (value + "x").replace('.', ',');
                button(g, left + i * (sw + 3), y, sw, label, speed == value ? Screens.HOVER : Screens.PANEL, () -> speed = value);
            }
            y += 21;
            button(g, left, y, 60, "Ton -", Screens.PANEL, () -> volume = Math.max(0, volume - 20));
            button(g, left + 63, y, 60, "Ton +", Screens.PANEL, () -> volume = Math.min(100, volume + 20));
            return text(g, String.format("                      Lautstärke %d %%   %.1f s / %.1f s", volume, position / fps, (double) all.length / fps), y + 5, Screens.GREY) + 8;
        }

        @Override public void removed() {
            closed = true;
            worker = null;
            sound = null;
            audible = false;
            if (texture != null) minecraft.getTextureManager().release(TEXTURE);
            texture = null;
            image = null;
            hasPicture = false;
            frames = null;
            ready.set(null);
            lastNanos = 0;
            super.removed();
        }
    }
}
