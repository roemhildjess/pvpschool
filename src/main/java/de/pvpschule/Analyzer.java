package de.pvpschule;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Beobachtet im 1v1 dich und den Gegner und wertet den Kampf aus. */
public final class Analyzer {
    public record Row(String label, String mine, String theirs) {}
    /** fix = konkreter Verbesserungsschritt, severity 3 = zuerst ändern. */
    public record Problem(String title, String text, String fix, List<String> techniques, int severity) {}

    public static class Report {
        public String headline = "", mode = "Sword", opponent = "", result = "", date = "", time = "";
        public int[] scores = new int[6];
        public final List<Row> rows = new ArrayList<>();
        public final List<Problem> problems = new ArrayList<>();
        public final List<Moves.Move> moves = new ArrayList<>();
        public final List<String> timeline = new ArrayList<>(),
                details = new ArrayList<>(), strengths = new ArrayList<>(), next = new ArrayList<>();
    }

    public static boolean running;
    public static String forcedMode;
    public static String mode = "Sword";
    public static Report last;

    private static boolean manual;
    private static long start, lastAction, lastHit;
    private static UUID target;
    private static String targetName = "";
    private static float targetHealth = 20;

    private static int hits, misses, weak, sprint, crits, jumpResets, combo, bestCombo, shieldHits, shieldBreaks,
            lowTicks, noTotemTicks, pots, badPots, webs, water, gaps, gapsHit, slams, slamMiss;
    private static int oppHits, oppSwings, oppCrits, oppCombo, oppBestCombo, oppGaps, oppGapsPunished, oppBlockTicks,
            ticks, outOfRange, standStill;
    private static double distSum, hitDistSum;
    private static long pendingJump;
    private static boolean oppSwinging, oppEating;
    private static int firstHit; // 1 = du, 2 = Gegner
    private static final Set<String> seen = new HashSet<>();
    private static final List<String> timeline = new ArrayList<>();
    /** Alle weiteren Zähler, Schlüssel frei. */
    private static final Map<String, Integer> n = new HashMap<>();
    private static long myHitAt, hurtAt, boomAt, breakAt, placedObsAt, popAt, spearAt, jumpAt;
    private static float myHealth, oppHealth;
    private static int myTotems;
    private static boolean oppHadTotem;

    private static void inc(String key) { n.merge(key, 1, Integer::sum); }
    private static void sum(String key, int v) { n.merge(key, v, Integer::sum); }
    private static int c(String key) { return n.getOrDefault(key, 0); }

    public static void start(boolean byCommand) {
        running = true;
        manual = byCommand;
        start = lastAction = Tracker.now();
        hits = misses = weak = sprint = crits = jumpResets = combo = bestCombo = shieldHits = shieldBreaks = 0;
        lowTicks = noTotemTicks = pots = badPots = webs = water = gaps = gapsHit = slams = slamMiss = 0;
        oppHits = oppSwings = oppCrits = oppCombo = oppBestCombo = oppGaps = oppGapsPunished = oppBlockTicks = 0;
        ticks = outOfRange = standStill = firstHit = 0;
        distSum = hitDistSum = 0;
        lastHit = pendingJump = -999;
        target = null;
        targetName = "";
        targetHealth = 20;
        oppSwinging = oppEating = false;
        seen.clear();
        timeline.clear();
        n.clear();
        myHitAt = hurtAt = boomAt = breakAt = placedObsAt = popAt = spearAt = jumpAt = -999;
        myHealth = oppHealth = -1;
        myTotems = -1;
        oppHadTotem = false;
        Moves.reset();
    }

    public static String live() {
        return "Analyse " + mode + (targetName.isEmpty() ? "" : " gegen " + targetName) + ": " + hits + " : " + oppHits + " Treffer";
    }

    private static void note(String text) {
        long s = (Tracker.now() - start) / 20;
        timeline.add(String.format("%d:%02d  %s", s / 60, s % 60, text));
    }

    private static void lock() {
        if (target == null && Tracker.opponent() instanceof Player p) {
            target = p.getUUID();
            targetName = p.getName().getString();
            note("Kampf gegen " + targetName);
            Extra.announce(targetName);
        }
    }

