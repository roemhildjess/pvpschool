
package de.pvpschule;
 
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
 
/** Liest jeden Tick Tasten und Spielerzustand und macht daraus Ereignisse. Sendet nichts an den Server. */
public final class Tracker {
    private static long tick, lastHit = -9999, lastHurt = -9999, spearSwing = -9999, lastJump = -9999;
    private static boolean w, s, jump, attack, use, hitThisTick, eating;
    private static int slot = -1, hurtTime;
    private static String eatItem = "";
    private static long attackTick = -1;
    private static Entity attacked;
    private static long lastSwing = -9999, aimedAt = -9999;
    private static LivingEntity aimed;
    private static int aimedHurt;
    private static float lastCharge = 1;
 
    static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }
 
    private static Ev base(Minecraft mc, Ev.T type) {
        LocalPlayer p = mc.player;
        Ev e = new Ev();
        e.type = type;
        e.tick = tick;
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
        e.sinceHit = tick - lastHit;
        e.sinceHurt = tick - lastHurt;
        e.sinceJump = tick - lastJump;
        return e;
    }
 
    private static void emit(Ev e) {
        Drills.on(e);
        Analyzer.on(e);
    }
 
    /** Wird vor dem eigenen Angriff aufgerufen, der Waffenbalken ist also noch der alte. */
    public static void attack(Minecraft mc, Entity target) {
        if (!(target instanceof LivingEntity t) || mc.player == null) return;
        // Fabric meldet jeden Schlag auf dem Client zweimal: nur einmal zählen.
        if (tick == attackTick && target == attacked) return;
        attackTick = tick;
        attacked = target;
        hitThisTick = true;
        emit(hitEvent(mc, t));
        lastHit = tick;
    }
 
    private static Ev hitEvent(Minecraft mc, LivingEntity t) {
        LocalPlayer p = mc.player;
        Ev e = base(mc, Ev.T.HIT);
        e.charge = p.getAttackStrengthScale(0.5f);
        e.dist = p.distanceTo(t);
        e.targetBlocking = t.isBlocking();
        e.player = t instanceof Player;
        e.swapped = slot != -1 && slot != p.getInventory().getSelectedSlot();
        Vec3 look = t.getLookAngle();
        double dx = p.getX() - t.getX(), dz = p.getZ() - t.getZ();
        double len = Math.max(0.001, Math.sqrt(dx * dx + dz * dz));
        e.behind = (look.x * dx + look.z * dz) / len < -0.2;
        e.crit = p.fallDistance > 0 && !e.ground && !e.sprint && e.charge > 0.9f
                && !p.isInWater() && !p.onClimbable();
        return e;
    }
 
    public static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            slot = -1;
            return;
        }
        tick++;
 
        // Getroffen: hurtTime springt nach oben. Ein Gegner (Spieler oder Mob) muss in der Nähe sein.
        if (p.hurtTime > hurtTime && !near(mc).isEmpty()) {
            Ev hurt = base(mc, Ev.T.HURT);
            hurt.player = opponentNear(mc);
            emit(hurt);
            lastHurt = tick;
        }
        hurtTime = p.hurtTime;
 
        if (mc.gui.screen() == null) {
            boolean nw = mc.options.keyUp.isDown();
            boolean ns = mc.options.keyDown.isDown();
            boolean nj = mc.options.keyJump.isDown();
            boolean na = mc.options.keyAttack.isDown();
            boolean nu = mc.options.keyUse.isDown();
            int now = p.getInventory().getSelectedSlot();
            if (slot != -1 && now != slot) emit(base(mc, Ev.T.SWITCH));
            if (nw != w) emit(base(mc, nw ? Ev.T.W_DOWN : Ev.T.W_UP));
            if (ns != s) emit(base(mc, ns ? Ev.T.S_DOWN : Ev.T.S_UP));
            if (nj && !jump) {
                emit(base(mc, Ev.T.JUMP));
                lastJump = tick;
            }
            if (na && !attack && !hitThisTick) {
                if (id(p.getMainHandItem()).endsWith("_spear")) spearSwing = tick;
                else emit(base(mc, Ev.T.MISS));
            }
            if (nu && !use) {
                // Nebenhand zählt, wenn die Haupthand nur eine Waffe hält (Schild, Totem).
                Ev e = base(mc, Ev.T.USE);
                if ((e.sword() || e.axe()) && e.offhand.equals("shield")) e.item = "shield";
                emit(e);
            }
            w = nw; s = ns; jump = nj; attack = na; use = nu; slot = now;
        }
 
        // Zweiter Weg, falls das Angriffs-Ereignis nicht kommt: du hast geschlagen
        // und der Gegner im Fadenkreuz leuchtet rot auf.
        if (p.swinging) lastSwing = tick;
        if (mc.hitResult instanceof EntityHitResult hr && hr.getEntity() instanceof LivingEntity target) {
            if (target != aimed) aimedHurt = target.hurtTime;
            aimed = target;
            aimedAt = tick;
        }
        if (aimed != null && tick - aimedAt <= 5) {
            if (aimed.hurtTime > aimedHurt && tick - lastSwing <= 8 && tick - lastHit > 8 && tick - spearSwing > 5) {
                Ev e = hitEvent(mc, aimed);
                e.charge = lastCharge;
                emit(e);
                lastHit = tick;
            }
            aimedHurt = aimed.hurtTime;
        }
        lastCharge = p.getAttackStrengthScale(0.5f);
 
        // Speer-Stich läuft nicht über das normale Angriffs-Ereignis: Treffer am Ziel erkennen.
        if (spearSwing > 0 && tick - spearSwing <= 5) {
            for (PlayerOrMob t : near(mc)) {
                if (t.e.hurtTime >= 8) {
                    emit(hitEvent(mc, t.e));
                    lastHit = tick;
                    spearSwing = -9999;
                    break;
                }
            }
        } else if (spearSwing > 0) {
            emit(base(mc, Ev.T.MISS));
            spearSwing = -9999;
        }
 
        // Fertig gegessen oder getrunken.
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
        hitThisTick = false;
    }
 
    private record PlayerOrMob(LivingEntity e) {}
 
    private static java.util.List<PlayerOrMob> near(Minecraft mc) {
        java.util.List<PlayerOrMob> list = new java.util.ArrayList<>();
        for (Entity en : mc.level.entitiesForRendering()) {
            if (en != mc.player && en instanceof LivingEntity l && mc.player.distanceTo(en) < 8) list.add(new PlayerOrMob(l));
        }
        return list;
    }
 
    private static boolean opponentNear(Minecraft mc) {
        for (Player o : mc.level.players()) {
            if (o != mc.player && o.isAlive() && mc.player.distanceTo(o) < 8) return true;
        }
        return false;
    }
 
    public static long now() { return tick; }
}
