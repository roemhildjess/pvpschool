package de.pvpschule;

import java.util.*;
import java.util.function.Predicate;

import static de.pvpschule.Ev.T.*;

/** Übungsmodus: Jede Regel prüft Versuche und nennt den Fehler. 20 Ticks = 1 Sekunde. */
public final class Drills {
    record Req(Predicate<Ev> ok, String fail) {}
    record Step(int ticks, Predicate<Ev> ok, String miss, Predicate<Ev> bad, String badMsg) {}
    record Rule(String task, Predicate<Ev> trigger, List<Req> req, List<Step> steps) {
        Rule req(Predicate<Ev> ok, String fail) {
            List<Req> l = new ArrayList<>(req);
            l.add(new Req(ok, fail));
            return new Rule(task, trigger, l, steps);
        }
        Rule then(int ticks, Predicate<Ev> ok, String miss) {
            return then(ticks, ok, miss, null, null);
        }
        Rule then(int ticks, Predicate<Ev> ok, String miss, Predicate<Ev> bad, String badMsg) {
            List<Step> l = new ArrayList<>(steps);
            l.add(new Step(ticks, ok, miss, bad, badMsg));
            return new Rule(task, trigger, req, l);
        }
    }

    private static final Map<String, Rule> RULES = new HashMap<>();

    private static Rule rule(String task, Predicate<Ev> trigger) {
        return new Rule(task, trigger, List.of(), List.of());
    }

    private static void add(Rule r, String... names) {
        for (String n : names) RULES.put(n, r);
    }

    private static Rule crit(Predicate<Ev> trigger, String task) {
        return rule(task, trigger)
                .req(e -> !e.ground, "Nicht gesprungen")
                .req(e -> e.falling, "Zu früh: im Aufsteigen getroffen")
                .req(e -> !e.sprint, "Noch im Sprint: W vorher loslassen")
                .req(e -> e.charge > 0.9f, "Balken nicht voll");
    }

