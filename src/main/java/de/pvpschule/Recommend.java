package de.pvpschule;

import java.util.*;

/** Ordnet jede Technik der Website Spielsituationen zu und wählt passend zum Modus aus. */
public final class Recommend {
    /** Situation -> Techniken, die dann helfen. Reihenfolge = Wichtigkeit. */
    private static final Map<String, String> TAGS = new LinkedHashMap<>();

    static {
        tag("range", "Repositioning;Uppercut;Spacing and Running;S-Tap;Niiners Hook;Positioning;Jab;Game Rules");
        tag("timing", "W-Tap;Standard-Crit;Pick Hit;Hit Types;Attribute Swap;Cooldown Trick;Extra Damage Cooldown Trick");
        tag("sprint", "W-Tap;S-Tap;Pausing W-Tap;Sprint Desync;Sprint Crit;Game Rules;Hit Types");
        tag("crit", "Standard-Crit;Punish Crit;Double Crit;Sprint Crit;Crit Chain and Combo;Backstab;Falling Sprinthit");
        tag("combo_build", "W-Tap;S-Tap;Pausing W-Tap;Pick Hit;Sweep Combo;Followup Sweep;Sweep and Single Sweep;Uppercut;Crit Chain and Combo;Stun;Knockback Rules;Terms");
        tag("combo_escape", "Jump Reset;Escaping Combos;Crouch Dodge;Stun-Hit Prediction;Backaway Sweep;Pearl Escape and Disengaging;Momentum Break;Playing against Ping;Knockback Rules");
        tag("took_crit", "Crit Deflection;S-Hold Deflection;Double Crit;Falling Sprinthit;Falling Sprinthit Deflection;Punish Crit Reaction;Back Sweep;No Knockback Combo");
        tag("jumpreset", "Jump Reset;No Knockback Crit;No Knockback Combo;S-Crit;Knockback Rules");
        tag("late", "Hit Select;Punish Crit Reaction;Predictions;Aim: Reaktions-Flick;Playing against Ping");
        tag("firsthit", "Uppercut;Hit Dodging;Baits;Fake Out Baiting;Baiting;Side Sweep;Punish Sweep;Matchups");
        tag("strafe", "Strafing and Movement;Sweep Combo;Side Sweep;Niiners Hook;Smart Chasing and Speed Strafing;Swaeshie");
        tag("still", "Strafing and Movement;Repositioning;Shield Dancing;Dodging Arrows;Skills");
        tag("opp_eats", "Uppercut;W-Tap;Healing and Game Sense;Bow and Crossbow;Bow Combo and Bow Boost;Mirror Gapping;No Knockback Swap;Pressure and Pearl Chase");
        tag("ate_hit", "Eating;Gapping;Saturation and Gap Timing;Healing and Game Sense;Mirror Gapping");
        tag("noheal", "Gapping;Healing Potion;Eating;Saturation and Gap Timing;Healing and Game Sense;Escaping Combos");
        tag("shield_hit", "Stun;Shield Breaking;Cooldown Trick;Shielding in 1.21;Extra Damage Cooldown Trick;Shield Draining;Crossbow, Bow and Reload Bait;Offhand Crossbow");
        tag("shield_follow", "Stun;Backstab;Momentum Backstab;Swaeshie;Stun-Web;Stun Slam;Offhand Crossbow");
        tag("shield_use", "Instant Shield;Autohit;Shield Dancing;Shield Use;Shield Tricks;Shield Dance;Shield Rules;Shielding in 1.21;Momentum Break");
        tag("behind", "Autohit;Momentum Backstab;Shield Dancing;Sham;Aim: Flick");
        tag("web", "Stun-Web;Predict-Web;Hit Web and Web Drain;Head Web;Blocks and Water");
        tag("lava", "Lava;Draining;Head Web;Extra Damage Cooldown Trick");
        tag("water", "Water;Draining;Blocks and Water;Counter Playstyles");
        tag("pearl", "Pearl Catch;Pearl Escape and Disengaging;Pressure and Pearl Chase;Axe Bait and Pearl Drag;Pearl Catch and Pearl Tricks;Shield and Pearl Catch;Fake Pearl;Ledge Dash");
        tag("mend", "Mending;First and Second Mend;Agro Mending");
        tag("pot", "Healing Potion;Potting;Fast Refill;Refilling and Buffing;Healing and Game Sense");
        tag("totem", "Totem Use;Totems and Phases;Essential Tips");
        tag("bow", "Bow and Crossbow;Bow Combo and Bow Boost;Crossbow, Bow and Reload Bait;Offhand Crossbow;Dodging Arrows");
        tag("mace_miss", "Backslam and Jump Boost;Density Swap and Double Mace;Elytra Attacks;Aim: Jump Crit");
        tag("mace_block", "Stun Slam;Attribute Swap;Shield Draining;Elytra Attacks");
        tag("mace_move", "Pearl Catch;Pearl Catch and Pearl Tricks;Elytra Swap;Elytra Attacks;Force Grapple and Wind Burst Counter;Potting;Which Mace and Playstyle;Shield Rules");
        tag("crystal", "Hit Crystal;Chaining;No Damage Tick and Fire Tick;Ledge Dash;Shield and Pearl Catch;Fake Pearl;Essential Tips");
        tag("anchor", "Safe Anchor;Chaining;Essential Tips");
        tag("cart", "Flame Cart;Instant Cart;Cart Defense");
        tag("spear", "Jab;Charge Attack;Lunge Jump;Spear Mace;Aim: Präzision;Aim: Tracking");
        tag("pressure", "Followup Sweep;No Knockback Swap;Pressure and Pearl Chase;Smart Chasing and Speed Strafing;Sham;Ching Woks Salad Tosser;Head Web");
        tag("lost", "Matchups;Playstyle;Playstyles;Counter Playstyles;Kit and Playstyle;Mindset and Practice;Which Mace and Playstyle;Totems and Phases");
        tag("basics", "Kit and Damage;Kit and Rules;Kit;Kit and Mechanics;Kit and Melee;Kits;Kit and Playstyle;Aim Settings;Terms;Skills");
    }

