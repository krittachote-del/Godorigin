package com.godorigin.client;

import com.godorigin.GodOrigin;
import com.godorigin.Net;
import com.godorigin.Timing;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Random;

import static com.godorigin.client.Draw.*;
import static com.godorigin.Timing.ease;

@Mod.EventBusSubscriber(modid = GodOrigin.ID, value = Dist.CLIENT)
public final class WorldFx {
    private static final float[] ELEVATION = {62, 36, 10, -18, -46};
    private static final float[] LENGTH = {5.6f, 5.1f, 4.4f, 3.6f, 2.9f};

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        Draw.setup(event.getPoseStack().last().pose(), cam);

        // 1. the sky darkens
        float dark = 0;
        for (ClientState.Cast cast : ClientState.ULTS.values()) {
            float age = ClientState.age(cast.start(), pt);
            dark = Math.max(dark, ease((age - 16) / 30) * (1 - ease((age - 176) / 22)));
        }
        if (dark > 0) {
            begin(false, false);
            night(cam, dark);
            end();
        }

        // 2. solid feathers
        begin(false, true);
        allWings(mc, pt, false);
        end();

        // 3. the eye (normal blending so the pupil can be black)
        begin(false, false);
        eachCast(mc, pt, (e, cast, age) -> eye(e, cast, age, pt, false));
        end();

