package com.godorigin;

import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber(modid = GodOrigin.ID)
public final class GodServer {
    private static final String TERRAIN_KEY = "godorigin_terrain";
    private static final Map<UUID, Integer> GODS = new HashMap<>();   // expiry tick
    private static final Map<UUID, Integer> BEAMS = new HashMap<>();  // start tick
    private static final Map<UUID, Cast> ULTS = new HashMap<>();

    private record Cast(int start, BlockPos center) {}

    private static boolean isGod(Entity e) {
        return e instanceof ServerPlayer && GODS.containsKey(e.getUUID());
    }

    // ---------- commands (called by the Origins powers) ----------
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("godorigin")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("pulse").executes(c -> {
                    pulse(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("beam").executes(c -> {
                    beam(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("ultimate").executes(c -> {
                    ultimate(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("terrain").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    boolean on = BoolArgumentType.getBool(c, "enabled");
                    p.getPersistentData().putBoolean(TERRAIN_KEY, on);
                    p.sendSystemMessage(Component.literal("GOD terrain erase: " + on));
                    return 1;
                }))));
    }

    private static void pulse(ServerPlayer p) {
        boolean fresh = GODS.put(p.getUUID(), p.server.getTickCount() + 40) == null;
        if (fresh || p.tickCount % 40 < 5) Net.send(p, Net.GOD_ON);
    }

    private static void revoke(ServerPlayer p) {
        GODS.remove(p.getUUID());
        BEAMS.remove(p.getUUID());
        ULTS.remove(p.getUUID());
        if (!p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
        Net.send(p, Net.GOD_OFF);
    }

    private static void beam(ServerPlayer p) {
        if (!isGod(p) || BEAMS.containsKey(p.getUUID()) || ULTS.containsKey(p.getUUID())) return;
        BEAMS.put(p.getUUID(), p.server.getTickCount());
        Net.send(p, Net.BEAM);
        sound(p, SoundEvents.BEACON_ACTIVATE, 1.5F, 1.9F);
    }

    private static void ultimate(ServerPlayer p) {
        if (!isGod(p) || ULTS.containsKey(p.getUUID())) return;
        BEAMS.remove(p.getUUID());
        ULTS.put(p.getUUID(), new Cast(p.server.getTickCount(), p.blockPosition()));
        if (!p.onGround()) {
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        Net.send(p, Net.ULTIMATE);
        sound(p, SoundEvents.BEACON_ACTIVATE, 4F, 0.6F);
    }

    // ---------- ticking ----------
    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Integer until = GODS.get(p.getUUID());
        if (until == null) return;
        if (p.server.getTickCount() > until) {
            revoke(p);
            return;
        }
        if (!p.getAbilities().mayfly) {
            p.getAbilities().mayfly = true;
            p.onUpdateAbilities();
        }
        p.setHealth(p.getMaxHealth());
        p.getFoodData().eat(20, 1.0F);
        p.clearFire();
        p.setAirSupply(p.getMaxAirSupply());
        p.setTicksFrozen(0);
        p.fallDistance = 0;
        for (MobEffectInstance fx : new ArrayList<>(p.getActiveEffects())) {
            if (fx.getEffect().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(fx.getEffect());
        }
        if (p.getY() < p.level().getMinBuildHeight() - 16) {   // fell into the void
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.setDeltaMovement(Vec3.ZERO);
            p.teleportTo(p.getX(), p.level().getMinBuildHeight() + 90, p.getZ());
        }
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();

        BEAMS.entrySet().removeIf(entry -> {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null) return true;
            int age = now - entry.getValue();
            if (age == Timing.BEAM_FIRE) sound(p, SoundEvents.WARDEN_SONIC_BOOM, 2F, 1.3F);
            if (age >= Timing.BEAM_FIRE && age < Timing.BEAM_STOP) fireBeam(p);
            return age >= Timing.BEAM_END;
        });

        ULTS.entrySet().removeIf(entry -> {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null) return true;
            Cast cast = entry.getValue();
            int age = now - cast.start();
            if (age == Timing.CIRCLE) sound(p, SoundEvents.END_PORTAL_SPAWN, 4F, 0.8F);
            if (age == Timing.WINGS) sound(p, SoundEvents.ENDER_DRAGON_FLAP, 5F, 0.6F);
            if (age == Timing.WINGS + 12) sound(p, SoundEvents.ENDER_DRAGON_FLAP, 5F, 0.8F);
            if (age == Timing.EYE) sound(p, SoundEvents.ENDER_DRAGON_GROWL, 4F, 0.5F);
            if (age == Timing.ERASE) {
                sound(p, SoundEvents.LIGHTNING_BOLT_THUNDER, 6F, 0.7F);
                sound(p, SoundEvents.GENERIC_EXPLODE, 6F, 0.5F);
            }
            if (age == Timing.ERASE || age == Timing.ERASE + 12) eraseAround(p);
            int step = age - Timing.ERASE;
            if (p.getPersistentData().getBoolean(TERRAIN_KEY) && step >= 0 && step * 2 < Timing.TERRAIN_RADIUS) {
                eraseShell(p.serverLevel(), cast.center(), step * 2, step * 2 + 2);
            }
            return age >= Timing.END;
        });
    }

    // ---------- erasing (entity.discard, not /kill) ----------
    private static void fireBeam(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 from = p.getEyePosition();
        Vec3 to = from.add(p.getLookAngle().scale(Timing.BEAM_RANGE));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.MISS) to = hit.getLocation();
        List<Entity> found = new ArrayList<>();
        for (Entity e : level.getEntities(p, new AABB(from, to).inflate(2))) {
            AABB box = e.getBoundingBox().inflate(Timing.BEAM_RADIUS);
            if (box.contains(from) || box.clip(from, to).isPresent()) found.add(e);
        }
        erase(p, found);
    }

    private static void eraseAround(ServerPlayer p) {
        List<Entity> found = new ArrayList<>();
        for (Entity e : p.serverLevel().getAllEntities()) {
            if (e != p && e.distanceToSqr(p) < Timing.ULT_RADIUS * Timing.ULT_RADIUS) found.add(e);
        }
        erase(p, found);
    }

    private static void erase(ServerPlayer caster, List<Entity> targets) {
        Set<Entity> set = new LinkedHashSet<>();
        for (Entity e : targets) {
            if (e instanceof PartEntity<?> part) e = part.getParent();
            // Players are never discarded: removing a player object breaks their connection state.
            if (e != null && !(e instanceof Player) && !e.isRemoved()) set.add(e);
        }
        if (set.isEmpty()) return;
        List<Net.Box> boxes = new ArrayList<>();
        for (Entity e : set) {
            if (boxes.size() < 150) boxes.add(new Net.Box(e.getX(), e.getY(), e.getZ(), e.getBbWidth(), e.getBbHeight()));
            e.discard();
        }
        Net.sendErased(caster, boxes);
    }

    private static void eraseShell(ServerLevel level, BlockPos c, int inner, int outer) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -outer; x <= outer; x++) {
            for (int z = -outer; z <= outer; z++) {
                int d = x * x + z * z;
                if (d > outer * outer) continue;
                int top = (int) Math.sqrt(outer * outer - d);
                int skip = d < inner * inner ? (int) Math.sqrt(inner * inner - d) : -1;
                for (int y = -top; y <= top; y++) {
                    if (Math.abs(y) <= skip) continue;
                    pos.set(c.getX() + x, c.getY() + y, c.getZ() + z);
                    if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                }
            }
        }
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ---------- immortality ----------
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent e) {
        if (isGod(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hurt(LivingHurtEvent e) {
        if (isGod(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e) {
        if (isGod(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void death(LivingDeathEvent e) {
        if (isGod(e.getEntity())) {
            e.setCanceled(true);
            e.getEntity().setHealth(e.getEntity().getMaxHealth());
        }
    }

    @SubscribeEvent
    public static void knockback(LivingKnockBackEvent e) {
        if (isGod(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void target(LivingChangeTargetEvent e) {
        if (e.getNewTarget() != null && isGod(e.getNewTarget())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void effect(MobEffectEvent.Applicable e) {
        if (isGod(e.getEntity()) && e.getEffectInstance().getEffect().getCategory() == MobEffectCategory.HARMFUL) {
            e.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        GODS.remove(e.getEntity().getUUID());
        BEAMS.remove(e.getEntity().getUUID());
        ULTS.remove(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        GODS.clear();
        BEAMS.clear();
        ULTS.clear();
    }
}