    static {
        Predicate<Ev> hit = Ev::hit;
        Rule wtap = rule("Sprint-Treffer, W loslassen, neu drücken", hit)
                .req(e -> e.sprint, "Treffer ohne Sprint")
                .req(e -> e.charge >= 0.85f, "Balken nicht voll")
                .then(10, e -> e.is(W_UP), "W nicht losgelassen", Ev::hit, "Wieder geschlagen, ohne W loszulassen")
                .then(10, e -> e.is(W_DOWN), "W zu spät neu gedrückt");
        add(wtap, "W-Tap");
        add(wtap.then(30, Ev::sprintHit, "Kein zweiter Sprint-Treffer",
                e -> e.hit() && !e.sprint, "Treffer ohne Sprint"), "Pausing W-Tap");
        add(rule("Sprint-Treffer, kurz S, wieder W", hit)
                .req(e -> e.sprint, "Treffer ohne Sprint")
                .then(10, e -> e.is(S_DOWN), "S nicht oder zu spät gedrückt", Ev::hit, "Geschlagen statt S")
                .then(20, e -> e.is(W_DOWN) || (e.is(S_UP) && e.w), "Nicht wieder nach vorn"), "S-Tap");
        add(crit(hit, "Springen, W los, beim Fallen schlagen"), "Standard-Crit", "Standard Crit");
        add(crit(Ev::critHit, "Crit, dann W halten und seinen Treffer nehmen")
                .then(20, e -> e.is(HURT) && e.w, "Er hat nicht zurückgeschlagen",
                        e -> e.is(W_UP), "W zu früh losgelassen"), "No Knockback Crit");
        add(rule("Wenn du getroffen wirst: sofort springen (ohne Dauer-Leertaste)", e -> e.is(HURT))
                .then(4, e -> e.is(JUMP) || (e.is(HURT) && e.sinceJump <= 3), "Nicht oder zu spät gesprungen"), "Jump Reset");
        add(rule("Lass ihn zuerst schlagen, dann sofort kontern", e -> e.is(HURT))
                .req(e -> e.sinceHit > 12, "Zu früh: du hast vor ihm geschlagen")
                .then(10, Ev::hit, "Konter zu spät oder ausgeblieben",
                        e -> e.is(MISS), "Konter daneben (Reichweite oder Aim)"), "Hit Select");
        add(crit(hit, "Crit, dann sofort S").then(8, e -> e.is(S_DOWN), "Nach dem Crit kein S"), "S-Crit");
        add(rule("Nach seinem Treffer springen und beim Fallen critten", e -> e.is(HURT))
                .then(20, Ev::critHit, "Kein Crit nach seinem Treffer",
                        e -> e.hit() && !e.crit, "Treffer war kein Crit"), "Punish Crit");
        add(rule("Zwei Crits direkt nacheinander", Ev::critHit)
                .then(25, Ev::critHit, "Zweiter Crit fehlt",
                        e -> e.hit() && !e.crit, "Zweiter Treffer war kein Crit"), "Double Crit");
        Rule deflect = rule("Direkt nach seinem Treffer ein Sprint-Treffer", e -> e.is(HURT))
                .then(8, Ev::sprintHit, "Zu spät zurückgeschlagen",
                        e -> e.hit() && !e.sprintHit(), "Kein Sprint-Treffer (Sprint oder Balken fehlt)");
        add(deflect, "Crit Deflection");
        add(deflect.then(8, e -> e.is(S_DOWN) || e.s, "Danach kein S"), "S-Hold Deflection");
        add(rule("Im Vorwärtssprung treffen (aufsteigend)", hit)
                .req(e -> e.rising, "Nicht im Aufsteigen getroffen")
                .req(e -> e.w, "Nicht vorwärts gesprungen"), "Uppercut");
        add(rule("Sprint-Treffer während du fällst", hit)
                .req(e -> e.falling, "Nicht beim Fallen getroffen")
                .req(e -> e.sprint, "Kein Sprint"), "Falling Sprinthit", "Falling Sprinthit Deflection");
        add(rule("Am Reichweitenrand unter 90 % schlagen", hit)
                .req(e -> e.charge < 0.9f, "Balken war schon zu voll")
                .req(e -> e.dist > 2.5, "Zu nah dran"), "Pick Hit");
        add(rule("Sprint-Treffer, W halten, springen, critten", Ev::sprintHit)
                .then(25, e -> e.critHit() && e.w, "Kein Crit danach",
                        e -> e.is(W_UP), "W losgelassen"), "Sprint Crit");
        add(crit(hit, "Crit, dann Jump Reset").then(30, e -> e.is(HURT), "Kein Gegentreffer")
                .then(4, e -> e.is(JUMP), "Jump Reset verpasst"), "No Knockback Combo");
        add(rule("Am Boden ohne Sprint mit vollem Schwert treffen", hit)
                .req(Ev::sword, "Kein Schwert").req(e -> e.ground, "Nicht am Boden")
                .req(e -> !e.sprint, "Im Sprint: kein Sweep")
                .req(e -> e.charge > 0.9f, "Balken nicht voll"),
                "Sweep and Single Sweep", "Sweep Combo", "Followup Sweep", "Side Sweep", "Back Sweep", "Punish Sweep");

        add(rule("Schild halten, klicken bis er durchgeht", e -> e.hit() && e.axe())
                .req(e -> e.sinceHurt < 20 || e.use, "Ohne Schild gespielt: erst blocken"), "Autohit");
        add(rule("Zwei schnelle Axt-Klicks: Schild weg, dann Treffer", e -> e.hit() && e.axe())
                .req(e -> e.targetBlocking, "Sein Schild war nicht oben")
                .then(8, Ev::hit, "Zweiter Klick zu spät", e -> e.is(MISS), "Zweiter Klick daneben"), "Stun");
        add(rule("Hinter ihn springen und crit", hit)
                .req(e -> e.behind, "Nicht hinter ihm")
                .req(e -> e.crit, "Kein Crit"), "Backstab");
        add(rule("Hinter ihn laufen, ohne Crit treffen", hit)
                .req(e -> e.behind, "Nicht hinter ihm").req(e -> !e.crit, "Das war ein Crit"), "Swaeshie");
        add(rule("Hinter ihn springen, im Aufsteigen treffen", hit)
                .req(e -> e.behind, "Nicht hinter ihm").req(e -> e.rising, "Nicht im Aufsteigen"), "Momentum Backstab");
        add(rule("Direkt nach einem Gegentreffer ein Backstab", e -> e.is(HURT))
                .then(30, e -> e.hit() && e.behind, "Kein Backstab", e -> e.hit() && !e.behind, "Treffer von vorn"), "Sham");
        add(rule("Nach dem Treffer sofort Schild hoch", hit)
                .then(5, e -> e.use("shield"), "Schild zu spät"), "Instant Shield");

        add(rule("Axt-Treffer, Netz wählen, unter ihn setzen", e -> e.hit() && e.axe())
                .then(20, e -> e.is(SWITCH) && e.item.equals("cobweb"), "Netz nicht schnell genug gewählt")
                .then(15, e -> e.use("cobweb"), "Netz nicht gesetzt"), "Stun-Web", "Stun Web");
        add(rule("Lava setzen und wieder aufnehmen", e -> e.use("lava_bucket"))
                .then(60, e -> e.use("bucket") && !e.item.endsWith("lava_bucket"), "Lava nicht zurückgenommen"), "Lava");
        add(rule("Wasser setzen und wieder aufnehmen", e -> e.use("water_bucket"))
                .then(60, e -> e.use("bucket") && !e.item.endsWith("water_bucket"), "Wasser nicht zurückgenommen"), "Water");
        add(rule("Netz in seine Laufrichtung setzen, dann treffen", e -> e.use("cobweb"))
                .then(40, Ev::hit, "Er ist nicht ins Netz gelaufen (kein Treffer danach)"), "Predict-Web", "Hit Web and Web Drain");
        add(rule("Mit der Axt in der Hand zum Schwert, sofort klicken (oder umgekehrt)", hit)
                .req(e -> e.swapped, "Wechsel und Klick nicht gleichzeitig"),
                "Cooldown Trick", "Extra Damage Cooldown Trick", "Attribute Swap");
        add(rule("XP-Flaschen senkrecht nach unten", e -> e.use("experience_bottle"))
                .req(e -> e.pitch > 70, "Nicht steil genug nach unten"), "Mending", "First and Second Mend");
        add(rule("Trank vor die eigenen Füße", e -> e.use("splash_potion"))
                .req(e -> e.pitch > 55, "Zu flach geworfen"), "Healing Potion", "Potting");
        add(rule("Goldapfel mit Abstand essen, ohne getroffen zu werden", e -> e.is(EATEN) && e.item.contains("apple"))
                .req(e -> e.sinceHurt > 32, "Beim Essen getroffen"),
                "Mirror Gapping", "Gapping", "Eating", "Saturation and Gap Timing");

        add(rule("Axt: Schild weg, sofort Mace im Fallen", e -> e.hit() && e.axe())
                .req(e -> e.targetBlocking, "Sein Schild war nicht oben")
                .then(12, e -> e.hit("mace") && e.falling, "Mace-Slam fehlt oder zu spät",
                        e -> e.is(MISS), "Mace daneben"), "Stun Slam");
        add(rule("Im Fallen mit der Mace treffen", e -> e.hit("mace") || (e.is(MISS) && e.item.equals("mace")))
                .req(Ev::hit, "Slam daneben").req(e -> e.falling, "Nicht beim Fallen"), "Density Swap and Double Mace", "Backslam and Jump Boost");
        add(rule("Perle werfen, Windladung sofort hinterher", e -> e.use("ender_pearl"))
                .then(12, e -> e.use("wind_charge"), "Windladung zu spät oder fehlt"), "Pearl Catch", "Pearl Catch and Pearl Tricks");

        add(rule("Schlag, Obsidian, Crystal, zünden", hit)
                .then(20, e -> e.use("obsidian"), "Obsidian fehlt oder zu spät")
                .then(20, e -> e.use("end_crystal"), "Crystal fehlt oder zu spät")
                .then(12, e -> e.is(MISS) || e.hit(), "Nicht gezündet"), "Hit Crystal");
        add(rule("Anker, Glowstone, Deckung, zünden", e -> e.use("respawn_anchor"))
                .then(20, e -> e.use("glowstone"), "Glowstone fehlt")
                .then(20, e -> e.use("obsidian") || e.use("glowstone"), "Keine Deckung davor gesetzt")
                .then(30, e -> e.is(USE), "Nicht gezündet"), "Safe Anchor");
        add(rule("Schiene, TNT-Lore, Flammenpfeil", e -> e.use("rail"))
                .then(30, e -> e.use("tnt_minecart"), "TNT-Lore zu spät")
                .then(60, e -> e.use("bow"), "Kein Flammenpfeil"), "Flame Cart");
        add(rule("Bogen hoch, dann Schiene und Lore", e -> e.use("bow"))
                .then(50, e -> e.use("rail"), "Schiene zu spät")
                .then(20, e -> e.use("tnt_minecart"), "Lore zu spät"), "Instant Cart");

        add(rule("Stich mit vollem Balken", e -> e.hit("_spear") || (e.is(MISS) && e.item.endsWith("_spear")))
                .req(Ev::hit, "Daneben").req(e -> e.charge > 0.9f, "Balken nicht voll"), "Jab");
        add(rule("Rechtsklick halten und anrennen", e -> e.use("_spear"))
                .req(e -> e.w, "Du rennst nicht auf ihn zu"), "Charge Attack");
        add(rule("Springen, Jab nach vorn, Sturmangriff halten", e -> e.is(JUMP) && e.item.endsWith("_spear"))
                .then(12, e -> e.is(MISS) || e.hit(), "Kein Jab im Sprung")
                .then(20, e -> e.use("_spear"), "Kein Sturmangriff danach"), "Lunge Jump");
        add(rule("Jab, zur Mace wechseln, fallend zuschlagen", e -> (e.hit() || e.is(MISS)) && e.item.endsWith("_spear"))
                .then(40, e -> e.hit("mace") && e.falling, "Kein Mace-Treffer im Fallen"), "Spear Mace");
    }