    private static void tag(String key, String names) { TAGS.put(key, names); }

    /** Techniken, die in jedem Nahkampf zählen. */
    private static final Set<String> CORE = Set.of("W-Tap", "S-Tap", "Standard-Crit", "Jump Reset", "Hit Select",
            "Strafing and Movement", "Repositioning", "Escaping Combos", "Pausing W-Tap");

    private static Set<String> groups(String mode) {
        return switch (mode) {
            case "Sword" -> Set.of("Sword", "Sword Sweeps", "Basics");
            case "Axe" -> Set.of("Axe", "Basics");
            case "UHC" -> Set.of("UHC", "Basics");
            case "Neth Pot" -> Set.of("Neth Pot", "Basics");
            default -> Set.of(mode, "Basics");
        };
    }

    /** Techniken aus anderen Website-Kapiteln, die das Kit dieses Modus auch erlaubt. */
    private static Set<String> extra(String mode) {
        return switch (mode) {
            case "Axe" -> Set.of("Crit Deflection", "Falling Sprinthit", "Punish Crit", "Hit Dodging", "Baits", "Uppercut");
            case "UHC" -> Set.of("Stun", "Autohit", "Instant Shield", "Shield Dancing", "Offhand Crossbow", "Predict-Web", "Gapping", "Eating", "Dodging Arrows");
            case "SMP" -> Set.of("Stun", "Instant Shield", "Pearl Catch", "Gapping", "Eating", "Uppercut", "Mending");
            case "DSMP" -> Set.of("Stun-Web", "Cooldown Trick", "Pearl Catch", "Water", "Lava", "Stun", "Predict-Web", "Gapping", "Eating", "Pearl Escape and Disengaging", "Totem Use", "Mending", "Instant Shield", "Crit Deflection", "S-Hold Deflection", "Punish Crit", "Punish Crit Reaction", "Double Crit", "Falling Sprinthit", "Falling Sprinthit Deflection", "No Knockback Crit", "No Knockback Combo", "S-Crit", "Sprint Crit", "Crit Chain and Combo", "Sprint Desync", "Pick Hit", "Uppercut", "Hit Dodging", "Baits", "Baiting", "Fake Out Baiting", "Crouch Dodge", "Stun-Hit Prediction", "Predictions", "Playing against Ping", "Positioning", "Healing and Game Sense", "Shield Use", "Shield Tricks", "Shield Breaking", "Shield Dance", "Shield Dancing", "Autohit", "Attribute Swap", "Extra Damage Cooldown Trick", "Head Web", "Draining", "Offhand Crossbow", "Crossbow, Bow and Reload Bait", "Bow and Crossbow", "Dodging Arrows", "Pearl Catch and Pearl Tricks", "Pressure and Pearl Chase", "Axe Bait and Pearl Drag", "No Knockback Swap", "First and Second Mend", "Agro Mending", "Saturation and Gap Timing", "Totems and Phases");
            case "Pot" -> Set.of("Potting", "Eating", "Uppercut", "S-Crit", "Dodging Arrows", "Crit Deflection", "Baits", "S-Hold Deflection", "Punish Crit", "Punish Crit Reaction", "Double Crit", "Falling Sprinthit", "Falling Sprinthit Deflection", "No Knockback Crit", "No Knockback Combo", "Sprint Crit", "Crit Chain and Combo", "Sprint Desync", "Pick Hit", "Hit Dodging", "Baiting", "Fake Out Baiting", "Crouch Dodge", "Stun-Hit Prediction", "Predictions", "Playing against Ping", "Positioning", "Healing and Game Sense", "Healing Potion", "Refilling and Buffing", "Bow Combo and Bow Boost", "Fast Refill");
            case "Neth Pot" -> Set.of("Healing Potion", "Gapping", "Eating", "Crit Chain and Combo", "Sprint Desync", "Uppercut", "Backstab", "Crit Deflection", "S-Hold Deflection", "Punish Crit", "Punish Crit Reaction", "Double Crit", "Falling Sprinthit", "Falling Sprinthit Deflection", "No Knockback Crit", "No Knockback Combo", "S-Crit", "Sprint Crit", "Pick Hit", "Hit Dodging", "Baits", "Baiting", "Fake Out Baiting", "Crouch Dodge", "Stun-Hit Prediction", "Predictions", "Playing against Ping", "Positioning", "Healing and Game Sense", "Refilling and Buffing", "Potting", "Totem Use", "Totems and Phases", "No Knockback Swap", "Pearl Escape and Disengaging");
            case "Mace" -> Set.of("Stun", "Gapping", "Eating", "Instant Shield", "Totem Use");
            case "Crystal" -> Set.of("Pearl Catch", "Totem Use", "Gapping", "Eating", "Pearl Escape and Disengaging", "Totems and Phases");
            case "Cart" -> Set.of("Instant Shield", "Shield Use", "Bow and Crossbow", "Dodging Arrows", "Gapping", "Eating", "Water");
            case "Spear" -> Set.of("Uppercut", "Gapping", "Eating", "Instant Shield", "Pearl Catch", "Baits", "Hit Dodging", "Spacing and Running");
            default -> Set.of();
        };
    }