        // 4. everything that glows
        begin(true, false);
        if (dark > 0) stars(cam, dark);
        allWings(mc, pt, true);
        eachCast(mc, pt, (e, cast, age) -> {
            magicCircle(e.getPosition(pt), age);
            eye(e, cast, age, pt, true);
        });
        for (Map.Entry<Integer, Integer> beam : ClientState.BEAMS.entrySet()) {
            Entity e = mc.level.getEntity(beam.getKey());
            if (e != null) beam(mc, e, ClientState.age(beam.getValue(), pt), pt);
        }
        for (ClientState.Fx fx : ClientState.FX) erase(fx.box(), ClientState.age(fx.start(), pt));
        end();
    }

    private interface CastDrawer {
        void draw(Entity caster, ClientState.Cast cast, float age);
    }

    private static void eachCast(Minecraft mc, float pt, CastDrawer drawer) {
        ClientState.ULTS.forEach((id, cast) -> {
            Entity e = mc.level.getEntity(id);
            if (e != null) drawer.draw(e, cast, ClientState.age(cast.start(), pt));
        });
    }

    private static Vec3 forward(float yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    private static Vec3 right(float yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.cos(a), 0, -Math.sin(a));
    }

    // ---------- sky ----------
    private static void night(Vec3 c, float dark) {
        double s = 140;
        Vec3[][] faces = {{X, Y, Z}, {Y, X, Z}, {Z, X, Y}};
        for (Vec3[] f : faces) {
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 m = c.add(f[0].scale(s * sign));
                Vec3 a = f[1].scale(s), b = f[2].scale(s);
                quad(m.add(a).add(b), m.subtract(a).add(b), m.subtract(a).subtract(b), m.add(a).subtract(b), 0x05030F, 0.75f * dark);
            }
        }
    }

    private static void stars(Vec3 c, float dark) {
        Random random = new Random(7);
        for (int i = 0; i < 220; i++) {
            double yaw = random.nextDouble() * TAU;
            double h = 0.1 + random.nextDouble() * 0.9;
            double flat = Math.sqrt(1 - h * h);
            Vec3 p = c.add(Math.cos(yaw) * flat * 118, h * 118, Math.sin(yaw) * flat * 118);
            float twinkle = 0.6f + 0.4f * (float) Math.sin(ClientState.ticks * 0.2 + i);
            cube(p, 0.12 + random.nextDouble() * 0.18, i, i % 5 == 0 ? GOLD : WHITE, dark * twinkle);
        }
    }

    // ---------- magic circle ----------
    private static void magicCircle(Vec3 feet, float age) {
        float grow = ease((age - Timing.CIRCLE) / 36);
        float alpha = grow * (1 - ease((age - 180) / 20));
        if (alpha <= 0.01f) return;
        double t = age * 0.012;
        Vec3 c = feet.add(0, 28, 0);
        double s = 0.3 + 0.7 * grow;

        arc(c, X, Z, 18 * s, 0.28, t, TAU * grow, alpha);
        arc(c, X, Z, 17 * s, 0.1, -t, TAU * grow, alpha);
        for (int i = 0; i < (int) (72 * grow); i++) {
            double a = TAU * i / 72 + t;
            glow(at(c, X, Z, 17 * s, a), at(c, X, Z, (i % 6 == 0 ? 19.2 : 18) * s, a), Y, 0.08, alpha);
        }
        for (int i = 0; i < (int) (36 * grow); i++) rune(c, TAU * i / 36 - t * 0.7, 15.5 * s, i, alpha);
        arc(c, X, Z, 14 * s, 0.22, t, TAU * grow, alpha);
        polygon(c, X, Z, 14 * s, 4, t * 1.4, 0.16, alpha);
        polygon(c, X, Z, 14 * s, 4, t * 1.4 + Math.PI / 4, 0.16, alpha);
        polygon(c, X, Z, 10 * s, 3, -t * 2, 0.18, alpha);
        polygon(c, X, Z, 10 * s, 3, -t * 2 + Math.PI, 0.18, alpha);
        arc(c, X, Z, 10 * s, 0.14, 0, TAU * grow, alpha);
        for (int i = 0; i < 8; i++) {
            Vec3 o = at(c, X, Z, 12 * s, TAU * i / 8 + t * 2);
            arc(o, X, Z, 1.3 * s, 0.09, 0, TAU, alpha);
            polygon(o, X, Z, 1.2 * s, 3, -t * 5, 0.07, alpha);
        }
        arc(c, X, Z, 4.5 * s, 0.2, -t * 3, TAU * grow, alpha);
        arc(c, X, Z, 3.7 * s, 0.08, t, TAU * grow, alpha);
        polygon(c, X, Z, 3.7 * s, 3, t * 5, 0.12, alpha);

        // stacked smaller circles give it depth
        arc(c.add(0, 3, 0), X, Z, 9 * s, 0.14, -t * 2, TAU * grow, alpha * 0.7f);
        polygon(c.add(0, 3, 0), X, Z, 9 * s, 6, t * 2, 0.1, alpha * 0.6f);
        arc(c.add(0, 5.5, 0), X, Z, 5 * s, 0.12, t * 3, TAU * grow, alpha * 0.6f);
        arc(feet.add(0, 0.06, 0), X, Z, 3 * grow, 0.09, -t * 4, TAU, alpha * 0.8f);
        polygon(feet.add(0, 0.06, 0), X, Z, 3 * grow, 6, t * 4, 0.05, alpha * 0.8f);

        // light shafts
        for (int i = 0; i < 24; i++) {
            double a = TAU * i / 24 + t;
            Vec3 p = at(c, X, Z, 18 * s, a), q = at(c, X, Z, 18 * s, a + 0.07);
            float flicker = 0.1f + 0.05f * (float) Math.sin(age * 0.2 + i);
            v(p, GOLD, alpha * flicker);
            v(q, GOLD, alpha * flicker);
            v(q.add(0, 11, 0), GOLD, 0);
            v(p.add(0, 11, 0), GOLD, 0);
        }
        prism(feet, c, X, Z, 1.2, GOLD, alpha * 0.035f);
        prism(feet, c, X, Z, 0.5, PALE, alpha * 0.05f);
    }

    private static void rune(Vec3 c, double angle, double radius, int seed, float alpha) {
        Vec3 out = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        Vec3 along = new Vec3(-out.z, 0, out.x);
        Vec3 mid = c.add(out.scale(radius));
        Random random = new Random(seed * 991L + 13);
        Vec3 prev = null;
        for (int i = 0; i < 5; i++) {
            Vec3 p = mid.add(out.scale((random.nextInt(3) - 1) * 0.7)).add(along.scale((random.nextInt(3) - 1) * 0.5));
            if (prev != null && prev.distanceToSqr(p) > 0.01) glow(prev, p, Y, 0.09, alpha);
            prev = p;
        }
    }

    // ---------- ten wings ----------
    private static void allWings(Minecraft mc, float pt, boolean glowPass) {
        boolean firstPerson = mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == mc.player;
        for (int id : ClientState.GODS) {
            if (!(mc.level.getEntity(id) instanceof Player p) || p.isInvisible() || p.isSpectator()) continue;
            boolean self = p == mc.player && firstPerson;
            Vec3 pos = p.getPosition(pt);
            ClientState.Cast cast = ClientState.ULTS.get(id);
            float time = ClientState.ticks + pt;
            float yaw = cast != null ? cast.yaw() : Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
            Vec3 f = forward(yaw), r = right(yaw);
            double lift = 0;
            boolean ultimateWings = false;
            if (cast != null) {
                float age = ClientState.age(cast.start(), pt);
                lift = Timing.lift(age);
                float open = ease((age - Timing.WINGS) / 34) * (1 - ease((age - 186) / 14));
                if (open > 0.01f) {
                    ultimateWings = true;
                    wings(pos.add(0, 1.3 + lift, 0).subtract(f.scale(0.3)), f, r, open, time, 1f, open, glowPass);
                }
            }
            ClientState.Wing wing = ClientState.WINGS.get(id);
            if (!ultimateWings && !self && wing != null) {
                float open = Mth.lerp(pt, wing.prev, wing.open);
                if (open > 0.05f) {
                    wings(pos.add(0, 1.25 + lift, 0).subtract(f.scale(0.28)), f, r, open, time, 0.45f, open, glowPass);
                }
            }
            if (glowPass && !self) {
                Vec3 halo = pos.add(0, 2.3 + lift + Math.sin(time * 0.1) * 0.03, 0);
                arc(halo, X, Z, 0.42, 0.05, time * 0.05, TAU, 0.95f);
                arc(halo, X, Z, 0.3, 0.02, -time * 0.08, TAU, 0.7f);
            }
        }
    }

    private static Vec3 bezier(Vec3 a, Vec3 b, Vec3 c, double t) {
        return a.scale((1 - t) * (1 - t)).add(b.scale(2 * (1 - t) * t)).add(c.scale(t * t));
    }

    private static void wings(Vec3 root, Vec3 f, Vec3 r, float open, float time, float size, float alpha, boolean glowPass) {
        for (int i = 0; i < 5; i++) {
            float o = ease(open * 1.6f - i * 0.15f);
            if (o <= 0.01f) continue;
            double len = LENGTH[i] * size * (0.3 + 0.7 * o);
            double el = Math.toRadians(Mth.lerp(o, -85, ELEVATION[i]) + Math.sin(time * 0.09 + i * 0.6) * 4 * o);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 side = r.scale(s);
                Vec3 d = side.scale(Math.cos(el)).add(Y.scale(Math.sin(el))).subtract(f.scale(0.22)).normalize();
                Vec3 down = side.scale(Math.sin(el)).subtract(Y.scale(Math.cos(el))).normalize();
                Vec3 b0 = root.add(side.scale(0.12 * size)).add(0, (0.2 - i * 0.12) * size, 0);
                Vec3 b1 = b0.add(d.scale(len * 0.5)).subtract(down.scale(len * 0.24));
                Vec3 b2 = b0.add(d.scale(len)).subtract(down.scale(len * 0.04)).subtract(f.scale(len * 0.06));
                if (glowPass) {
                    Vec3 prev = b0;
                    for (int k = 1; k <= 10; k++) {
                        Vec3 next = bezier(b0, b1, b2, k / 10.0);
                        glow(prev, next, f, 0.045 * size, alpha * 0.8f);
                        prev = next;
                    }
                    layer(b0, b1, b2, d, down, f, len, 9, 1.08, 0.085, -0.05, alpha * 0.07f, GOLD, AMBER);
                } else {
                    layer(b0, b1, b2, d, down, f, len, 18, 1.0, 0.055, 0, alpha, 0xFFFDF4, 0xF5BE4A);
                    for (int z = -1; z <= 1; z += 2) {   // coverts on both faces
                        layer(b0, b1, b2, d, down, f, len, 15, 0.55, 0.058, z * 0.035, alpha, 0xFFFFFF, 0xF7E3B0);
                        layer(b0, b1, b2, d, down, f, len, 13, 0.28, 0.062, z * 0.07, alpha, 0xFFFFFF, 0xFFF4DA);
                    }
                }
            }
        }
    }

    private static void layer(Vec3 b0, Vec3 b1, Vec3 b2, Vec3 d, Vec3 down, Vec3 f, double len, int count,
                              double lengthScale, double width, double offset, float alpha, int base, int tip) {
        for (int k = 0; k < count; k++) {
            double t = (k + 0.6) / count;
            Vec3 start = bezier(b0, b1, b2, t).add(f.scale(offset + k * 0.0018));
            Vec3 dir = down.scale(1 - t * t).add(d.scale(t * t + 0.15)).normalize();
            feather(start, dir, f, d, len * (0.24 + 0.36 * t) * lengthScale, len * width, alpha, base, tip);
        }
    }

    private static void feather(Vec3 start, Vec3 dir, Vec3 normal, Vec3 bend, double length, double width,
                                float alpha, int base, int tip) {
        Vec3 side = dir.cross(normal).normalize();
        Vec3 prev = start;
        double prevHalf = width * Math.sin(Math.PI * 0.14);
        int prevColor = base;
        for (int j = 1; j <= 5; j++) {
            double u = j / 5.0;
            Vec3 next = start.add(dir.scale(length * u)).add(bend.scale(length * 0.1 * u * u));
            double half = width * Math.sin(Math.PI * (0.14 + 0.84 * u));
            int color = mix(base, tip, u * u);
            for (int s = -1; s <= 1; s += 2) {   // bright shaft, shaded edges
                v(prev, prevColor, alpha);
                v(prev.add(side.scale(prevHalf * s)), mix(prevColor, 0x8C7A5A, 0.35), alpha);
                v(next.add(side.scale(half * s)), mix(color, 0x8C7A5A, 0.35), alpha);
                v(next, color, alpha);
            }
            prev = next;
            prevHalf = half;
            prevColor = color;
        }
    }

    private static int mix(int a, int b, double t) {
        int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255);
        int g = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255);
        int bl = (int) Mth.lerp(t, a & 255, b & 255);
        return r << 16 | g << 8 | bl;
    }

    // ---------- the eye in the sky ----------
    private static final double EYE_W = 19, EYE_H = 8.5;

    private static double top(double x, double open) {
        return EYE_H * open * Math.pow(Math.max(0, 1 - x * x), 0.8);
    }

    private static double bottom(double x, double open) {
        return -EYE_H * 0.85 * open * Math.max(0, 1 - x * x);
    }

    private static void eye(Entity caster, ClientState.Cast cast, float age, float pt, boolean glowPass) {
        float open = ease((age - Timing.EYE) / 32) * (1 - ease((age - 182) / 16));
        float alpha = ease((age - Timing.EYE + 8) / 12) * (1 - ease((age - 188) / 12));
        if (alpha <= 0.01f) return;
        Vec3 f = forward(cast.yaw()), r = right(cast.yaw());
        Vec3 c = caster.getPosition(pt).subtract(f.scale(36)).add(0, 26, 0);
        if (!glowPass) {
            shape(c, r, EYE_W * 1.14, 1, 1.25, open, 0x0A0312, alpha * 0.9f);
            shape(c.add(f.scale(0.1)), r, EYE_W, 1, 1, open, 0xFFF1D0, alpha);
            double iris = EYE_H * 0.78;
            disc(c.add(f.scale(0.2)), r, iris, iris, open, 0xE87400, alpha);
            disc(c.add(f.scale(0.3)), r, iris * 0.72, iris * 0.72, open, 0xFFC928, alpha);
            disc(c.add(f.scale(0.4)), r, iris * 0.18, iris * 0.82, open, 0x050005, alpha);
            disc(c.add(f.scale(0.5)).add(r.scale(1.8)).add(0, 2.2 * open, 0), r, 0.7, 0.7, open, WHITE, alpha);
            return;
        }
        Vec3 front = c.add(f.scale(0.6));
        for (int i = 0; i < 32; i++) {
            double x0 = -1 + i / 16.0, x1 = -1 + (i + 1) / 16.0;
            glow(front.add(r.scale(x0 * EYE_W)).add(0, top(x0, open), 0), front.add(r.scale(x1 * EYE_W)).add(0, top(x1, open), 0), f, 0.3, alpha);
            glow(front.add(r.scale(x0 * EYE_W)).add(0, bottom(x0, open), 0), front.add(r.scale(x1 * EYE_W)).add(0, bottom(x1, open), 0), f, 0.3, alpha);
        }
        for (int i = 0; i <= 16; i++) {   // lashes of light
            double x = -0.92 + i * 0.115;
            double reach = 3 + 2 * Math.sin(age * 0.18 + i * 1.7);
            Vec3 up = front.add(r.scale(x * EYE_W)).add(0, top(x, open) + 0.8, 0);
            Vec3 dn = front.add(r.scale(x * EYE_W)).add(0, bottom(x, open) - 0.8, 0);
            glow(up, up.add(r.scale(x * reach)).add(0, reach, 0), f, 0.16, alpha * open);
            glow(dn, dn.add(r.scale(x * reach * 0.6)).add(0, -reach * 0.6, 0), f, 0.12, alpha * open);
        }
        if (open > 0.85f) {
            arc(front, r, Y, 4.6, 0.12, age * 0.04, TAU, alpha);
            polygon(front, r, Y, 6.2, 3, -age * 0.03, 0.08, alpha * 0.8f);
        }
        polygon(front.add(0, EYE_H + 6, 0), r, Y, 2.2, 4, Math.PI / 2, 0.2, alpha);
    }

    private static void shape(Vec3 c, Vec3 r, double width, double sx, double sy, double open, int color, float alpha) {
        for (int i = 0; i < 48; i++) {
            double x0 = -1 + i / 24.0, x1 = -1 + (i + 1) / 24.0;
            Vec3 a = c.add(r.scale(x0 * width * sx)), b = c.add(r.scale(x1 * width * sx));
            quad(a.add(0, top(x0, open) * sy, 0), b.add(0, top(x1, open) * sy, 0),
                    b.add(0, bottom(x1, open) * sy, 0), a.add(0, bottom(x0, open) * sy, 0), color, alpha);
        }
    }

    /** Ellipse clipped by the eyelids. */
    private static void disc(Vec3 c, Vec3 r, double rx, double ry, double open, int color, float alpha) {
        for (int i = 0; i < 24; i++) {
            double x0 = -rx + rx * i / 12.0, x1 = -rx + rx * (i + 1) / 12.0;
            double y0 = ry * Math.sqrt(Math.max(0, 1 - x0 * x0 / (rx * rx)));
            double y1 = ry * Math.sqrt(Math.max(0, 1 - x1 * x1 / (rx * rx)));
            Vec3 a = c.add(r.scale(x0)), b = c.add(r.scale(x1));
            quad(a.add(0, Math.min(y0, top(x0 / EYE_W, open)), 0), b.add(0, Math.min(y1, top(x1 / EYE_W, open)), 0),
                    b.add(0, Math.max(-y1, bottom(x1 / EYE_W, open)), 0), a.add(0, Math.max(-y0, bottom(x0 / EYE_W, open)), 0),
                    color, alpha);
        }
    }

    // ---------- square beam ----------
    private static void beam(Minecraft mc, Entity e, float age, float pt) {
        Vec3 eye = e.getEyePosition(pt), look = e.getViewVector(pt);
        Vec3 r = look.cross(Y);
        r = r.lengthSqr() < 1.0e-4 ? X : r.normalize();
        Vec3 u = r.cross(look).normalize();
        Vec3 start = eye.add(look.scale(1.2)).add(r.scale(0.42)).subtract(u.scale(0.34));
        double spin = age * 0.28;

        if (age < Timing.BEAM_FIRE) {
            float k = ease(age / Timing.BEAM_FIRE);
            cube(start, 0.03 + 0.1 * k, spin * 2, WHITE, 0.9f);
            cube(start, 0.06 + 0.17 * k, -spin, GOLD, 0.4f);
            for (int i = 0; i < 6; i++) {
                Vec3 p = at(start, r, u, (1 - k) * 0.9 + 0.2, spin + TAU * i / 6);
                cube(p, 0.035, spin * 3, PALE, k);
            }
            polygon(start, r, u, 0.9 - 0.55 * k, 4, -spin, 0.025, k);
            return;
        }
        float grow = ease((age - Timing.BEAM_FIRE) / 4) * (1 - ease((age - Timing.BEAM_STOP) / 9));
        if (grow <= 0.01f) return;
        Vec3 end = eye.add(look.scale(Timing.BEAM_RANGE));
        HitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        if (hit.getType() != HitResult.Type.MISS) end = hit.getLocation();
        Vec3 tip = start.add(end.subtract(start).scale(Math.min(1, (age - Timing.BEAM_FIRE) / 2.5)));
        Vec3 ax = r.scale(Math.cos(spin)).add(u.scale(Math.sin(spin)));
        Vec3 ay = u.scale(Math.cos(spin)).subtract(r.scale(Math.sin(spin)));
        prism(start, tip, ax, ay, 0.09 * grow, WHITE, 0.95f);
        prism(start, tip, ax, ay, 0.2 * grow, GOLD, 0.35f);
        prism(start, tip, ay, ax, 0.36 * grow, AMBER, 0.12f);

        double length = tip.distanceTo(start);
        Vec3 dir = tip.subtract(start).normalize();
        for (double d = (age * 2.5) % 3; d < length; d += 3) {
            polygon(start.add(dir.scale(d)), r, u, 0.75 * grow, 4, -spin + d * 0.3, 0.045, grow * 0.85f);
        }
        cube(tip, 0.45 * grow, spin * 2, WHITE, 0.8f);
        cube(tip, 1.0 * grow, -spin, GOLD, 0.22f);
        for (int i = 0; i < 8; i++) {
            double travel = ((age * 0.18 + i * 0.13) % 1);
            Vec3 p = at(tip, r, u, travel * 2.2, spin + TAU * i / 8);
            cube(p, 0.14 * (1 - travel), spin * 3, PALE, grow * (float) (1 - travel));
        }
        polygon(start, r, u, 0.5 * grow, 4, spin * 1.5, 0.04, grow);
    }

    // ---------- "erased from existence" ----------
    private static void erase(Net.Box box, float age) {
        float k = age / 24f;
        if (k >= 1) return;
        double h = box.height(), w = box.width();
        Vec3 c = new Vec3(box.x(), box.y() + h / 2, box.z());
        double hw = w / 2 * (1 - k * k), hh = h / 2 * (1 + k);
        for (int a = -1; a <= 1; a += 2) {
            for (int b = -1; b <= 1; b += 2) {
                prism(c.add(a * hw, -hh, b * hw), c.add(a * hw, hh, b * hw), X, Z, 0.025, WHITE, 1 - k);
                prism(c.add(-hw, a * hh, b * hw), c.add(hw, a * hh, b * hw), Y, Z, 0.025, PALE, 1 - k);
                prism(c.add(a * hw, b * hh, -hw), c.add(a * hw, b * hh, hw), X, Y, 0.025, PALE, 1 - k);
            }
        }
        Random random = new Random(Double.hashCode(box.x() + box.z()));
        for (int i = 0; i < 16; i++) {
            Vec3 p = c.add((random.nextDouble() - 0.5) * w * (1 + k), (random.nextDouble() - 0.5) * h + k * (1 + random.nextDouble() * 2.5),
                    (random.nextDouble() - 0.5) * w * (1 + k));
            cube(p, 0.09 * (1 - k), age * 0.3 + i, i % 3 == 0 ? GOLD : WHITE, 1 - k);
        }
        prism(c.add(0, -hh, 0), c.add(0, hh + k * 8, 0), X, Z, w * 0.2 * (1 - k), PALE, 0.35f * (1 - k));
    }
}
