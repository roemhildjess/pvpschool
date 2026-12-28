package de.pvpschule;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Zeichnet einen Kampf auf, erkennt den Modus und schreibt Fehler und Tipps. */
public final class Analyzer {
    public static boolean running;
    private static boolean manual;
    private static long start, last, lastHit;
    private static int hits, misses, hurts, weak, sprint, crits, sweeps, jumpResets, combo, bestCombo, taken, worstTaken,
            shieldHits, shieldBreaks, lowTicks, noTotemTicks, pots, badPots, webs, water, gaps, gapsHit, slams, slamMiss;
    private static long pendingJump = -999;
    private static final Set<String> seen = new HashSet<>();
    public static String forcedMode;
    public static String mode = "Sword";
    public static List<String> report = new ArrayList<>();

    public static void start(boolean byCommand) {
        running = true;
        manual = byCommand;
        start = last = Tracker.now();
        hits = misses = hurts = weak = sprint = crits = sweeps = jumpResets = combo = bestCombo = taken = worstTaken = 0;
        shieldHits = shieldBreaks = lowTicks = noTotemTicks = pots = badPots = webs = water = gaps = gapsHit = slams = slamMiss = 0;
        lastHit = pendingJump = -999;
        seen.clear();
    }

    public static String live() {
        return "Analyse " + mode + ": " + hits + " Treffer / " + hurts + " kassiert, Combo " + combo;
    }

    public static void on(Ev e) {
        if (!running) {
            if (Store.cfg.autoAnalyze && e.player && (e.hit() || e.is(Ev.T.HURT))) start(false);
            else return;
        }
        if (e.item.length() > 0) seen.add(e.item);
        switch (e.type) {
            case HIT -> {
                last = e.tick;
                lastHit = e.tick;
                hits++;
                taken = 0;
                bestCombo = Math.max(bestCombo, ++combo);
                if (e.charge < 0.85f && !e.item.equals("mace")) weak++;
                if (e.sprintHit()) sprint++;
                if (e.crit) crits++;
                if (e.sword() && e.ground && !e.sprint && e.charge > 0.9f) sweeps++;
                if (e.targetBlocking) {
                    shieldHits++;
                    if (e.axe()) shieldBreaks++;
                }
                if (e.item.equals("mace") && e.falling) slams++;
            }
            case MISS -> {
                // Klicks zählen nur im Nahkampf-Umfeld, nicht beim Abbauen nach dem Kampf.
                if (e.tick - last < 60) {
                    misses++;
                    if (e.item.equals("mace")) slamMiss++;
                }
            }
            case HURT -> {
                last = e.tick;
                hurts++;
                combo = 0;
                worstTaken = Math.max(worstTaken, ++taken);
                if (e.tick - pendingJump <= 3) {
                    jumpResets++;
                    pendingJump = -999;
                }
            }
            case JUMP -> {
                if (e.sinceHurt <= 4) jumpResets++;
                else pendingJump = e.tick;
            }
            case USE -> {
                if (e.item.equals("splash_potion")) {
                    pots++;
                    if (e.pitch < 55) badPots++;
                }
                if (e.item.equals("cobweb")) webs++;
                if (e.item.equals("water_bucket")) water++;
            }
            case EATEN -> {
                if (e.item.contains("apple")) {
                    gaps++;
                    if (e.sinceHurt <= 32) gapsHit++;
                }
            }
            default -> { }
        }
    }

