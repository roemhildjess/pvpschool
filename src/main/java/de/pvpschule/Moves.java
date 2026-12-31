package de.pvpschule;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;

/** Erkennt, was der Gegner gegen dich eingesetzt hat, und liefert nur dafür die Konter. */
public final class Moves {
    /** what = seine Aktion, how = dein Konter, evidence = was im Kampf passiert ist. */
    public record Move(String what, String how, String evidence, List<String> techniques) {}

    private static final class Count {
        int times, tenths;
        long last = -999;
    }

    private static final Map<String, Count> found = new LinkedHashMap<>();
    private static double x, y, z, vy, speed, away, lastDist;
    private static long myHit = -999, hisHit = -999, hisCrit = -999, crystalNear = -999, cartNear = -999,
            shieldHit = -999, myCrystal = -999, myLava = -999, fleeCheck = -999;
    private static int streak, blockTicks, runTicks;
    private static String last = "";
    private static long lastAt = -999;
    private static boolean has, critOpen;

    static void reset() {
        found.clear();
        has = false;
        critOpen = false;
        myHit = hisHit = hisCrit = crystalNear = cartNear = shieldHit = myCrystal = myLava = fleeCheck = lastAt = -999;
        streak = blockTicks = runTicks = 0;
        last = "";
    }

    /** Zustände werden höchstens alle 5 Sekunden neu gezählt, Treffer immer. */
    private static void state(String what) {
        Count c = found.computeIfAbsent(what, k -> new Count());
        long t = Tracker.now();
        if (t - c.last > 100) c.times++;
        c.last = t;
    }

    private static void attack(String what) {
        Count c = found.computeIfAbsent(what, k -> new Count());
        c.times++;
        c.last = lastAt = Tracker.now();
        last = what;
    }

    static void damage(int tenths) {
        if (Tracker.now() - lastAt <= 4 && found.containsKey(last)) found.get(last).tenths += tenths;
    }

    static void on(Ev e) {
        if (e.hit()) {
            myHit = e.tick;
            streak = 0;
        }
        if (e.placed("end_crystal")) myCrystal = e.tick;
        if (e.placed("lava")) myLava = e.tick;
        if (e.is(Ev.T.HURT)) classify(e);
    }

    private static void classify(Ev e) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity o = Tracker.opponent();
        if (o == null || mc.player == null) return;
        long t = e.tick;
        String weapon = Tracker.id(o.getMainHandItem());
        var look = mc.player.getLookAngle();
        double dx = o.getX() - mc.player.getX(), dz = o.getZ() - mc.player.getZ();
        boolean behind = (look.x * dx + look.z * dz) / Math.max(0.001, Math.sqrt(dx * dx + dz * dz)) < -0.2;
        boolean falling = e.oppHeight > 0.15 && vy < -0.05, rising = e.oppHeight > 0.15 && vy > 0.05;
        boolean axe = weapon.endsWith("_axe") && !weapon.endsWith("pickaxe");
        streak++;