    public static Store.Tech active;
    private static Rule current;
    private static int step = -1;
    private static long deadline;
    public static int ok, tries;
    public static String feedback = "";
    public static boolean lastOk;
    /** Zeigt im HUD, was die Mod zuletzt bemerkt hat. */
    public static String seen = "noch nichts";
    private static final Map<String, Integer> mistakes = new HashMap<>();

    public static boolean hasRule(String name) { return RULES.containsKey(name); }
    public static boolean auto() { return current != null; }
    public static String task() { return current != null ? current.task : "Selbst bewerten: Taste J = geschafft, K = daneben"; }

    public static void start(Store.Tech t) {
        active = t;
        current = RULES.get(t.name);
        ok = tries = 0;
        step = -1;
        feedback = "";
        seen = "noch nichts";
        mistakes.clear();
        detail.clear();
    }

    public static void stop() {
        active = null;
        current = null;
    }

    public static String topMistake() {
        return mistakes.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(e -> e.getKey() + " (" + e.getValue() + "x)").orElse("");
    }

    public static void manual(boolean success) {
        if (active != null) result(success, success ? "Geschafft" : "Daneben", null);
    }

    /** Ausführliche Erklärung zum letzten Versuch. */
    public static final List<String> detail = new ArrayList<>();
    public static final List<String> history = new ArrayList<>();
    private static final List<String> timings = new ArrayList<>();
    private static long stepStart;
    private static double worst;