    public static void on(Ev e) {
        // 1v1: Mobs, Fallschaden neben Mobs und Ähnliches gehören nicht in die Auswertung.
        if ((e.hit() || e.is(Ev.T.HURT)) && !e.player) return;
        if (running && target != null && (e.hit() || e.is(Ev.T.HURT))
                && !(Tracker.opponent() instanceof Player other && other.getUUID().equals(target))) return;
        if (!running) {
            if (Store.cfg.autoAnalyze && e.player && (e.hit() || e.is(Ev.T.HURT))) start(false);
            else return;
        }
        if (!e.item.isEmpty()) seen.add(e.item);
        observe(e);
        Moves.on(e);
        switch (e.type) {
            case HIT -> {
                lock();
                lastAction = lastHit = e.tick;
                if (firstHit == 0) firstHit = 1;
                hits++;
                hitDistSum += e.dist;
                oppCombo = 0;
                bestCombo = Math.max(bestCombo, ++combo);
                if (combo == 3) inc("combos");
                if (combo == 4) note("Starke Phase: 4 Treffer in Folge");
                if (e.charge < 0.85f && !e.item.equals("mace")) weak++;
                if (e.sprintHit()) sprint++;
                if (e.crit) crits++;
                if (e.targetBlocking) {
                    shieldHits++;
                    if (e.axe()) {
                        shieldBreaks++;
                        note("Du brichst sein Schild");
                    }
                }
                if (oppEating) {
                    oppGapsPunished++;
                    oppEating = false;
                    note("Du bestrafst sein Essen");
                }
                if (e.item.equals("mace") && e.falling) slams++;
            }
            case MISS -> {
                if (e.info.startsWith("Block")) break;
                // Klicks zählen nur im Kampf, nicht beim Abbauen danach.
                if (e.tick - lastAction < 60) {
                    misses++;
                    if (e.item.equals("mace")) slamMiss++;
                }
            }
            case HURT -> {
                lock();
                lastAction = e.tick;
                if (firstHit == 0) firstHit = 2;
                oppHits++;
                combo = 0;
                oppBestCombo = Math.max(oppBestCombo, ++oppCombo);
                if (oppCombo == 3) note("Er hat dich 3x in Folge getroffen (Abstand " + String.format("%.1f", e.oppDist) + ")");
                if (e.oppAir) oppCrits++;
                if (e.health <= 8) note("Kritisch: nur " + Math.round(e.health / 2) + " Herzen");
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
                    if (e.pitch < 55) {
                        badPots++;
                        note("Trank zu flach geworfen");
                    }
                }
                if (e.item.equals("cobweb")) webs++;
                if (e.item.equals("water_bucket")) water++;
                if (e.item.equals("ender_pearl")) note("Du wirfst eine Perle");
            }
            case EATEN -> {
                if (e.item.contains("apple")) {
                    gaps++;
                    if (e.sinceHurt <= 32) {
                        gapsHit++;
                        note("Beim Essen getroffen");
                    }
                }
            }
            default -> { }
        }
    }

    /** Ergänzt den allgemeinen Tipp um das, was in diesem Kampf gemessen wurde. */
    private static String cause(String title) {
        return switch (title) {
            case "Kaum Jump Resets" -> " Gemessen: " + c("jumpEarly") + "x zu früh gesprungen, " + c("jumpLate") + "x zu spät"
                    + (c("jumpEarly") > c("jumpLate") ? " - warte länger." : c("jumpLate") > c("jumpEarly") ? " - reagiere früher." : " - meist gar nicht gesprungen.");
            case "Zu früh geklickt" -> c("missFar") == 0 ? "" : String.format(" Gemessen: deine Fehlklicks kamen im Schnitt bei %.1f Blöcken.", c("farDist") / 10.0 / c("missFar"));
            case "Schwache Treffer" -> c("weakHits") == 0 ? "" : " Gemessen: schwache Treffer im Schnitt bei " + c("weakCharge") / c("weakHits") + " % Balken.";
            case "Später Konter" -> " Gemessen: " + c("counters") + " Konter gezählt.";
            default -> "";
        };
    }

    /** Zusätzliche Messungen für die Modus-Auswertung. */
    private static void observe(Ev e) {
        long t = e.tick;
        switch (e.type) {
            case HIT -> {
                if (e.charge < 0.85f && !e.item.equals("mace")) {
                    inc("weakHits");
                    sum("weakCharge", Math.round(e.charge * 100));
                }
                if (t - hurtAt <= 30) {
                    inc("counters");
                    sum("reaction", (int) (t - hurtAt) * 50);
                    hurtAt = -999;
                }
                myHitAt = t;
                if (e.behind) inc("backstabs");
                if (e.swapped) inc("swapHits");
                if (e.sword() && e.ground && !e.sprint && e.charge > 0.9f) inc("sweeps");
                if (e.item.endsWith("_spear")) inc("jabs");
                if (e.axe() && e.targetBlocking) breakAt = t;
                else if (t - breakAt <= 20) {
                    inc("followups");
                    if (e.item.equals("mace")) inc("stunSlams");
                    breakAt = -999;
                }
            }
            case MISS -> {
                if (e.info.contains("Reichweite")) {
                    inc("missFar");
                    sum("farDist", (int) Math.round(e.dist * 10));
                }
                else if (e.info.contains("Grad")) {
                    inc("missAim");
                    if (!e.aimType.isEmpty()) inc("aim:" + e.aimType);
                }
                if (e.item.endsWith("_spear")) inc("jabMiss");
            }
            case HURT -> {
                if (t - jumpAt > 3 && t - jumpAt <= 10) inc("jumpEarly");
                hurtAt = t;
                if (e.oppDist > 6) inc("farHits");
                if (e.behind) inc("backHits");
            }
            case JUMP -> {
                jumpAt = t;
                if (t - hurtAt > 4 && t - hurtAt <= 12) inc("jumpLate");
            }
            case W_UP, S_DOWN -> {
                if (t - myHitAt <= 10) {
                    inc("resets");
                    myHitAt = -999;
                }
            }
            case USE -> {
                inc("use:" + e.item);
                if (e.item.equals("splash_potion") && e.health <= 8) inc("latePot");
                if (e.item.equals("experience_bottle") && e.oppDist < 6) inc("mendClose");
                if (e.item.endsWith("_spear")) {
                    inc("spearUse");
                    spearAt = t;
                }
            }
            case PLACED -> {
                inc("put:" + e.item);
                if (e.item.equals("cobweb") && e.near >= 0 && e.near < 1.3) inc("webOn");
                if (e.item.equals("obsidian")) {
                    placedObsAt = t;
                    if (t - myHitAt <= 20) inc("hitObsidian");
                }
                if (e.item.equals("end_crystal")) {
                    if (e.oppAir) inc("crystalAir");
                    if (t - placedObsAt <= 10) inc("fastCrystal");
                }
            }
            case BOOM -> {
                inc("booms");
                if (e.oppAir) inc("boomAir");
                boomAt = t;
            }
            case OPP_HURT -> {
                if (t - spearAt <= 60) {
                    inc("chargeHits");
                    spearAt = -999;
                }
            }
            default -> { }
        }
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            running = false;
            return;
        }
        if (!running) return;
        ticks++;
        if (ticks % 20 == 1) {
            var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (!inv.getItem(i).isEmpty()) seen.add(Tracker.id(inv.getItem(i)));
            }
            mode = forcedMode != null ? forcedMode : detect();
        }
        if (mc.player.getHealth() <= 8) lowTicks++;
        if (seen.contains("totem_of_undying") && !Tracker.id(mc.player.getOffhandItem()).equals("totem_of_undying")) noTotemTicks++;

        LivingEntity opp = null;
        for (Player p : mc.level.players()) {
            if (target != null && p.getUUID().equals(target)) opp = p;
        }
        if (opp != null) {
            watch(mc, opp);
            Moves.tick(mc, opp);
        }
        vitals(mc, opp);

        if (!mc.player.isAlive()) finish(mc, "Niederlage");
        else if (target != null && (opp != null ? !opp.isAlive() || opp.getHealth() <= 0 : targetHealth <= 6 && Tracker.now() - lastHit < 30))
            finish(mc, "Sieg");
        else if (!manual && Tracker.now() - lastAction > 400) finish(mc, "Kampf beendet");
    }

    /** Schaden, Totems und Bewegung. */
    private static void vitals(Minecraft mc, LivingEntity opp) {
        long t = Tracker.now();
        float mine = mc.player.getHealth();
        if (myHealth >= 0 && mine < myHealth) {
            sum("damageTaken", Math.round((myHealth - mine) * 10));
            Moves.damage(Math.round((myHealth - mine) * 10));
            if (t - boomAt <= 6) sum("selfBoom", Math.round((myHealth - mine) * 10));
        }
        myHealth = mine;

        var inv = mc.player.getInventory();
        int totems = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (Tracker.id(inv.getItem(i)).equals("totem_of_undying")) totems++;
        }
        boolean offTotem = Tracker.id(mc.player.getOffhandItem()).equals("totem_of_undying");
        if (myTotems >= 0 && totems < myTotems && mc.player.hurtTime > 0) {
            inc("pops");
            popAt = t;
            note("Dein Totem ist geplatzt");
        }
        myTotems = totems;
        if (popAt > 0 && offTotem && t > popAt) {
            inc("retotems");
            sum("retotemMs", (int) (t - popAt) * 50);
            popAt = -999;
        }

        if (mc.options.keyLeft.isDown() || mc.options.keyRight.isDown()) {
            if (opp != null && mc.player.distanceTo(opp) < 6) inc("strafeTicks");
        }
        if (opp == null) return;
        if (mc.player.distanceTo(opp) < 6) inc("closeTicks");
        float theirs = opp.getHealth();
        if (oppHealth >= 0 && theirs < oppHealth) {
            sum("damageDealt", Math.round((oppHealth - theirs) * 10));
            if (t - boomAt <= 6) {
                inc("boomHits");
                sum("boomDamage", Math.round((oppHealth - theirs) * 10));
            }
        }
        oppHealth = theirs;
        boolean has = Tracker.id(opp.getOffhandItem()).equals("totem_of_undying");
        if (oppHadTotem && !has && opp.hurtTime > 0) {
            inc("oppPops");
            note("Sein Totem ist geplatzt");
        }
        oppHadTotem = has;
    }

    private static void watch(Minecraft mc, LivingEntity opp) {
        double d = mc.player.distanceTo(opp);
        distSum += d;
        targetHealth = opp.getHealth();
        if (d > 3.5) outOfRange++;
        var v = mc.player.getDeltaMovement();
        if (d < 5 && v.x * v.x + v.z * v.z < 0.001) standStill++;
        if (opp.swinging && !oppSwinging) oppSwings++;
        oppSwinging = opp.swinging;
        if (opp.isBlocking()) oppBlockTicks++;
        boolean eats = opp.isUsingItem() && Tracker.id(opp.getUseItem()).contains("apple");
        if (eats && !oppEating) {
            oppGaps++;
            note("Er isst einen Goldapfel (Abstand " + String.format("%.1f", d) + ")");
        }
        oppEating = eats;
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
        if (has("splash_potion")) return neth ? "Neth Pot" : "Pot";
        if (has("ender_pearl") && (has("totem_of_undying") || has("experience_bottle") || neth && has("golden_apple"))) return "SMP";
        boolean axe = seen.stream().anyMatch(s -> s.endsWith("_axe") && !s.endsWith("pickaxe"));
        if (axe && has("shield")) return "Axe";
        return "Sword";
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    private static int pct(int part, int all) { return all == 0 ? 0 : part * 100 / all; }

    private static String aimReason(String type) {
        return switch (type) {
            case "Jump Crit" -> "er war in der Luft";
            case "Strafe" -> "er hat die Richtung gewechselt";
            case "Flick" -> "nach einer schnellen Drehung oder weit daneben";
            case "Präzision" -> "knapp daneben";
            default -> "er lief seitlich";
        };
    }

    private static String aimFix(String type) {
        return switch (type) {
            case "Jump Crit" -> "Beim Springen die Maus senkrecht mitführen, erst klicken, wenn das Fadenkreuz wieder auf ihm liegt.";
            case "Strafe" -> "Nach seinem Richtungswechsel nicht überziehen: kurz folgen, dann klicken.";
            case "Flick" -> "Erst die Maus zu ihm bringen und stoppen, dann klicken. Nicht während der Bewegung.";
            case "Präzision" -> "Auf die Körpermitte zielen statt auf den Rand.";
            default -> "Maus gleichmäßig in seiner Geschwindigkeit mitziehen.";
        };
    }

    private static Problem prob(String title, String text, String fix, int severity, List<String> techniques) {
        return new Problem(title, text, fix, techniques, severity);
    }

    private static String hearts(int tenths) { return String.format("%.1f", tenths / 20.0); }

    public static void finish(Minecraft mc, String end) {
        if (!running) return;
        running = false;
        if (hits + oppHits < 3) {
            if (manual) Extra.say("Kampf zu kurz für eine Auswertung (unter 3 Treffer).");
            return;
        }
        mode = forcedMode != null ? forcedMode : detect();
        long seconds = Math.max(1, (Tracker.now() - start) / 20);
        int swings = hits + misses, acc = pct(hits, swings);
        int special = pct(sprint + crits, hits);

        // Heil-Tipps nur, wenn du überhaupt etwas zum Heilen dabeihattest.
        boolean canHeal = !Stats.noHealing(mode) && (has("golden_apple") || has("splash_potion"));

        Archive.data();
        Report r = new Report();
        r.mode = mode;
        r.result = end;
        r.date = java.time.LocalDate.now().toString();
        r.time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        r.opponent = targetName.isEmpty() ? "unbekannt" : targetName;
        r.headline = end + " gegen " + r.opponent + " - " + mode + ", " + seconds + " s";
        r.scores = new int[]{
                swings < 3 ? -1 : clamp(acc * 100 / 80),
                hits < 3 ? -1 : clamp(100 - pct(weak, hits) * 2),
                hits < 3 ? -1 : clamp(special * 100 / 80),
                oppHits < 3 ? -1 : clamp(100 - Math.max(0, oppBestCombo - 1) * 20 + pct(jumpResets, oppHits) / 2 - 10),
                !canHeal || lowTicks == 0 && gaps + pots == 0 ? -1 : clamp(100 - gapsHit * 30 - badPots * 25 - (lowTicks > 100 && gaps + pots == 0 ? 60 : 0)),
                clamp(pct(hits, hits + oppHits) * 100 / 65)};

        r.rows.add(new Row("Treffer", "" + hits, "" + oppHits));
        r.rows.add(new Row("Trefferquote", acc + " %", oppSwings == 0 ? "?" : Math.min(100, pct(oppHits, oppSwings)) + " %"));
        r.rows.add(new Row("Längste Combo", "" + bestCombo, "" + oppBestCombo));
        r.rows.add(new Row("Crits", "" + crits, "~" + oppCrits));
        if (!Stats.noHealing(mode)) r.rows.add(new Row("Goldäpfel", "" + gaps, "" + oppGaps));
        r.rows.add(new Row("Erster Treffer", firstHit == 1 ? "ja" : "nein", firstHit == 2 ? "ja" : "nein"));
        r.rows.add(new Row("Sprint-Treffer", "" + sprint, "-"));
        r.rows.add(new Row("Jump Resets", jumpResets + "/" + oppHits, "-"));
        r.rows.add(new Row("Treffer-Abstand", hits == 0 ? "-" : String.format("%.1f", hitDistSum / hits), "-"));

        r.rows.add(new Row("Schaden (Herzen)", c("damageDealt") == 0 ? "?" : hearts(c("damageDealt")), hearts(c("damageTaken"))));
        r.rows.add(new Row("Geplatzte Totems", "" + c("pops"), "" + c("oppPops")));

        List<Problem> p = r.problems;
        List<String> good = r.strengths;
        boolean melee = !mode.equals("Crystal") && !mode.equals("Cart") && !mode.equals("Mace") && !mode.equals("Spear");
        int strafe = pct(c("strafeTicks"), c("closeTicks"));
        int reaction = c("counters") == 0 ? -1 : c("reaction") / c("counters");

        r.details.add("Allgemein");
        r.details.add("Daneben: " + c("missFar") + "x zu weit weg, " + c("missAim") + "x am Ziel vorbei");
        r.details.add("Strafen im Nahkampf: " + strafe + " %");
        r.details.add("Konterzeit nach seinem Treffer: " + (reaction < 0 ? "kein Konter" : reaction + " ms"));
        r.details.add("Sprint-Resets nach Treffern: " + c("resets") + "/" + hits);
        r.details.add("Abstand im Schnitt: " + (ticks == 0 ? "-" : String.format("%.1f", distSum / ticks)));

        // Fehler in jedem Modus
        if (c("missFar") >= 2) p.add(prob("Zu früh geklickt", c("missFar") + " Schläge außer Reichweite (über 3 Blöcke).", "Erst klicken, wenn er nah genug ist. Mit W und S um 3 Blöcke pendeln, bis du das Maß im Gefühl hast.", c("missFar") >= 5 ? 3 : 2, Recommend.pick(mode, 4, "range")));
        String aim = "Tracking";
        int most = 0;
        StringBuilder why = new StringBuilder();
        for (String type : AimTrainer.MODES) {
            int count = c("aim:" + type);
            if (count == 0) continue;
            why.append(why.length() == 0 ? "" : ", ").append(count).append("x ").append(aimReason(type));
            if (count > most) {
                most = count;
                aim = type;
            }
        }
        if (c("missAim") >= 2) p.add(prob("Am Ziel vorbei", c("missAim") + " Schläge neben ihm" + (why.length() == 0 ? "." : ": " + why + "."), aimFix(aim), c("missAim") >= 6 ? 3 : 2, List.of("Aim: " + aim)));
        if (hits >= 4 && pct(weak, hits) > 20) p.add(prob("Schwache Treffer", weak + " von " + hits + " ohne vollen Balken.", "Nach jedem Klick auf den Balken warten. Die W-Tap-Übung zählt nur Treffer mit vollem Balken.", 3, Recommend.pick(mode, 4, "timing")));
        if (melee && hits >= 4 && special < 60) p.add(prob("Kaum Sprint-Treffer und Crits", "Nur " + special + " % deiner Treffer hatten Rückstoß oder Extraschaden.", "Vor jedem Treffer entweder Sprint erneuern oder fallend schlagen.", 3, Recommend.pick(mode, 4, "sprint", "crit")));
        if (melee && hits >= 4 && c("resets") * 2 < hits) p.add(prob("Sprint nicht zurückgesetzt", "Nur " + c("resets") + " Resets bei " + hits + " Treffern.", "Direkt im Moment des Treffers W lösen oder S antippen.", 2, Recommend.pick(mode, 4, "sprint")));
        if (melee && hits >= 6 && crits == 0) p.add(prob("Kein einziger Crit", "Du hast nie fallend getroffen.", "Nach seinem Treffer oder aus Abstand springen und beim Fallen schlagen.", 2, Recommend.pick(mode, 4, "crit")));
        if (oppHits >= 4 && jumpResets * 3 < oppHits) p.add(prob("Kaum Jump Resets", jumpResets + " bei " + oppHits + " kassierten Treffern.", "Beim roten Aufleuchten springen, Leertaste nicht gedrückt halten.", 2, Recommend.pick(mode, 4, "jumpreset")));
        if (oppBestCombo >= 3) p.add(prob("In Combos gefangen", "Er traf dich " + oppBestCombo + "x in Folge.", "Zuerst Jump Reset, damit du weniger weit fliegst. Reicht das nicht: S halten oder ganz abdrehen.", oppBestCombo >= 5 ? 3 : 2, Recommend.pick(mode, 4, "combo_escape")));
        if (melee && hits >= 3 && bestCombo < 3) p.add(prob("Keine Combo aufgebaut", "Deine längste Serie waren " + bestCombo + " Treffer.", "Nach jedem Treffer Sprint erneuern und 3 Blöcke Abstand halten, dann kommt er nicht zum Zurückschlagen.", 2, Recommend.pick(mode, 4, "combo_build")));
        else if (melee && bestCombo >= 3 && c("combos") < 3) p.add(prob("Combos ausbauen", c("combos") + " Serien mit 3+ Treffern, längste " + bestCombo + ".", "Nah dran auf Sweeps mit Strafe wechseln, auf Abstand mit Uppercut wieder einsteigen.", 1, Recommend.pick(mode, 4, "combo_build", "pressure")));
        if (reaction > 450) p.add(prob("Später Konter", "Im Schnitt " + reaction + " ms nach seinem Treffer.", "Fadenkreuz auf ihm lassen und direkt beim Aufleuchten klicken.", 1, Recommend.pick(mode, 4, "late")));
        if (firstHit == 2) p.add(prob("Ersten Treffer verloren", "Er hat den Kampf eröffnet.", "Mit Sprung nach vorn reingehen oder kurz vor seinem Schlag zurückweichen und dann bestrafen.", 1, Recommend.pick(mode, 4, "firsthit")));
        if (c("closeTicks") > 100 && strafe < 25 && !mode.equals("Crystal")) p.add(prob("Kaum gestraft", "Nur " + strafe + " % der Nahkampfzeit mit A oder D.", "Kreise um ihn und wechsle die Richtung nach ein bis zwei Treffern.", 1, Recommend.pick(mode, 4, "strafe")));
        if (ticks > 100 && pct(standStill, ticks) > 15) p.add(prob("Stehen geblieben", pct(standStill, ticks) + " % der Zeit still in seiner Nähe.", "Immer eine Bewegungstaste halten.", 2, Recommend.pick(mode, 4, "still")));
        if (oppGaps > 0 && oppGapsPunished == 0) p.add(prob("Sein Essen nicht bestraft", "Er aß " + oppGaps + "x ungestört.", "Sobald er isst: hinsprinten und Treffer setzen.", 2, Recommend.pick(mode, 4, "opp_eats")));
        if (gapsHit > 0) p.add(prob("Beim Essen getroffen", gapsHit + " von " + gaps + " Äpfeln.", "Erst Abstand schaffen, dann essen.", 2, Recommend.pick(mode, 4, "ate_hit")));
        if (canHeal && lowTicks > 100 && gaps + pots == 0) p.add(prob("Nicht geheilt", lowTicks / 20 + " s unter 4 Herzen ohne Heilung.", "Ab 5 Herzen lösen und heilen.", 3, Recommend.pick(mode, 4, "noheal")));

        int tookCrits = oppCrits;
        if (melee && tookCrits >= 3) p.add(prob("Seine Crits kassiert", "Etwa " + tookCrits + " seiner Treffer kamen aus der Luft.", "Direkt nach seinem Crit zurückschlagen oder ihn vorher wegstoßen.", 2, Recommend.pick(mode, 4, "took_crit")));
        if (c("backHits") >= 2) p.add(prob("Er kam hinter dich", c("backHits") + " Treffer von hinten.", "Mitdrehen und Schild in seine Richtung.", 2, Recommend.pick(mode, 4, "behind")));
        if (c("farHits") >= 2) p.add(prob("Von Weitem getroffen", c("farHits") + " Treffer aus über 6 Blöcken (Pfeile).", "Im Zickzack laufen und selbst den Bogen nutzen.", 1, Recommend.pick(mode, 4, "bow")));
        if ((mode.equals("Axe") || mode.equals("UHC") || mode.equals("Cart")) && seconds > 20 && c("use:bow") + c("use:crossbow") == 0)
            p.add(prob("Bogen und Armbrust nicht genutzt", "Kein Schuss in " + seconds + " s.", "Schuss beim Reinlaufen oder wenn er isst.", 1, Recommend.pick(mode, 4, "bow")));
        if (end.equals("Niederlage")) p.add(prob("Niederlage nacharbeiten", "Diesmal hat er gewonnen.", "Schau unter Konter und Verlauf, womit er dich bekommen hat, und passe deinen Spielstil an.", 1, Recommend.pick(mode, 4, "lost")));

        switch (mode) {
            case "Sword" -> {
                r.details.add("Schwert");
                r.details.add("Sweeps: " + c("sweeps") + ", Backstabs: " + c("backstabs"));
            }
            case "Axe" -> {
                r.details.add("Axt und Schild");
                r.details.add("Schläge ins Schild: " + shieldHits + ", Schildbrüche: " + shieldBreaks + ", danach getroffen: " + c("followups"));
                r.details.add("Sein Schild oben: " + oppBlockTicks / 20 + " s, Schild benutzt: " + c("use:shield") + "x");
                if (shieldHits > shieldBreaks) p.add(prob("Ins Schild geschlagen", (shieldHits - shieldBreaks) + " Schläge ohne Axt.", "Schild oben heißt Axt. Lege sie auf eine schnelle Taste.", 3, Recommend.pick(mode, 4, "shield_hit")));
                if (shieldBreaks > c("followups")) p.add(prob("Schildbruch nicht genutzt", (shieldBreaks - c("followups")) + "x kein Treffer danach.", "Immer zweimal klicken: Bruch, dann sofort Treffer.", 3, Recommend.pick(mode, 4, "shield_follow")));
                if (c("use:shield") == 0) p.add(prob("Schild nie benutzt", "Du hast nicht geblockt.", "Nach deinem Treffer kurz Schild hoch.", 2, Recommend.pick(mode, 4, "shield_use")));
                if (shieldBreaks > 0 && shieldBreaks == c("followups")) good.add("Jeder Schildbruch wurde genutzt");
            }
            case "UHC" -> {
                r.details.add("UHC");
                r.details.add("Netze: " + c("put:cobweb") + " (unter ihm: " + c("webOn") + "), Lava: " + c("put:lava") + ", Wasser: " + c("put:water"));
                r.details.add("Bogenschüsse: " + c("use:bow") + ", Armbrust: " + c("use:crossbow") + ", Schildbrüche: " + shieldBreaks);
                if (c("put:cobweb") == 0) p.add(prob("Kein Netz benutzt", "Netze hast du nie platziert.", "Nach jedem Schildbruch Netz unter ihn.", 3, Recommend.pick(mode, 4, "web")));
                else if (c("webOn") * 2 < c("put:cobweb")) p.add(prob("Netze daneben", "Nur " + c("webOn") + " von " + c("put:cobweb") + " unter ihm.", "Auf seinen Standblock zielen, bei Bewegung einen Block vor ihn.", 2, Recommend.pick(mode, 4, "web")));
                if (c("put:lava") == 0) p.add(prob("Keine Lava", "Lava nie eingesetzt.", "Wenn er isst oder im Netz steht: Lava vor die Füße und zurücknehmen.", 2, Recommend.pick(mode, 4, "lava")));
                if (c("put:water") == 0 && oppHits > 5) p.add(prob("Kein Wasser", "Kein Wasser benutzt.", "Bei Lava oder Netz sofort Wasser setzen.", 1, Recommend.pick(mode, 4, "water")));
            }
            case "SMP", "DSMP" -> {
                r.details.add(mode);
                r.details.add("Perlen: " + c("use:ender_pearl") + ", XP-Flaschen: " + c("use:experience_bottle") + ", Äpfel: " + gaps);
                r.details.add("Netze: " + c("put:cobweb") + " (unter ihm: " + c("webOn") + "), Attribute-Swaps: " + c("swapHits"));
                if (c("mendClose") > 3) p.add(prob("Zu nah repariert", c("mendClose") + " XP-Flaschen unter 6 Blöcken.", "Erst Perle oder Netz, dann reparieren.", 2, Recommend.pick(mode, 4, "mend")));
                if (c("use:ender_pearl") == 0 && lowTicks > 100) p.add(prob("Perle nicht zur Flucht genutzt", "Lange wenig Leben, keine Perle.", "Unter 5 Herzen wegperlen und heilen.", 2, Recommend.pick(mode, 4, "pearl")));
                if (mode.equals("DSMP") && c("put:cobweb") == 0) p.add(prob("Kein Netz benutzt", "Netze nie platziert.", "Netz unter ihn, um Combos zu starten.", 2, Recommend.pick(mode, 4, "web")));
            }
            case "Neth Pot", "Pot" -> {
                r.details.add("Tränke");
                r.details.add("Geworfen: " + pots + ", zu flach: " + badPots + ", erst unter 4 Herzen: " + c("latePot"));
                if (pots > 0 && c("latePot") * 2 > pots) p.add(prob("Zu spät gepottet", c("latePot") + " von " + pots + " erst unter 4 Herzen.", "Ab 5 bis 6 Herzen werfen, nach deinem Treffer, wenn er zurückfliegt.", 3, Recommend.pick(mode, 4, "pot")));
                if (pots == 0 && lowTicks > 40) p.add(prob("Keine Tränke geworfen", "Trotz wenig Leben.", "Tränke fest auf zwei Hotbar-Tasten legen.", 3, Recommend.pick(mode, 4, "pot")));
                if (pots > 0 && badPots == 0) good.add("Alle Tränke steil genug");
            }
            case "Mace" -> {
                r.details.add("Mace");
                r.details.add("Slams: " + slams + " getroffen, " + slamMiss + " daneben, Stun Slams: " + c("stunSlams"));
                r.details.add("Windladungen: " + c("use:wind_charge") + ", Perlen: " + c("use:ender_pearl") + ", Swaps: " + c("swapHits"));
                if (slamMiss > slams) p.add(prob("Mehr Slams daneben als getroffen", slamMiss + " zu " + slams + ".", "Beim Fallen Blick auf seinen Kopf, erst kurz vor ihm klicken.", 3, Recommend.pick(mode, 4, "mace_miss")));
                if (oppBlockTicks > 20 && c("stunSlams") == 0) p.add(prob("Schild nicht vor dem Slam gebrochen", "Er blockte " + oppBlockTicks / 20 + " s, kein Stun Slam.", "Im Fall erst Axt, sofort Mace.", 3, Recommend.pick(mode, 4, "mace_block")));
                if (c("use:wind_charge") == 0) p.add(prob("Keine Windladung", "Du hast dich nie hochgeschossen.", "Windladung vor die Füße und im richtigen Moment springen.", 2, Recommend.pick(mode, 4, "mace_move")));
            }
            case "Crystal" -> {
                int crystals = c("put:end_crystal"), booms = c("booms");
                r.details.add("Crystal");
                r.details.add("Obsidian: " + c("put:obsidian") + ", Kristalle: " + crystals + " (schnell nach Obsidian: " + c("fastCrystal") + ")");
                r.details.add("Gezündet: " + booms + ", davon er in der Luft: " + c("boomAir") + ", mit Schaden: " + c("boomHits"));
                r.details.add("Hit-Crystal-Ansätze: " + c("hitObsidian") + ", Anker: " + c("put:respawn_anchor") + ", Glowstone: " + c("use:glowstone"));
                r.details.add("Selbstschaden durch Kristalle: " + hearts(c("selfBoom")) + " Herzen");
                r.details.add("Re-Totem: " + (c("retotems") == 0 ? "-" : c("retotemMs") / c("retotems") + " ms") + ", ohne Totem: " + noTotemTicks / 20 + " s");
                if (booms >= 3 && c("boomAir") * 2 < booms) p.add(prob("Gezündet, als er am Boden war", (booms - c("boomAir")) + " von " + booms + ".", "Erst schlagen, während er fliegt Obsidian, Kristall, zünden.", 3, Recommend.pick(mode, 4, "crystal")));
                if (crystals > booms + 1) p.add(prob("Kristalle nicht gezündet", (crystals - booms) + " blieben stehen.", "Nach dem Setzen sofort Linksklick, ohne die Maus zu bewegen.", 2, Recommend.pick(mode, 4, "crystal")));
                if (hits >= 3 && c("hitObsidian") == 0) p.add(prob("Treffer nicht in Hit Crystal verwandelt", hits + " Treffer, danach nie Obsidian.", "Nach jedem Schlag direkt Obsidian-Taste.", 3, Recommend.pick(mode, 4, "crystal")));
                if (c("selfBoom") > 100) p.add(prob("Viel Selbstschaden", hearts(c("selfBoom")) + " Herzen.", "Obsidian zwischen dich und den Kristall oder Anker.", 2, Recommend.pick(mode, 4, "anchor", "crystal")));
                if (c("put:respawn_anchor") == 0) p.add(prob("Keine Anker", "Anker nie eingesetzt.", "Wenn er tiefer oder im Loch steht: Anker mit Deckung.", 1, Recommend.pick(mode, 4, "anchor")));
            }
            case "Cart" -> {
                r.details.add("Cart");
                r.details.add("Schienen: " + c("put:rail") + ", TNT-Loren: " + c("put:tnt_minecart") + ", Bogenschüsse: " + c("use:bow"));
                if (c("put:rail") > c("put:tnt_minecart")) p.add(prob("Schiene ohne Lore", (c("put:rail") - c("put:tnt_minecart")) + "x.", "Schiene und Lore direkt nebeneinander auf die Hotbar.", 3, Recommend.pick(mode, 4, "cart")));
                if (c("put:tnt_minecart") > c("use:bow")) p.add(prob("Lore nicht gezündet", "Mehr Loren als Pfeile.", "Bogen vor dem Legen bereithalten.", 2, Recommend.pick(mode, 4, "cart")));
            }
            case "Spear" -> {
                r.details.add("Speer");
                r.details.add("Stiche: " + c("jabs") + " getroffen, " + c("jabMiss") + " daneben");
                r.details.add("Sturmangriffe: " + c("spearUse") + ", Treffer mit Anlauf: " + c("chargeHits"));
                if (c("jabMiss") > c("jabs")) p.add(prob("Stiche daneben", c("jabMiss") + " daneben, " + c("jabs") + " getroffen.", "Speer braucht Abstand: nicht zu nah und nicht zu weit, voller Balken.", 3, Recommend.pick(mode, 4, "spear", "range")));
                if (c("chargeHits") == 0) p.add(prob("Kein Treffer mit Anlauf", "Der Sturmangriff hat nie getroffen.", "Rechtsklick früh halten und geradlinig auf ihn zurennen.", 2, Recommend.pick(mode, 4, "spear")));
            }
            default -> { }
        }
        if ((mode.equals("Crystal") || mode.equals("SMP") || mode.equals("DSMP") || mode.equals("Neth Pot")) && noTotemTicks > 60)
            p.add(prob("Ohne Totem", noTotemTicks / 20 + " s ohne Totem in der Zweithand.", "Nach dem Platzen sofort nachlegen, Totem auf der Tausch-Taste bereithalten.", 3, Recommend.pick(mode, 4, "totem")));

        for (int i = 0; i < p.size(); i++) {
            Problem x = p.get(i);
            p.set(i, new Problem(x.title(), x.text() + cause(x.title()), x.fix(), Guides.drills(x.title(), mode, x.techniques()), x.severity()));
        }
        p.sort(Comparator.comparingInt((Problem x) -> x.severity()).reversed());

        if (swings >= 5 && acc >= 70) good.add("Gutes Aim: " + acc + " % Trefferquote");
        if (hits >= 5 && pct(weak, hits) <= 10) good.add("Sauberes Timing: fast immer voller Balken");
        if (oppHits >= 4 && jumpResets * 2 >= oppHits) good.add("Starke Jump Resets");
        if (bestCombo >= 4) good.add("Combo mit " + bestCombo + " Treffern");
        if (oppGapsPunished > 0) good.add("Sein Essen bestraft");
        if (strafe >= 45) good.add("Viel Bewegung beim Strafen");

        r.timeline.addAll(timeline);
        r.moves.addAll(Moves.report(mode));
        // Nächste Schritte: wandert mit jedem Kampf durch alles, was der Modus hergibt.
        List<String> open = new ArrayList<>(Recommend.all(mode));
        open.removeIf(name -> Store.cfg.known.contains(name) || p.stream().anyMatch(x -> x.techniques().contains(name)));
        if (!open.isEmpty()) {
            int from = (Stats.fights().size() * 4) % open.size();
            for (int i = 0; i < Math.min(4, open.size()); i++) r.next.add(open.get((from + i) % open.size()));
        }
        last = r;
        Stats.addReport(r);
        Archive.add(r, hits, oppHits, bestCombo, (int) seconds);
        Extra.record(r);

        Stats.Fight f = new Stats.Fight();
        f.mode = mode;
        f.result = end;
        f.date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM. HH:mm"));
        f.scores = r.scores;
        f.aim = aim;
        for (Problem x : p) {
            if (x.techniques().isEmpty()) f.todo.add("|" + x.title());
            for (String name : x.techniques()) f.todo.add(name + "|" + x.title());
        }
        Stats.add(f);

        mc.player.sendSystemMessage(Component.literal("§6[PvP-Schule] " + end + ": " + p.size() + " Punkte zum Üben. §eMenü (O) > Letzte Auswertung"));
    }
}
