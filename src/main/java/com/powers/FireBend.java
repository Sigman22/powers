package com.powers;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.phys.Vec3;

final class FireBend {
    // Cooldowns in ticks (20 = 1 second): charge, aura, seeker
    private static final int[] COOLDOWNS = {40, 140, 240};

    private static final Map<UUID, int[]> READY_AT = new HashMap<>();
    private static final Map<UUID, Integer> AURAS = new HashMap<>(); // player -> end tick
    private static final List<Seeker> SEEKERS = new ArrayList<>();

    private static final class Seeker {
        final UUID owner;
        final LivingEntity target;
        int delay;
        int age;
        SmallFireball ball;
        Seeker(UUID owner, LivingEntity target, int delay) {
            this.owner = owner; this.target = target; this.delay = delay;
        }
    }

    static void reset() { READY_AT.clear(); AURAS.clear(); SEEKERS.clear(); }

    static int left(ServerPlayer p, int i) {
        int[] ready = READY_AT.get(p.getUUID());
        return ready == null ? 0 : Math.max(0, ready[i] - p.level().getServer().getTickCount());
    }

    static void cast(ServerPlayer p, int i) {
        if (i < 0 || i > 2 || left(p, i) > 0) return;
        int now = p.level().getServer().getTickCount();

        if (i == 0) {
            shoot(p, p.getLookAngle());
            sound(p, SoundEvents.BLAZE_SHOOT);
        } else if (i == 1) {
            AURAS.put(p.getUUID(), now + 100); // lasts 5 seconds
            p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 120, 0));
            sound(p, SoundEvents.FIRECHARGE_USE);
        } else {
            LivingEntity target = findTarget(p);
            if (target == null) {
                p.displayClientMessage(Component.literal("No target, aim at a mob or player"), true);
                return; // no cooldown on a miss
            }
            for (int n = 0; n < 5; n++) SEEKERS.add(new Seeker(p.getUUID(), target, n * 6));
            sound(p, SoundEvents.BEACON_ACTIVATE);
        }

        READY_AT.computeIfAbsent(p.getUUID(), k -> new int[3])[i] = now + COOLDOWNS[i];
        PowersMod.sync(p);
    }

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();

        AURAS.entrySet().removeIf(entry -> {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null || !p.isAlive() || now >= entry.getValue()) return true;
            ServerLevel level = p.level();
            for (int k = 0; k < 24; k++) {
                double a = (Math.PI * 2 * k / 24) + now * 0.15;
                level.sendParticles(ParticleTypes.FLAME, p.getX() + Math.cos(a) * 3, p.getY() + 0.2,
                        p.getZ() + Math.sin(a) * 3, 2, 0.05, 0.3, 0.05, 0.01);
            }
            if (now % 10 == 0) {
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                        p.getBoundingBox().inflate(3), e -> e != p && e.isAlive() && !p.isAlliedTo(e))) {
                    e.igniteForSeconds(3);
                    e.hurtServer(level, level.damageSources().playerAttack(p), 2.0f);
                }
            }
            if (now % 20 == 0) sound(p, SoundEvents.FIRE_AMBIENT);
            return false;
        });

        SEEKERS.removeIf(s -> {
            ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
            if (p == null) return true;
            if (s.ball == null) {
                if (s.delay-- > 0) return false;
                if (!p.isAlive() || p.level() != s.target.level()) return true;
                Vec3 spread = new Vec3(p.getRandom().nextDouble() - 0.5, 0.6,
                        p.getRandom().nextDouble() - 0.5);
                s.ball = shoot(p, p.getLookAngle().add(spread).normalize());
                sound(p, SoundEvents.BLAZE_SHOOT);
                return false;
            }
            if (s.ball.isRemoved() || !s.target.isAlive() || s.ball.level() != s.target.level() || ++s.age > 100) {
                s.ball.discard();
                return true;
            }
            Vec3 to = s.target.getBoundingBox().getCenter().subtract(s.ball.position());
            if (to.lengthSqr() < 9) s.target.invulnerableTime = 0; // so every fireball counts
            s.ball.setDeltaMovement(to.normalize().scale(0.9));
            s.ball.hurtMarked = true;
            return false;
        });
    }

    private static SmallFireball shoot(ServerPlayer p, Vec3 dir) {
        SmallFireball ball = new SmallFireball(p.level(), p, dir);
        ball.setPos(p.getX() + dir.x, p.getEyeY() - 0.2 + dir.y, p.getZ() + dir.z);
        p.level().addFreshEntity(ball);
        return ball;
    }

    /** The visible living entity closest to the crosshair, within 30 blocks. */
    private static LivingEntity findTarget(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        LivingEntity best = null;
        double bestDot = 0.95;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(30),
                e -> e != p && e.isAlive() && !e.isSpectator() && !p.isAlliedTo(e))) {
            double dot = e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
            if (dot > bestDot && p.hasLineOfSight(e)) { best = e; bestDot = dot; }
        }
        return best;
    }

    private static void sound(Entity e, SoundEvent sound) {
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
    }
}
