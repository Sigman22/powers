package com.powers;

import static net.minecraft.commands.Commands.literal;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

public class PowersMod implements ModInitializer {
    private static final Properties POWERS = new Properties();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(Net.Cast.TYPE, Net.Cast.CODEC);
        PayloadTypeRegistry.playS2C().register(Net.Sync.TYPE, Net.Sync.CODEC);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            POWERS.clear();
            FireBend.reset();
            if (Files.exists(file(server))) {
                try (Reader r = Files.newBufferedReader(file(server))) { POWERS.load(r); }
                catch (IOException e) { e.printStackTrace(); }
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (!POWERS.containsKey(p.getStringUUID())) roll(p);
            else sync(p);
        });

        ServerPlayNetworking.registerGlobalReceiver(Net.Cast.TYPE, (payload, context) -> {
            ServerPlayer p = context.player();
            if (p.isAlive() && !p.isSpectator() && "fire".equals(power(p))) FireBend.cast(p, payload.ability());
        });

        ServerTickEvents.END_SERVER_TICK.register(FireBend::tick);

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
                literal("powers")
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            p.sendSystemMessage(Component.literal("Your power: " + name(power(p))));
                            return 1;
                        })
                        .then(literal("reroll").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(c -> { roll(c.getSource().getPlayerOrException()); return 1; }))
                        .then(literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .then(literal("fire").executes(c -> set(c.getSource(), "fire")))
                                .then(literal("wind").executes(c -> set(c.getSource(), "wind"))))));
    }

    private static int set(CommandSourceStack source, String power)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        give(source.getPlayerOrException(), power);
        return 1;
    }

    private static void roll(ServerPlayer p) {
        give(p, p.getRandom().nextBoolean() ? "fire" : "wind");
    }

    private static void give(ServerPlayer p, String power) {
        POWERS.setProperty(p.getStringUUID(), power);
        try (Writer w = Files.newBufferedWriter(file(p.level().getServer()))) { POWERS.store(w, "Player powers"); }
        catch (IOException e) { e.printStackTrace(); }
        p.sendSystemMessage(Component.literal("You rolled: " + name(power)));
        sync(p);
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("powers.properties");
    }

    private static String power(ServerPlayer p) {
        return POWERS.getProperty(p.getStringUUID(), "wind");
    }

    private static String name(String power) {
        return power.equals("fire") ? "FireBend" : "WindBender (abilities coming soon)";
    }

    static void sync(ServerPlayer p) {
        ServerPlayNetworking.send(p, new Net.Sync(power(p),
                FireBend.left(p, 0), FireBend.left(p, 1), FireBend.left(p, 2)));
    }
}