    private static void result(boolean success, String msg, Ev e) {
        step = -1;
        int goal = Store.cfg.goal;
        // Nach einer vollen Runde beginnt mit dem nächsten Versuch eine neue.
        if (tries >= goal) {
            ok = tries = 0;
            mistakes.clear();
        }
        tries++;
        lastOk = success;
        detail.clear();
        if (success) {
            ok++;
            feedback = worst == 0 ? "RICHTIG" : "RICHTIG - " + (worst < 0.4 ? "perfektes Timing" : worst < 0.75 ? "gutes Timing" : "knapp, noch schneller");
        } else {
            feedback = "FALSCH: " + msg;
            mistakes.merge(msg, 1, Integer::sum);
        }
        if (!timings.isEmpty()) detail.add("Zeiten: " + String.join(", ", timings));
        if (e != null && (e.hit() || e.is(MISS))) detail.add("Schlag: " + e.info);
        if (!success) {
            detail.add("So besser: " + tip(msg));
            String how = steps();
            if (!how.isEmpty()) detail.add("Ablauf: " + how);
        }
        String keys = Tracker.recent(8);
        if (!keys.isEmpty()) detail.add("Deine Eingaben: " + keys);
        history.add(0, "#" + tries + " " + active.name + " | " + feedback + ". " + String.join(". ", detail));
        if (history.size() > 30) history.remove(history.size() - 1);
        if (tries >= goal) {
            Store.cfg.best.merge(active.name, ok * 100 / goal, Math::max);
            if (ok == goal && goal >= 5) Store.cfg.known.add(active.name);
            Store.save();
            feedback = "Runde fertig " + ok + "/" + goal + " - " + feedback;
        }
    }

