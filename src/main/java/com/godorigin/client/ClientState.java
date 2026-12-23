package com.godorigin.client;

import com.godorigin.Net;
import com.godorigin.Timing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.*;

public final class ClientState {
    public record Cast(int start, float yaw) {}
    record Fx(Net.Box box, int start) {}
    static final class Wing {
        float open, prev;
        int air;
    }

    static int ticks;
    static final Set<Integer> GODS = new HashSet<>();
    static final Map<Integer, Integer> BEAMS = new HashMap<>();
    static final Map<Integer, Cast> ULTS = new HashMap<>();
    static final Map<Integer, Wing> WINGS = new HashMap<>();
    static final List<Fx> FX = new ArrayList<>();

    public static void handle(int id, byte type) {
        switch (type) {
            case Net.GOD_ON -> GODS.add(id);
            case Net.GOD_OFF -> {
                GODS.remove(id);
                BEAMS.remove(id);
                ULTS.remove(id);
                WINGS.remove(id);
            }
            case Net.BEAM -> BEAMS.put(id, ticks);
            case Net.ULTIMATE -> {
                BEAMS.remove(id);
                ClientLevel level = Minecraft.getInstance().level;
                Entity e = level == null ? null : level.getEntity(id);
                if (e != null) {
                    float yaw = e instanceof LivingEntity living ? living.getYHeadRot() : e.getYRot();
                    ULTS.put(id, new Cast(ticks, yaw));
                }
            }
            default -> {}
        }
    }

    public static void erased(List<Net.Box> boxes) {
        for (Net.Box box : boxes) FX.add(new Fx(box, ticks));
    }

    static float age(int start, float partialTick) {
        return ticks - start + partialTick;
    }

    static void tick(ClientLevel level) {
        ticks++;
        BEAMS.values().removeIf(start -> ticks - start >= Timing.BEAM_END);
        ULTS.values().removeIf(cast -> ticks - cast.start() >= Timing.END);
        FX.removeIf(fx -> ticks - fx.start() > 26);
        for (int id : GODS) {
            if (!(level.getEntity(id) instanceof Player p)) continue;
            Wing w = WINGS.computeIfAbsent(id, k -> new Wing());
            w.air = p.onGround() || p.isInWater() ? 0 : w.air + 1;
            w.prev = w.open;
            w.open += ((w.air > 12 ? 1f : 0f) - w.open) * 0.12f;
        }
    }

    static void clear() {
        GODS.clear();
        BEAMS.clear();
        ULTS.clear();
        WINGS.clear();
        FX.clear();
    }
}