        if (t - crystalNear <= 6) attack("Hit Crystal");
        else if (t - cartNear <= 6) attack("Flame Cart");
        else if (weapon.equals("respawn_anchor") || weapon.equals("glowstone")) attack("Anchor");
        else if (weapon.equals("mace")) attack(o.isFallFlying() ? "Elytra Dive" : behind ? "Backslam" : t - shieldHit <= 20 ? "Stun Slam" : "Wind Charge Sprung");
        else if (weapon.endsWith("_spear")) attack(speed > 0.3 ? "Charge Attack" : "Jab");
        else if (e.oppDist > 6) attack("Bow Druck");
        else if (axe && mc.player.isBlocking()) {
            shieldHit = t;
            attack("Axe auf mein Schild");
        } else if (axe && t - shieldHit <= 10) attack("Stun mit Doppelklick");
        else if (behind) attack(falling ? "Backstab" : rising ? "Momentum Backstab" : "Swaeshie");
        else if (falling) {
            attack(t - hisCrit <= 25 ? "Double Crits" : "Standard Crits");
            hisCrit = t;
            lastDist = e.oppDist;
            critOpen = true;
        } else if (rising) attack("Uppercuts");
        else if (o.isSprinting() && t - myHit <= 10) attack("Hit Select");
        else if (streak >= 3) attack("Sprint Hit Combo");
        hisHit = t;
    }

    static void tick(Minecraft mc, LivingEntity o) {
        long t = Tracker.now();
        double nx = o.getX(), ny = o.getY(), nz = o.getZ(), d = mc.player.distanceTo(o);
        if (has) {
            vy = ny - y;
            speed = Math.sqrt((nx - x) * (nx - x) + (nz - z) * (nz - z));
        }
        // Nach seinem Crit sofort auf Abstand gegangen: S-Crit.
        if (critOpen && t - hisCrit >= 8) {
            critOpen = false;
            if (d - lastDist > 0.6) state("S-Crits");
        }
        x = nx;
        y = ny;
        z = nz;
        has = true;

        String main = Tracker.id(o.getMainHandItem());
        if (o.isUsingItem() && Tracker.id(o.getUseItem()).contains("apple")) state("Er isst Golden Apple");
        if (o.swinging && main.equals("splash_potion")) state("Er wirft Tränke");
        if (o.swinging && main.equals("experience_bottle")) state("Mending");
        if (o.swinging && main.equals("ender_pearl")) {
            state(d > 6 ? "Pearl Flucht" : "Pearl Catch");
        }
        if (o.isUsingItem() && (main.equals("bow") || main.equals("crossbow"))) state("Bow Spam");
        if (o.isInWater()) state("Er ist im Wasser");
        if (o.isBlocking()) {
            if (++blockTicks == 60) {
                state("Defensives Warten");
                blockTicks = 0;
            }
        } else blockTicks = 0;
        if (t % 20 == 0) {
            if (fleeCheck > 0 && d - away > 3 && d > 7) state("Er läuft weg");
            away = d;
            fleeCheck = t;
        }

        var feet = mc.level.getBlockState(mc.player.blockPosition()).getBlock();
        String block = BuiltInRegistries.BLOCK.getKey(feet).getPath();
        if (block.equals("cobweb")) state(t - shieldHit <= 30 ? "Stun Web" : "Cobwebs unter mir");
        if (block.equals("lava") && t - myLava > 100) state("Lava");

        for (Entity en : mc.level.entitiesForRendering()) {
            if (mc.player.distanceTo(en) > 6) continue;
            String type = BuiltInRegistries.ENTITY_TYPE.getKey(en.getType()).getPath();
            if (type.equals("end_crystal") && t - myCrystal > 40) crystalNear = t;
            if (type.equals("tnt_minecart")) cartNear = t;
        }
    }

    private static List<String> drills(String what) {
        return switch (what) {
            case "Standard Crits" -> List.of("Crit Deflection", "S-Hold Deflection", "Jump Reset");
            case "Double Crits" -> List.of("Standard-Crit", "Falling Sprinthit");
            case "Sprint Hit Combo" -> List.of("Jump Reset", "Escaping Combos");
            case "Hit Select" -> List.of("Punish Sweep", "Hit Dodging");
            case "S-Crits" -> List.of("Double Crit", "Repositioning");
            case "Uppercuts" -> List.of("Hit Dodging", "Strafing and Movement");
            case "Backstab", "Swaeshie", "Momentum Backstab" -> List.of("Autohit", "Aim: Flick");
            case "Axe auf mein Schild", "Stun mit Doppelklick" -> List.of("Stun", "Shield Dancing");
            case "Defensives Warten" -> List.of("Baits");
            case "Stun Web", "Cobwebs unter mir" -> List.of("Water");
            case "Lava" -> List.of("Water");
            case "Hit Crystal", "Anchor" -> List.of("Safe Anchor", "Jump Reset");
            case "Flame Cart" -> List.of("Cart Defense");
            case "Stun Slam", "Elytra Dive", "Wind Charge Sprung", "Backslam" -> List.of("Pearl Catch and Pearl Tricks", "Aim: Jump Crit");
            case "Jab", "Charge Attack" -> List.of("Strafing and Movement", "Aim: Tracking");
            case "Er wirft Tränke", "Er isst Golden Apple" -> List.of("Mirror Gapping", "W-Tap");
            case "Pearl Flucht", "Er läuft weg" -> List.of("Uppercut", "Pearl Catch and Pearl Tricks");
            case "Mending" -> List.of("Agro Mending");
            case "Bow Druck", "Bow Spam" -> List.of("Dodging Arrows");
            default -> List.of();
        };
    }

    static String counter(String what, String mode) {
        List<List<String>> lists = new ArrayList<>();
        if (Store.data.counters.containsKey(mode)) lists.add(Store.data.counters.get(mode));
        lists.addAll(Store.data.counters.values());
        for (List<String> list : lists) {
            for (String line : list) {
                if (line.startsWith(what + "=")) return line.substring(what.length() + 1);
            }
        }
        return switch (what) {
            case "Hit Crystal" -> "Vor der Explosion springen oder Schild";
            case "Bow Spam", "Bow Druck" -> "Große Zickzacks, Schild Richtung Pfeil";
            default -> "Ruhig bleiben, Abstand schaffen und neu ansetzen";
        };
    }

    /** Nur Übungen, die zum Modus passen; bleibt nichts übrig, nach Situation auswählen. */
    private static List<String> fitting(String what, String mode) {
        List<String> out = new ArrayList<>(drills(what).stream().filter(n -> Recommend.allowed(n, mode)).toList());
        if (out.isEmpty()) out.addAll(Recommend.pick(mode, 2, "combo_escape", "still"));
        return out;
    }

    /** Sortiert nach dem, was dich am meisten gekostet hat. */
    static List<Move> report(String mode) {
        List<Map.Entry<String, Count>> list = new ArrayList<>(found.entrySet());
        list.sort((a, b) -> b.getValue().tenths != a.getValue().tenths
                ? b.getValue().tenths - a.getValue().tenths : b.getValue().times - a.getValue().times);
        List<Move> out = new ArrayList<>();
        for (var entry : list) {
            Count c = entry.getValue();
            String evidence = c.times + "x erkannt" + (c.tenths > 0 ? String.format(", hat dich %.1f Herzen gekostet", c.tenths / 20.0) : "");
            out.add(new Move(entry.getKey(), counter(entry.getKey(), mode), evidence, fitting(entry.getKey(), mode)));
        }
        return out;
    }
}