    public static boolean allowed(String name, String mode) {
        if (name.startsWith("Aim: ")) return true;
        for (Store.Tech t : Store.data.tech) {
            if (t.name.equals(name)) return groups(mode).contains(t.mode) || CORE.contains(name) || extra(mode).contains(name);
        }
        return false;
    }

    /** Alle Techniken, die in diesem Modus drankommen können. */
    private static final Map<String, List<String>> CACHE = new HashMap<>();

    public static List<String> all(String mode) {
        List<String> cached = CACHE.get(mode);
        if (cached != null) return cached;
        List<String> out = new ArrayList<>();
        for (Store.Tech t : Store.data.tech) if (allowed(t.name, mode) && !out.contains(t.name)) out.add(t.name);
        CACHE.put(mode, List.copyOf(out));
        return CACHE.get(mode);
    }

    /**
     * Bis zu count Techniken für eine Situation: die zwei wichtigsten fest, die übrigen Plätze
     * wandern mit jedem Kampf weiter, Ungeübtes zuerst. So kommt nach und nach alles dran.
     */
    public static List<String> pick(String mode, int count, String... tags) {
        List<String> pool = new ArrayList<>();
        for (String key : tags) {
            for (String name : TAGS.getOrDefault(key, "").split(";")) {
                if (!pool.contains(name) && allowed(name, mode)) pool.add(name);
            }
        }
        if (pool.size() <= count) return pool;
        int fixed = Math.min(2, count);
        List<String> out = new ArrayList<>(pool.subList(0, fixed));
        List<String> rest = new ArrayList<>(pool.subList(fixed, pool.size()));
        Collections.rotate(rest, -((Stats.fights().size() * Math.max(1, count - fixed)) % rest.size()));
        rest.sort(Comparator.comparingInt(Recommend::learned));
        out.addAll(rest.subList(0, count - fixed));
        return out;
    }

    private static int learned(String name) {
        if (Store.cfg.known.contains(name)) return 2;
        return Store.cfg.best.containsKey(name) ? 1 : 0;
    }
}
