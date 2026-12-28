package de.pvpschule;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.Predicate;

/** Liest jede Taste, jede Maustaste, den eigenen Spieler und den Gegner. Sendet nichts an den Server. */
public final class Tracker {
    private record Input(long ms, Ev ev) {}

    private static final List<Integer> KEYS = new ArrayList<>();
    static {
        int[][] ranges = {{32, 32}, {39, 39}, {44, 57}, {59, 59}, {61, 61}, {65, 93}, {96, 96}, {161, 162},
                {256, 269}, {280, 284}, {290, 314}, {320, 336}, {340, 348}};
        for (int[] r : ranges) for (int k = r[0]; k <= r[1]; k++) KEYS.add(k);
    }
    private static final Set<String> held = new HashSet<>();
    private static final Deque<Input> log = new ArrayDeque<>();
    private static boolean resync = true, eating;
    private static long lastHit = -9999, lastHurt = -9999, lastJump = -9999;
    private static int slot = -1, hurtTime;
    private static String eatItem = "";
    private static float lastCharge = 1;
    private static boolean lastSprint;
    private static LivingEntity opponent;
    private static boolean opponentSwinging;

    public static long now() { return System.currentTimeMillis() / 50; }

    static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    private static Ev base(Minecraft mc, Ev.T type) {
        LocalPlayer p = mc.player;
        Ev e = new Ev();
        e.type = type;
        e.tick = now();
        e.item = id(p.getMainHandItem());
        e.offhand = id(p.getOffhandItem());
        e.sprint = p.isSprinting();
        e.ground = p.onGround();
        e.falling = !e.ground && p.getDeltaMovement().y < -0.01;
        e.rising = !e.ground && p.getDeltaMovement().y > 0.01;
        e.w = mc.options.keyUp.isDown();
        e.s = mc.options.keyDown.isDown();
        e.use = mc.options.keyUse.isDown();
        e.pitch = p.getXRot();
        e.health = p.getHealth();
        e.sinceHit = e.tick - lastHit;
        e.sinceHurt = e.tick - lastHurt;
        e.sinceJump = e.tick - lastJump;
        return e;
    }

    private static void emit(Ev e) {
        Drills.on(e);
        Analyzer.on(e);
    }

    public static void poll(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gui.screen() != null) {
            resync = true;
            return;
        }
        findOpponent(mc);

        long window = mc.getWindow().handle();
        for (int code : KEYS) {
            check(mc, InputConstants.Type.KEYSYM.getOrCreate(code), GLFW.glfwGetKey(window, code) == GLFW.GLFW_PRESS);
        }
        for (int button = 0; button < 8; button++) {
            check(mc, InputConstants.Type.MOUSE.getOrCreate(button), GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS);
        }
        // Nach einem Menü gelten gehaltene Tasten nicht als neu gedrückt.
        resync = false;

        int now = p.getInventory().getSelectedSlot();
        if (slot != -1 && now != slot) emit(base(mc, Ev.T.SWITCH));
        slot = now;

        if (p.hurtTime > hurtTime && opponent != null && p.distanceTo(opponent) < 8) {
            Ev e = base(mc, Ev.T.HURT);
            e.player = opponent instanceof Player;
            emit(e);
            lastHurt = e.tick;
        }
        hurtTime = p.hurtTime;

