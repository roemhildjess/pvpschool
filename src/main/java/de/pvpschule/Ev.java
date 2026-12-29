package de.pvpschule;

/** Ein Ereignis des eigenen Spielers. */
public class Ev {
    public enum T { HIT, MISS, HURT, USE, EATEN, SWITCH, W_DOWN, W_UP, S_DOWN, S_UP, JUMP, PRESS, OPP_SWING, PLACED, BOOM, OPP_HURT }
    public boolean strafe;
    /** Bei einem Fehlschlag: welche Aim-Übung dazu passt. */
    public String aimType = "";
    public double oppDist = 99;
    public long sinceWUp = 9999;
    /** Zustand des Gegners in diesem Moment; near = Abstand des platzierten Blocks zu ihm. */
    public boolean oppAir, oppBlocking;
    public double near = -1;
    /** Höhe des Gegners über dem Boden in Blöcken (bis 4). */
    public double oppHeight;
    /** Bei PRESS: Spielaktion (z. B. key.drop), leer = Taste ohne Funktion. */
    public String action = "", key = "", info = "";

    public T type;
    public long tick;
    public String item = "", offhand = "";
    public boolean sprint, ground = true, falling, rising, w, s, use, targetBlocking, behind, crit, swapped, player;
    public double dist;
    public float charge = 1, pitch, health = 20;
    public long sinceHit = 9999, sinceHurt = 9999, sinceJump = 9999;

    public boolean is(T t) { return type == t; }
    public boolean hit() { return type == T.HIT; }
    public boolean hit(String part) { return type == T.HIT && item.endsWith(part); }
    public boolean use(String part) { return type == T.USE && item.endsWith(part); }
    public boolean sprintHit() { return hit() && sprint && charge >= 0.85f; }
    public boolean critHit() { return hit() && crit; }
    public boolean placed(String block) { return type == T.PLACED && item.endsWith(block); }
    public boolean sword() { return item.endsWith("_sword"); }
    /** Axt, aber nicht Spitzhacke. */
    public boolean axe() { return item.endsWith("_axe") && !item.endsWith("pickaxe"); }
}