    private static String steps() {
        List<String> out = new ArrayList<>();
        for (String s : active.steps.split(";")) {
            String[] p = s.split("=", 2);
            if (p.length == 2) out.add((out.size() + 1) + ". " + p[1]);
        }
        return String.join(" ", out);
    }

    private static String tip(String msg) {
        if (msg.startsWith("Falsche Taste")) return "Diese Taste gehört nicht zur Technik. Lass den Finger davon und drück nur, was im Ablauf steht.";
        if (msg.contains("Balken")) return "Warte, bis der Waffenbalken unter dem Fadenkreuz voll ist (Schwert ca. 0,6 s, Axt ca. 1 s).";
        if (msg.contains("Sprint")) return active.name.contains("Crit") ? "Vor dem Fallschlag W kurz loslassen, damit der Sprint endet." : "Sprint-Taste halten oder W doppelt tippen, erst dann schlagen.";
        if (msg.contains("Aufsteigen") || msg.contains("Fallen")) return "Achte auf den höchsten Punkt des Sprungs und klick erst, wenn die Sicht nach unten geht.";
        if (msg.contains("W nicht") || msg.contains("W zu spät")) return "W wie einen Tipper behandeln: im Moment des Treffers los und sofort wieder drauf.";
        if (msg.contains("S nicht")) return "Ringfinger oder Mittelfinger schon auf S vorbereiten, kurz antippen, dann W.";
        if (msg.contains("daneben")) return "Fadenkreuz auf den Oberkörper, erst ab 3 Blöcken klicken und die Maus mit ihm mitziehen.";
        if (msg.contains("vor ihm")) return "Nicht klicken, solange er nicht geschlagen hat. Am Reichweitenrand auf seinen Schlag warten.";
        if (msg.contains("gesprungen")) return "Daumen locker auf der Leertaste und erst beim roten Aufleuchten drücken, nicht dauerhaft halten.";
        if (msg.contains("Schild")) return "Schau, ob sein Schild wirklich oben ist, bevor du die Axt nimmst.";
        if (msg.contains("zu spät") || msg.contains("fehlt")) return "Lege das nächste Item auf eine Taste direkt neben deinem Finger und übe den Ablauf erst langsam.";
        return "Geh den Ablauf einmal langsam Schritt für Schritt durch und werde dann schneller.";
    }