    public static void tick(Minecraft mc) {
        if (!running || mc.player == null) return;
        if (Tracker.now() % 20 == 0) {
            var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (!inv.getItem(i).isEmpty()) seen.add(Tracker.id(inv.getItem(i)));
            }
            mode = forcedMode != null ? forcedMode : detect();
        }
        if (mc.player.getHealth() <= 8) lowTicks++;
        if (seen.contains("totem_of_undying") && !Tracker.id(mc.player.getOffhandItem()).equals("totem_of_undying")) noTotemTicks++;
        if (!mc.player.isAlive()) finish(mc, "Verloren");
        else if (!manual && Tracker.now() - last > 200) finish(mc, "Kampf beendet");
    }

    private static boolean has(String part) {
        return seen.stream().anyMatch(s -> s.endsWith(part));
    }

    private static String detect() {
        if (has("end_crystal") || has("respawn_anchor")) return "Crystal";
        if (has("tnt_minecart")) return "Cart";
        if (has("mace")) return "Mace";
        if (has("_spear")) return "Spear";
        if (has("cobweb") && has("lava_bucket")) return "UHC";
        if (has("cobweb")) return "DSMP";
        boolean neth = seen.stream().anyMatch(s -> s.startsWith("netherite_"));
        if (has("splash_potion") && has("totem_of_undying")) return "Neth Pot";
        if (has("splash_potion") && !has("ender_pearl")) return neth ? "Neth Pot" : "Pot";
        if (has("ender_pearl") && (has("totem_of_undying") || has("experience_bottle"))) return "SMP";
        boolean axe = seen.stream().anyMatch(s -> s.endsWith("_axe") && !s.endsWith("pickaxe"));
        if (axe && has("shield")) return "Axe";
        return "Sword";
    }

    public static void finish(Minecraft mc, String end) {
        if (!running) return;
        running = false;
        if (hits + hurts < 3) return;
        mode = forcedMode != null ? forcedMode : detect();
        int swings = hits + misses;
        int acc = swings == 0 ? 0 : hits * 100 / swings;
        List<String> bad = new ArrayList<>();
        if (swings >= 5 && acc < 60) bad.add("Nur " + acc + " % Trefferquote | Erst klicken, wenn er in 3 Blöcken und im Fadenkreuz ist. Übe: Jab/Stun mit Abstand.");
        if (hits >= 4 && weak * 100 / hits > 25) bad.add(weak + " schwache Treffer | Warte auf den vollen Balken, nicht wild klicken.");
        boolean melee = mode.equals("Sword") || mode.equals("Neth Pot") || mode.equals("Pot") || mode.equals("SMP") || mode.equals("UHC");
        if (melee && hits >= 5 && (sprint + crits) * 2 < hits) bad.add("Zu wenig Sprint-Treffer und Crits | Nach jedem Treffer W-Tap oder S-Tap. Übe: W-Tap.");
        if (melee && hits >= 8 && crits == 0) bad.add("Kein einziger Crit | Springen, W loslassen, beim Fallen schlagen. Übe: Standard-Crit.");
        if (hurts >= 5 && jumpResets * 4 < hurts) bad.add("Jump Reset nur " + jumpResets + " von " + hurts + " | Im Trefferaugenblick springen. Übe: Jump Reset.");
        if (worstTaken >= 4) bad.add(worstTaken + " Treffer in Folge kassiert | S halten, Jump Reset oder umdrehen und lösen. Übe: Hit Select.");
        if (gapsHit > 0) bad.add(gapsHit + "x beim Essen getroffen | Erst Abstand oder Block, dann essen.");
        if (lowTicks > 100 && gaps == 0 && pots == 0) bad.add("Lange unter 4 Herzen ohne Heilung | Früher lösen und heilen.");
        if (mode.equals("Axe") && shieldHits > shieldBreaks + 1) bad.add((shieldHits - shieldBreaks) + " Schläge ins Schild ohne Axt | Bei erhobenem Schild die Axt nehmen. Übe: Stun.");
        if (mode.equals("Mace") && slamMiss > 0) bad.add(slamMiss + " Mace-Schläge daneben | Fadenkreuz im Fall nachziehen. Übe: Stun Slam.");
        if ((mode.equals("Crystal") || mode.equals("SMP") || mode.equals("Neth Pot")) && noTotemTicks > 60)
            bad.add("Ohne Totem in der Zweithand: " + noTotemTicks / 20 + " s | Sofort nachlegen.");
        if (badPots > 0) bad.add(badPots + " Tränke zu flach geworfen | Steil nach unten werfen. Übe: Healing Potion.");
        if (mode.equals("UHC") && webs == 0) bad.add("Kein Netz benutzt | Nach Schildbruch Netz unter ihn. Übe: Stun-Web.");
        if (mode.equals("UHC") && water == 0 && hurts > 5) bad.add("Kein Wasser benutzt | Wasser auf der Seite weg von ihm platzieren.");

        List<String> r = new ArrayList<>();
        r.add(end + " | Modus " + mode + ", " + Math.max(1, (last - start) / 20) + " s");
        r.add("Treffer | " + hits + " (" + acc + " % Quote), " + sprint + " Sprint, " + crits + " Crit, " + sweeps + " Sweep, " + weak + " schwach");
        r.add("Verteidigung | " + hurts + " mal getroffen, " + jumpResets + " Jump Resets, längste Serie gegen dich " + worstTaken);
        r.add("Deine beste Combo | " + bestCombo);
        if (bad.isEmpty()) r.add("Keine groben Fehler erkannt | Such dir einen stärkeren Gegner.");
        else {
            r.add("Das lief falsch | " + bad.size() + " Punkte, der erste ist dein nächstes Übungsziel.");
            r.addAll(bad);
        }
        List<String> counters = Store.data.counters.get(mode);
        if (counters != null) {
            r.add("Konter für " + mode + " | Er macht das = du machst das");
            for (String c : counters) r.add(c.replace("=", " | "));
        }
        report = r;
        try {
            Files.createDirectories(Store.dir());
            Path log = Store.dir().resolve("kaempfe.log");
            String head = "== " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) + "\n";
            Files.writeString(log, head + String.join("\n", r.subList(0, Math.min(r.size(), 6 + bad.size()))) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ex) {
            System.err.println("[PvP-Schule] Log: " + ex);
        }
        mc.player.sendSystemMessage(Component.literal("§6[PvP-Schule] " + mode + "-Kampf analysiert: " + bad.size() + " Tipps. §e/pvp analyse"));
    }
}
