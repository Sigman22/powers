package com.powers;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.RenderPipelines;
import org.lwjgl.glfw.GLFW;

public class PowersClient implements ClientModInitializer {
    private static final String[] NAMES = {"charge", "aura", "seek"};
    private static final int[] DEFAULTS = {GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_L, GLFW.GLFW_KEY_P};
    private final KeyMapping[] keys = new KeyMapping[3];
    private final long[] readyAt = new long[3];
    private String power = "";
    private long ticks;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("powers", "powers"));
        for (int i = 0; i < 3; i++) {
            keys[i] = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                    "key.powers." + NAMES[i], InputConstants.Type.KEYSYM, DEFAULTS[i], category));
        }

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            for (KeyMapping key : keys) freeConflicts(client, key);
        }));

        ClientPlayNetworking.registerGlobalReceiver(Net.Sync.TYPE, (s, context) -> {
            power = s.power();
            readyAt[0] = ticks + s.cd1();
            readyAt[1] = ticks + s.cd2();
            readyAt[2] = ticks + s.cd3();
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ticks++;
            for (int i = 0; i < 3; i++) {
                while (keys[i].consumeClick()) {
                    if (client.player != null && ClientPlayNetworking.canSend(Net.Cast.TYPE)) {
                        ClientPlayNetworking.send(new Net.Cast(i));
                    }
                }
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("powers", "abilities"), (g, delta) -> drawHud(g));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var root = literal("powerkey");
            for (int i = 0; i < 3; i++) {
                final int n = i;
                root.then(literal(NAMES[i]).then(argument("key", StringArgumentType.word()).executes(c -> {
                    Minecraft client = c.getSource().getClient();
                    String name = StringArgumentType.getString(c, "key").toLowerCase(java.util.Locale.ROOT);
                    InputConstants.Key key;
                    try {
                        key = InputConstants.getKey("key.keyboard." + name);
                    } catch (IllegalArgumentException e) {
                        c.getSource().sendError(Component.literal("Unknown key: " + name));
                        return 0;
                    }
                    for (KeyMapping other : client.options.keyMappings) {
                        if (other != keys[n] && other.saveString().equals(key.getName()) && !canFree(client, other)) {
                            c.getSource().sendError(Component.literal(name + " is already used, pick another key"));
                            return 0;
                        }
                    }
                    keys[n].setKey(key);
                    freeConflicts(client, keys[n]);
                    c.getSource().sendFeedback(Component.literal(NAMES[n] + " is now on " + name.toUpperCase()));
                    return 1;
                })));
            }
            dispatcher.register(root);
        });
    }

    private static boolean canFree(Minecraft client, KeyMapping k) {
        return k == client.options.keyAdvancements || k == client.options.keySocialInteractions;
    }

    /** L and P are vanilla keys (advancements, social), so unbind those if they clash. */
    private static void freeConflicts(Minecraft client, KeyMapping mine) {
        for (KeyMapping other : client.options.keyMappings) {
            if (canFree(client, other) && other.same(mine)) other.setKey(InputConstants.UNKNOWN);
        }
        KeyMapping.resetMapping();
        client.options.save();
    }

    private void drawHud(GuiGraphics g) {
        Minecraft client = Minecraft.getInstance();
        if (!power.equals("fire") || client.options.hideGui || client.player == null
                || client.player.isSpectator()) return;
        int x = g.guiWidth() / 2 + 91 - 62;
        int y = g.guiHeight() - 70; // above hunger and air bubbles
        for (int i = 0; i < 3; i++, x += 22) {
            g.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("powers", "textures/gui/" + NAMES[i] + ".png"),
                    x, y, 0, 0, 18, 18, 64, 64, 64, 64);
            long left = readyAt[i] - ticks;
            if (left > 0) {
                g.fill(x, y, x + 18, y + 18, 0xB0000000);
                g.drawCenteredString(client.font, String.valueOf((left + 19) / 20), x + 9, y + 5, 0xFFFFFFFF);
            }
            g.drawCenteredString(client.font, keys[i].getTranslatedKeyMessage(), x + 9, y - 10, 0xFFFFFFFF);
        }
    }
}