    /** Welche Spielaktionen gehören zur Technik? Alles andere ist im strengen Modus falsch. */
    private static boolean allowed(String action) {
        String n = active.name;
        return switch (action) {
            case "key.forward", "key.left", "key.right", "key.sprint", "key.attack" -> true;
            case "key.back" -> n.startsWith("S-") || USES.contains(n) || n.equals("Sham");
            case "key.jump" -> n.matches(".*(Crit|Jump|Uppercut|Falling|Backstab|Lunge|Slam|Mace|Sham|Knockback|Deflection).*") || USES.contains(n);
            case "key.use" -> USES.contains(n);
            default -> action.startsWith("key.hotbar") && (USES.contains(n) || n.matches(".*(Stun|Swap|Cooldown|Mace|Slam).*"));
        };
    }

    private static final Set<String> USES = Set.of("Autohit", "Instant Shield", "Stun-Web", "Stun Web", "Lava", "Water", "Predict-Web",
            "Hit Web and Web Drain", "Mending", "First and Second Mend", "Healing Potion", "Potting", "Mirror Gapping", "Gapping", "Eating",
            "Saturation and Gap Timing", "Pearl Catch", "Pearl Catch and Pearl Tricks", "Hit Crystal", "Safe Anchor", "Flame Cart",
            "Instant Cart", "Charge Attack", "Lunge Jump");

    private static final Set<String> IGNORED = Set.of("key.chat", "key.playerlist", "key.command", "key.screenshot",
            "key.fullscreen", "key.togglePerspective", "key.smoothCamera");

    private static boolean wrongKey(Ev e) {
        return Store.cfg.strict && e.is(PRESS) && !e.action.isEmpty() && !e.action.startsWith("key.pvpschule")
                && !IGNORED.contains(e.action) && !allowed(e.action);
    }

    public static boolean running() { return step >= 0; }

    public static void on(Ev e) {
        if (active == null) return;
        if (e.hit()) seen = "Treffer, " + e.info;
        else if (e.is(MISS)) seen = e.info;
        else if (e.is(HURT)) seen = "Du wurdest getroffen";
        if (current == null) return;
        if (step >= 0) {
            Step s = current.steps.get(step);
            if (wrongKey(e)) {
                result(false, "Falsche Taste: " + e.key, e);
            } else if (s.ok.test(e)) {
                long used = e.tick - stepStart;
                worst = Math.max(worst, used / (double) s.ticks);
                timings.add("Schritt " + (step + 2) + " nach " + used * 50 + " ms (max " + s.ticks * 50 + ")");
                stepStart = e.tick;
                if (++step >= current.steps.size()) result(true, "", e);
                else deadline = e.tick + current.steps.get(step).ticks;
            } else if (s.bad != null && s.bad.test(e)) {
                timings.add("Fehler nach " + (e.tick - stepStart) * 50 + " ms");
                result(false, s.badMsg, e);
            }
            return;
        }
        if (!current.trigger.test(e)) return;
        timings.clear();
        worst = 0;
        for (Req r : current.req) {
            if (!r.ok.test(e)) {
                result(false, r.fail, e);
                return;
            }
        }
        String bad = Tracker.recentKey(8, Drills::wrongKey);
        if (bad != null) result(false, "Falsche Taste: " + bad, e);
        else if (current.steps.isEmpty()) result(true, "", e);
        else {
            step = 0;
            stepStart = e.tick;
            deadline = e.tick + current.steps.get(0).ticks;
            // Schon beim Auslöser erfüllt (z. B. Sprung kurz vor dem Treffer).
            if (e.is(HURT) && current.steps.size() == 1 && current.steps.get(0).ok.test(e)) result(true, "", e);
        }
    }

    public static void tick() {
        if (active != null && current != null && step >= 0 && Tracker.now() > deadline) {
            Step s = current.steps.get(step);
            timings.add("nach " + s.ticks * 50 + " ms kam nichts Passendes");
            result(false, s.miss, null);
        }
    }
}
