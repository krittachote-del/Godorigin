package com.godorigin.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Tiny immediate-mode 3D drawing kit: coloured quads only, no textures, no particles. */
final class Draw {
    static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);
    static final int WHITE = 0xFFFFFF, PALE = 0xFFF3C4, GOLD = 0xFFC240, AMBER = 0xFF8A00;
    static final double TAU = Math.PI * 2;

    private static BufferBuilder buf;
    private static Matrix4f matrix;
    private static Vec3 camera;

    static void setup(Matrix4f m, Vec3 cam) {
        matrix = m;
        camera = cam;
    }

    static void begin(boolean additive, boolean depthWrite) {
        RenderSystem.enableBlend();
        if (additive) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        else RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(depthWrite);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    static void end() {
        Tesselator.getInstance().end();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    static void v(Vec3 p, int rgb, float a) {
        buf.vertex(matrix, (float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z))
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, (int) (Math.max(0, Math.min(1, a)) * 255))
                .endVertex();
    }

    static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        v(a, rgb, alpha);
        v(b, rgb, alpha);
        v(c, rgb, alpha);
        v(d, rgb, alpha);
    }

    static Vec3 at(Vec3 c, Vec3 u, Vec3 w, double r, double angle) {
        return c.add(u.scale(Math.cos(angle) * r)).add(w.scale(Math.sin(angle) * r));
    }

    static void line(Vec3 a, Vec3 b, Vec3 normal, double width, int rgb, float alpha) {
        Vec3 side = b.subtract(a).cross(normal).normalize().scale(width / 2);
        quad(a.add(side), b.add(side), b.subtract(side), a.subtract(side), rgb, alpha);
    }

    /** Bright core plus soft halo. */
    static void glow(Vec3 a, Vec3 b, Vec3 normal, double width, float alpha) {
        line(a, b, normal, width * 4, GOLD, alpha * 0.16f);
        line(a, b, normal, width, PALE, alpha);
    }

    static void arc(Vec3 c, Vec3 u, Vec3 w, double r, double width, double rotation, double sweep, float alpha) {
        if (r <= 0.01 || sweep <= 0.01) return;
        Vec3 n = u.cross(w);
        int steps = Math.max(8, (int) (sweep / TAU * 72));
        Vec3 prev = at(c, u, w, r, rotation);
        for (int i = 1; i <= steps; i++) {
            Vec3 next = at(c, u, w, r, rotation + sweep * i / steps);
            glow(prev, next, n, width, alpha);
            prev = next;
        }
    }

    static void polygon(Vec3 c, Vec3 u, Vec3 w, double r, int sides, double rotation, double width, float alpha) {
        Vec3 n = u.cross(w);
        for (int i = 0; i < sides; i++) {
            glow(at(c, u, w, r, rotation + TAU * i / sides), at(c, u, w, r, rotation + TAU * (i + 1) / sides), n, width, alpha);
        }
    }

    /** Square tube from a to b with cross-section axes r and u. */
    static void prism(Vec3 a, Vec3 b, Vec3 r, Vec3 u, double half, int rgb, float alpha) {
        Vec3[] k = {r.add(u).scale(half), u.subtract(r).scale(half), r.add(u).scale(-half), r.subtract(u).scale(half)};
        for (int i = 0; i < 4; i++) {
            Vec3 p = k[i], q = k[(i + 1) % 4];
            quad(a.add(p), a.add(q), b.add(q), b.add(p), rgb, alpha);
        }
        quad(b.add(k[0]), b.add(k[1]), b.add(k[2]), b.add(k[3]), rgb, alpha);
        quad(a.add(k[0]), a.add(k[1]), a.add(k[2]), a.add(k[3]), rgb, alpha);
    }

    static void cube(Vec3 c, double half, double spin, int rgb, float alpha) {
        Vec3 r = new Vec3(Math.cos(spin), 0, Math.sin(spin));
        Vec3 f = new Vec3(-Math.sin(spin), 0, Math.cos(spin));
        prism(c.subtract(f.scale(half)), c.add(f.scale(half)), r, Y, half, rgb, alpha);
    }
}