        boolean using = p.isUsingItem();
        if (using) {
            String item = id(p.getUseItem());
            if (item.contains("apple") || item.equals("potion")) {
                eatItem = item;
                eating = true;
            }
        } else if (eating) {
            eating = false;
            Ev e = base(mc, Ev.T.EATEN);
            e.item = eatItem;
            emit(e);
        }
        // Stand vor dem nächsten Klick: danach ist der Waffenbalken schon leer.
        lastCharge = p.getAttackStrengthScale(0.5f);
        lastSprint = p.isSprinting();
    }

    private static void check(Minecraft mc, InputConstants.Key key, boolean down) {
        String id = key.getType() + ":" + key.getValue();
        if (down == held.contains(id)) return;
        if (down) held.add(id);
        else held.remove(id);
        if (resync) return;

        List<String> actions = new ArrayList<>();
        for (KeyMapping m : mc.options.keyMappings) {
            if (KeyMappingHelper.getBoundKeyOf(m).equals(key)) actions.add(m.getName());
        }
        if (down) {
            Ev press = base(mc, Ev.T.PRESS);
            press.key = key.getDisplayName().getString();
            press.action = actions.isEmpty() ? "" : actions.get(0);
            log.addLast(new Input(System.currentTimeMillis(), press));
            while (log.size() > 40) log.removeFirst();
            emit(press);
        }
        for (String a : actions) {
            switch (a) {
                case "key.attack" -> { if (down) attack(mc); }
                case "key.use" -> {
                    if (down) {
                        Ev e = base(mc, Ev.T.USE);
                        if ((e.sword() || e.axe()) && e.offhand.equals("shield")) e.item = "shield";
                        emit(e);
                    }
                }
                case "key.forward" -> emit(base(mc, down ? Ev.T.W_DOWN : Ev.T.W_UP));
                case "key.back" -> emit(base(mc, down ? Ev.T.S_DOWN : Ev.T.S_UP));
                case "key.jump" -> {
                    if (down) {
                        emit(base(mc, Ev.T.JUMP));
                        lastJump = now();
                    }
                }
                default -> { }
            }
        }
    }

    /** Gegner: was im Fadenkreuz ist, sonst das Wesen in der Nähe, das deiner Blickrichtung am nächsten ist. */
    private static void findOpponent(Minecraft mc) {
        LivingEntity best = null;
        if (mc.hitResult instanceof EntityHitResult hr && hr.getEntity() instanceof LivingEntity l) best = l;
        if (best == null) {
            double bestScore = 999;
            for (Entity en : mc.level.entitiesForRendering()) {
                if (en == mc.player || !(en instanceof LivingEntity l) || !l.isAlive()) continue;
                double d = mc.player.distanceTo(l);
                if (d > 8) continue;
                // Spieler gehen vor Mobs.
                double score = angle(mc, l) + d * 4 + (l instanceof Player ? 0 : 60);
                if (score < bestScore) {
                    bestScore = score;
                    best = l;
                }
            }
        }
        if (best != opponent) opponentSwinging = false;
        opponent = best;
        if (opponent != null) {
            if (opponent.swinging && !opponentSwinging) emit(base(mc, Ev.T.OPP_SWING));
            opponentSwinging = opponent.swinging;
        }
    }

    private static double angle(Minecraft mc, LivingEntity t) {
        Vec3 look = mc.player.getLookAngle();
        Vec3 to = t.getBoundingBox().getCenter().subtract(mc.player.getEyePosition()).normalize();
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, look.dot(to)))));
    }

    private static void attack(Minecraft mc) {
        LocalPlayer p = mc.player;
        LivingEntity t = opponent;
        boolean spear = id(p.getMainHandItem()).endsWith("_spear");
        boolean inCrosshair = mc.hitResult instanceof EntityHitResult hr && hr.getEntity() == t;
        boolean hit = t != null && (inCrosshair || spear && p.distanceTo(t) <= 4.5 && angle(mc, t) < 8);
        Ev e = base(mc, hit ? Ev.T.HIT : Ev.T.MISS);
        e.charge = lastCharge;
        e.sprint = lastSprint;
        e.swapped = slot != -1 && slot != p.getInventory().getSelectedSlot();
        e.crit = p.fallDistance > 0 && !e.ground && !e.sprint && e.charge > 0.9f && !p.isInWater() && !p.onClimbable();
        if (t != null) {
            e.dist = p.distanceTo(t);
            e.targetBlocking = t.isBlocking();
            e.player = t instanceof Player;
            Vec3 look = t.getLookAngle();
            double dx = p.getX() - t.getX(), dz = p.getZ() - t.getZ();
            e.behind = (look.x * dx + look.z * dz) / Math.max(0.001, Math.sqrt(dx * dx + dz * dz)) < -0.2;
        }
        String state = Math.round(e.charge * 100) + " % Balken, " + (e.sprint ? "Sprint" : "kein Sprint")
                + (e.falling ? ", fallend" : e.rising ? ", steigend" : ", am Boden");
        if (hit) {
            e.info = String.format("%.1f Blöcke, ", e.dist) + state + (e.crit ? ", Crit" : "") + (e.targetBlocking ? ", in sein Schild" : "");
        } else if (t == null) {
            e.info = "Daneben: kein Gegner in der Nähe";
        } else {
            e.info = e.dist > 3.2 ? String.format("Daneben: Gegner %.1f Blöcke weg, Reichweite ist 3", e.dist)
                    : String.format("Daneben: Fadenkreuz %.0f Grad neben ihm", angle(mc, t));
        }
        emit(e);
        if (hit) lastHit = e.tick;
    }

    public static String opponentLine(Minecraft mc) {
        if (opponent == null || mc.player == null) return "Gegner: keiner in 8 Blöcken";
        return "Gegner: " + opponent.getName().getString() + String.format(", %.1f Blöcke", mc.player.distanceTo(opponent))
                + (opponent.isBlocking() ? ", SCHILD" : "") + (opponent.onGround() ? "" : ", in der Luft");
    }

    /** Die letzten Tastendrücke mit Abstand zum jeweils vorigen. */
    public static String recent(int count) {
        StringBuilder out = new StringBuilder();
        long previous = 0, time = System.currentTimeMillis();
        List<Input> list = new ArrayList<>(log);
        for (Input in : list.subList(Math.max(0, list.size() - count), list.size())) {
            if (time - in.ms > 3000) continue;
            if (out.length() > 0) out.append(" > ");
            if (previous > 0) out.append('+').append(in.ms - previous).append("ms ");
            out.append(in.ev.key);
            previous = in.ms;
        }
        return out.toString();
    }

    /** Name der ersten passenden Taste aus den letzten Ticks, sonst null. */
    public static String recentKey(int ticks, Predicate<Ev> match) {
        for (Input in : log) {
            if (now() - in.ev.tick <= ticks && match.test(in.ev)) return in.ev.key;
        }
        return null;
    }
}
