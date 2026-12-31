package de.pvpschule;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.function.Supplier;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public class PvpSchule implements ClientModInitializer {
    /** Erst im nächsten Tick öffnen, sonst schließt der Chat das Menü gleich wieder. */
    private static Supplier<Screen> pending;

    @Override
    public void onInitializeClient() {
        Store.load();
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pvpschule", "main"));
        KeyMapping menu = key("menu", GLFW.GLFW_KEY_O, category);
        KeyMapping good = key("ok", GLFW.GLFW_KEY_J, category);
        KeyMapping fail = key("fail", GLFW.GLFW_KEY_K, category);

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pvpschule", "hud"), (ctx, counter) -> {
            // Jedes Bild Tasten abfragen, damit auch kurze Klicks ankommen.
            Tracker.poll(Minecraft.getInstance());
            if (Minecraft.getInstance().gui.screen() instanceof Screens.HudSettings) return;
            Hud.render(ctx, false);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Tracker.poll(mc);
            Drills.tick();
            Analyzer.tick(mc);
            while (menu.consumeClick()) pending = Screens.Main::new;
            while (good.consumeClick()) Drills.manual(true);
            while (fail.consumeClick()) Drills.manual(false);
            if (pending != null) {
                mc.gui.setScreen(pending.get());
                pending = null;
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
                literal("pvp")
                        .executes(c -> open(Screens.Main::new))
                        .then(literal("hud").executes(c -> open(() -> new Screens.HudSettings(null)))
                                .then(literal("an").executes(c -> hud(c.getSource(), true)))
                                .then(literal("aus").executes(c -> hud(c.getSource(), false))))
                        .then(literal("ueben").then(argument("technik", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Store.data.tech.stream().map(t -> t.name), b))
                                .executes(c -> {
                                    Store.Tech t = Store.find(StringArgumentType.getString(c, "technik"));
                                    if (t == null) return say(c.getSource(), "Technik nicht gefunden.");
                                    Drills.start(t);
                                    return say(c.getSource(), "Übung: " + t.name + " - " + Drills.task());
                                })))
                        .then(literal("langzeit").executes(c -> open(() -> new Screens.History(null))))
                        .then(literal("versuche").executes(c -> open(() -> Screens.history(null))))
                        .then(literal("stop").executes(c -> {
                            Drills.stop();
                            return say(c.getSource(), "Übung beendet.");
                        }))
                        .then(literal("analyse").executes(c -> open(() -> Screens.report(null)))
                                .then(literal("start").executes(c -> {
                                    Analyzer.start(true);
                                    return say(c.getSource(), "Analyse läuft. Ende mit /pvp analyse stop");
                                }))
                                .then(literal("stop").executes(c -> {
                                    Analyzer.finish(Minecraft.getInstance(), "Von Hand beendet");
                                    return say(c.getSource(), "Analyse beendet. Auswertung im Menü (O).");
                                }))
                                .then(literal("modus").then(argument("modus", StringArgumentType.greedyString())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                new String[]{"auto", "Sword", "Axe", "UHC", "SMP", "DSMP", "Pot", "Neth Pot", "Mace", "Crystal", "Cart", "Spear"}, b))
                                        .executes(c -> {
                                            String m = StringArgumentType.getString(c, "modus");
                                            if (!m.equals("auto") && !java.util.List.of(Stats.MODES).contains(m))
                                                return say(c.getSource(), "Unbekannter Modus: " + m);
                                            Analyzer.forcedMode = m.equals("auto") ? null : m;
                                            if (Analyzer.forcedMode != null) Analyzer.mode = m;
                                            return say(c.getSource(), "Modus: " + m);
                                        }))))
                        .then(literal("mace").then(argument("hoehe", IntegerArgumentType.integer(0, 300))
                                .then(argument("density", IntegerArgumentType.integer(0, 5)).executes(c -> {
                                    int h = IntegerArgumentType.getInteger(c, "hoehe");
                                    int d = IntegerArgumentType.getInteger(c, "density");
                                    double bonus = h < 1.5 ? 0 : 4 * Math.min(h, 3) + 2 * Math.max(0, Math.min(h, 8) - 3)
                                            + Math.max(0, h - 8) + 0.5 * d * h;
                                    return say(c.getSource(), "Mace: " + (6 + bonus) + " Schaden = " + (6 + bonus) / 2 + " Herzen vor Rüstung.");
                                }))))));
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.pvpschule." + name, InputConstants.Type.KEYSYM, code, category));
    }

    private static int open(Supplier<Screen> screen) {
        pending = screen;
        return 1;
    }

    private static int hud(FabricClientCommandSource source, boolean on) {
        Store.cfg.hud = on;
        Store.save();
        return say(source, "HUD " + (on ? "an" : "aus"));
    }

    private static int say(FabricClientCommandSource source, String text) {
        source.sendFeedback(Component.literal("§6[PvP-Schule] §f" + text));
        return 1;
    }
}
