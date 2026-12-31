package de.pvpschule;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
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
    private static int opponentHurt;
    /** Blickrichtung und Gegnerposition der letzten Sekunde, um Aim-Fehler einzuordnen. */
    private record Sample(long ms, Vec3 look, LivingEntity target, double x, double z) {}
    private static final Deque<Sample> samples = new ArrayDeque<>();
    private static long lastWUp = -9999;

    /** Geklickt, aber noch nicht bestätigt, dass wirklich etwas platziert wurde. */
    private static final class Pending {
        String what;
        BlockPos a, b;
        long until;
        Set<Integer> known = new HashSet<>();
    }
    private static Pending pending;

    /** Das aktuell verfolgte Wesen, kann null sein. */
    static LivingEntity opponent() { return opponent; }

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
        e.strafe = mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
        e.sinceWUp = e.tick - lastWUp;
        e.pitch = p.getXRot();
        e.health = p.getHealth();
        e.sinceHit = e.tick - lastHit;
        e.sinceHurt = e.tick - lastHurt;
        e.sinceJump = e.tick - lastJump;
        if (opponent != null) {
            e.oppHeight = height(mc, opponent);
            e.oppAir = e.oppHeight > 0.15;
            e.oppBlocking = opponent.isBlocking();
            e.oppDist = p.distanceTo(opponent);
        }
        return e;
    }

    private static void emit(Ev e) {
        Drills.on(e);
        Analyzer.on(e);
    }

    public static void poll(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            // Welt verlassen: nichts in die nächste Welt mitnehmen.
            opponent = null;
            pending = null;
            eating = false;
            slot = -1;
            hurtTime = 0;
            samples.clear();
            log.clear();
        }
        if (p == null || mc.level == null || mc.gui.screen() != null) {
            resync = true;
            return;
        }
        findOpponent(mc);

        long ms = System.currentTimeMillis();
        if (samples.isEmpty() || ms - samples.peekLast().ms >= 30) {
            samples.addLast(new Sample(ms, p.getLookAngle(), opponent,
                    opponent == null ? 0 : opponent.getX(), opponent == null ? 0 : opponent.getZ()));
            while (!samples.isEmpty() && ms - samples.peekFirst().ms > 800) samples.removeFirst();
        }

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
            var look = p.getLookAngle();
            double ox = opponent.getX() - p.getX(), oz = opponent.getZ() - p.getZ();
            e.behind = (look.x * ox + look.z * oz) / Math.max(0.001, Math.sqrt(ox * ox + oz * oz)) < -0.2;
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
        confirmPlaced(mc);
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
            // Tasten sind oft doppelt belegt (F3-Kombinationen): die Spielaktion zählt.
            press.action = actions.stream().filter(a -> !a.startsWith("key.debug")).findFirst().orElse("");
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
                        watch(mc, e.item);
                    }
                }
                case "key.forward" -> {
                    emit(base(mc, down ? Ev.T.W_DOWN : Ev.T.W_UP));
                    if (!down) lastWUp = now();
                }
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

    /** Selbst gemessen: Die Boden-Meldung anderer Wesen kommt auf dem Client ungenau an. */
    static double height(Minecraft mc, LivingEntity t) {
        // Im Wasser oder an der Leiter ist er nicht "in der Luft".
        if (t.isInWater() || t.onClimbable()) return 0;
        double h = 0;
        while (h < 4 && mc.level.noCollision(t, t.getBoundingBox().move(0, -(h + 0.1), 0))) h += 0.1;
        return h;
    }

    /** Höhe des aktuellen Gegners, ohne Gegner -1. */
    public static double opponentHeight() {
        Minecraft mc = Minecraft.getInstance();
        return opponent == null || mc.level == null ? -1 : height(mc, opponent);
    }

    private static String type(Entity en) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(en.getType()).getPath();
    }

    private static void watch(Minecraft mc, String item) {
        boolean entity = item.equals("end_crystal") || item.equals("tnt_minecart");
        boolean block = item.equals("obsidian") || item.equals("cobweb") || item.endsWith("rail")
                || item.equals("respawn_anchor") || item.equals("lava_bucket") || item.equals("water_bucket");
        if (!entity && !block) return;
        Pending p = new Pending();
        p.what = item.replace("_bucket", "");
        p.until = now() + 8;
        if (entity) {
            for (Entity en : mc.level.entitiesForRendering()) if (type(en).equals(p.what)) p.known.add(en.getId());
        } else if (mc.hitResult instanceof BlockHitResult hr) {
            p.a = hr.getBlockPos();
            p.b = p.a.relative(hr.getDirection());
            // Stand dort schon so ein Block, ist es keine neue Platzierung.
            if (isBlock(mc, p.a, p.what)) p.a = null;
            if (isBlock(mc, p.b, p.what)) p.b = null;
        } else return;
        pending = p;
    }

    private static boolean isBlock(Minecraft mc, BlockPos pos, String what) {
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).getPath().equals(what);
    }

    private static void confirmPlaced(Minecraft mc) {
        Pending p = pending;
        if (p == null) return;
        double x = 0, y = 0, z = 0;
        boolean found = false;
        for (BlockPos pos : new BlockPos[]{p.a, p.b}) {
            if (!found && pos != null && isBlock(mc, pos, p.what)) {
                found = true;
                x = pos.getX() + 0.5;
                y = pos.getY();
                z = pos.getZ() + 0.5;
            }
        }
        if (p.a == null && p.b == null) {
            for (Entity en : mc.level.entitiesForRendering()) {
                if (!found && !p.known.contains(en.getId()) && type(en).equals(p.what) && mc.player.distanceTo(en) < 7) {
                    found = true;
                    x = en.getX();
                    y = en.getY();
                    z = en.getZ();
                }
            }
        }
        if (found) {
            pending = null;
            Ev e = base(mc, Ev.T.PLACED);
            e.item = p.what;
            if (opponent != null) {
                double dx = opponent.getX() - x, dz = opponent.getZ() - z;
                e.near = Math.sqrt(dx * dx + dz * dz);
            }
            emit(e);
        } else if (now() > p.until) pending = null;
    }

    /** Gegner: was im Fadenkreuz ist, sonst das Wesen in der Nähe, das deiner Blickrichtung am nächsten ist. */
    private static void findOpponent(Minecraft mc) {
        LivingEntity best = null;
        if (mc.hitResult instanceof EntityHitResult hr && hr.getEntity() instanceof LivingEntity l && !type(l).equals("armor_stand")) best = l;
        if (best == null) {
            double bestScore = 999;
            for (Entity en : mc.level.entitiesForRendering()) {
                if (en == mc.player || !(en instanceof LivingEntity l) || !l.isAlive() || type(l).equals("armor_stand")) continue;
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
        // Während eines Versuchs beim selben Gegner bleiben.
        if (Drills.running() && opponent != null && opponent.isAlive() && !opponent.isRemoved() && mc.player.distanceTo(opponent) < 12) best = opponent;
        if (best != opponent) {
            opponentSwinging = false;
            opponentHurt = best == null ? 0 : best.hurtTime;
        }
        opponent = best;
        if (opponent != null) {
            if (opponent.hurtTime > opponentHurt) emit(base(mc, Ev.T.OPP_HURT));
            opponentHurt = opponent.hurtTime;
        }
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
        if (mc.hitResult instanceof EntityHitResult c && type(c.getEntity()).equals("end_crystal")) {
            // Ein Kristall, den man schlägt, ist da: vorher als platziert bestätigen.
            confirmPlaced(mc);
            Ev boom = base(mc, Ev.T.BOOM);
            boom.info = "Kristall gezündet, Gegner " + (boom.oppAir ? "in der Luft" : "am Boden");
            emit(boom);
            return;
        }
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
            double reach = spear ? 4.5 : 3;
            e.info = e.dist > reach + 0.2 ? String.format("Daneben: Gegner %.1f Blöcke weg, Reichweite ist %.1f", e.dist, reach)
                    : String.format("Daneben: Fadenkreuz %.0f Grad neben ihm", angle(mc, t));
        }
        // Wer einen Block anklickt (abbauen, Netz entfernen), hat nicht danebengeschlagen.
        if (!hit && mc.hitResult instanceof BlockHitResult br && br.getType() == HitResult.Type.BLOCK) e.info = "Block angeklickt";
        else if (!hit && t != null && e.dist <= 3.2) e.aimType = aimType(mc, t);
        emit(e);
        if (hit) lastHit = e.tick;
    }

    /** Warum ging der Schlag daneben? Der Name ist zugleich die passende Übung. */
    private static String aimType(Minecraft mc, LivingEntity t) {
        if (height(mc, t) > 0.3) return "Jump Crit";
        long ms = System.currentTimeMillis();
        double turned = 0, side = 0, previous = 0;
        int changes = 0;
        Sample before = null;
        double ax = t.getX() - mc.player.getX(), az = t.getZ() - mc.player.getZ();
        double len = Math.max(0.001, Math.sqrt(ax * ax + az * az));
        for (Sample s : samples) {
            if (ms - s.ms <= 200) {
                double dot = Math.max(-1, Math.min(1, s.look.dot(mc.player.getLookAngle())));
                turned = Math.max(turned, Math.toDegrees(Math.acos(dot)));
            }
            if (s.target == t && before != null && before.target == t) {
                // Bewegung quer zu deiner Blickrichtung.
                double move = ((s.x - before.x) * -az + (s.z - before.z) * ax) / len;
                side += Math.abs(move);
                if (Math.abs(move) > 0.03) {
                    if (previous * move < 0) changes++;
                    previous = move;
                }
            }
            before = s;
        }
        if (changes >= 2) return "Strafe";
        if (turned > 25 || angle(mc, t) > 30) return "Flick";
        if (angle(mc, t) < 8) return "Präzision";
        return side > 0.5 ? "Tracking" : "Flick";
    }

    public static String opponentLine(Minecraft mc) {
        if (opponent == null || mc.player == null) return "Gegner: keiner in 8 Blöcken";
        return "Gegner: " + opponent.getName().getString() + String.format(", %.1f Blöcke", mc.player.distanceTo(opponent))
                + (opponent.getY() > mc.player.getY() + 0.6 ? ", über dir" : "") + (opponent.isBlocking() ? ", SCHILD" : "") + (height(mc, opponent) > 0.15 ? String.format(", %.1f hoch in der Luft", height(mc, opponent)) : ", am Boden");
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
