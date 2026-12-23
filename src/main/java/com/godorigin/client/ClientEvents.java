package com.godorigin.client;

import com.godorigin.GodOrigin;
import com.godorigin.Timing;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;

import static com.godorigin.Timing.ease;

@Mod.EventBusSubscriber(modid = GodOrigin.ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static Marker camera;
    private static CameraType previousView;

    // camera path: tick, forward, right, up, look-forward, look-up (relative to the caster)
    private static final double[][] PATH = {
            {0, 6, 0, 2.0, 0, 1.5},
            {24, 2.3, 0.9, 2.0, 0, 1.65},
            {42, 3.5, -1.6, 0.9, 0, 3.0},
            {64, 17, -6, 1.4, 0, 19},
            {84, 12, 3, 4.0, 0, 4.0},
            {106, 10, -3, 3.4, 0, 4.0},
            {128, 17, 0, 1.6, -18, 15},
            {148, 20, 0, 2.2, -18, 16},
            {162, 24, 9, 9, 0, 7},
            {184, 12, 5, 5, 0, 3},
            {200, 5, 0, 2.2, 0, 1.6}
    };

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null || mc.isPaused()) return;
        ClientState.tick(mc.level);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stopCutscene();
        ClientState.clear();
    }

    private static ClientState.Cast ownCast() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? null : ClientState.ULTS.get(player.getId());
    }

    private static double spline(int column, double t) {
        int i = 0;
        while (i < PATH.length - 2 && t >= PATH[i + 1][0]) i++;
        double p0 = PATH[Math.max(i - 1, 0)][column], p1 = PATH[i][column];
        double p2 = PATH[i + 1][column], p3 = PATH[Math.min(i + 2, PATH.length - 1)][column];
        double s = Math.max(0, Math.min(1, (t - PATH[i][0]) / (PATH[i + 1][0] - PATH[i][0])));
        return 0.5 * (2 * p1 + (p2 - p0) * s + (2 * p0 - 5 * p1 + 4 * p2 - p3) * s * s + (3 * p1 - p0 - 3 * p2 + p3) * s * s * s);
    }

    @SubscribeEvent
    public static void cutscene(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        ClientState.Cast cast = ownCast();
        if (mc.level == null || cast == null || !mc.player.isAlive()) {
            stopCutscene();
            return;
        }
        float age = ClientState.age(cast.start(), mc.isPaused() ? 0 : event.renderTickTime);
        if (age >= Timing.END) {
            stopCutscene();
            return;
        }
        if (camera == null || camera.level() != mc.level) {
            if (previousView == null) previousView = mc.options.getCameraType();
            camera = new Marker(EntityType.MARKER, mc.level);
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        LocalPlayer player = mc.player;
        float yaw = cast.yaw();
        player.setYRot(yaw);
        player.setXRot(0);
        player.yRotO = yaw;
        player.xRotO = 0;
        player.yBodyRot = player.yBodyRotO = yaw;
        player.yHeadRot = player.yHeadRotO = yaw;
        // movement input is not refreshed while the camera is detached, so hold the caster still
        player.xxa = 0;
        player.zza = 0;
        player.setJumping(false);
        player.setSprinting(false);
        player.setDeltaMovement(Vec3.ZERO);

        double a = Math.toRadians(yaw);
        Vec3 f = new Vec3(-Math.sin(a), 0, Math.cos(a));
        Vec3 r = new Vec3(-Math.cos(a), 0, -Math.sin(a));
        Vec3 base = player.getPosition(event.renderTickTime);
        double lift = Timing.lift(age);
        Vec3 anchor = base.add(0, 1.5 + lift, 0);
        Vec3 pos = base.add(f.scale(spline(1, age))).add(r.scale(spline(2, age))).add(0, spline(3, age) + lift, 0);
        HitResult hit = mc.level.clip(new ClipContext(anchor, pos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.MISS) {
            pos = hit.getLocation().add(anchor.subtract(hit.getLocation()).normalize().scale(0.3));
        }
        Vec3 d = base.add(f.scale(spline(4, age))).add(0, spline(5, age) + lift, 0).subtract(pos);
        float camYaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float camPitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));

        camera.setPos(pos.x, pos.y, pos.z);
        camera.xo = camera.xOld = pos.x;
        camera.yo = camera.yOld = pos.y;
        camera.zo = camera.zOld = pos.z;
        camera.setYRot(camYaw);
        camera.setXRot(camPitch);
        camera.yRotO = camYaw;
        camera.xRotO = camPitch;
        if (mc.getCameraEntity() != camera) mc.setCameraEntity(camera);
    }

    private static void stopCutscene() {
        if (camera == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (previousView != null) mc.options.setCameraType(previousView);
        camera = null;
        previousView = null;
    }

    @SubscribeEvent
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        ClientState.Cast cast = ownCast();
        if (cast == null) return;
        float age = ClientState.age(cast.start(), (float) event.getPartialTick());
        if (age >= Timing.ERASE && age < Timing.ERASE + 20) {
            float power = 1 - (age - Timing.ERASE) / 20f;
            event.setRoll(event.getRoll() + (float) Math.sin(age * 2.7) * 3 * power);
            event.setPitch(event.getPitch() + (float) Math.sin(age * 3.9) * 1.5f * power);
        }
    }

    @SubscribeEvent
    public static void interaction(InputEvent.InteractionKeyMappingTriggered event) {
        if (ownCast() != null) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (ownCast() != null) {
            event.setCanceled(true);
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        Integer beam = player == null ? null : ClientState.BEAMS.get(player.getId());
        if (beam != null && event.getHand() == InteractionHand.MAIN_HAND) {
            float age = ClientState.age(beam, event.getPartialTick());
            float w = ease(age / 6) * (1 - ease((age - Timing.BEAM_STOP) / 10));
            event.getPoseStack().translate(-0.22 * w, 0.14 * w, -0.25 * w);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void liftPre(RenderPlayerEvent.Pre event) {
        ClientState.Cast cast = ClientState.ULTS.get(event.getEntity().getId());
        event.getPoseStack().pushPose();
        if (cast != null) {
            event.getPoseStack().translate(0, Timing.lift(ClientState.age(cast.start(), event.getPartialTick())), 0);
        }
    }

    @SubscribeEvent
    public static void liftPost(RenderPlayerEvent.Post event) {
        event.getPoseStack().popPose();
    }

    @SubscribeEvent
    public static void hideVanillaHud(RenderGuiOverlayEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        ResourceLocation id = event.getOverlay().id();
        if (ownCast() != null) {
            if (id.getNamespace().equals("minecraft")) event.setCanceled(true);
        } else if (ClientState.GODS.contains(player.getId())
                && (id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
                || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.AIR_LEVEL.id()))) {
            event.setCanceled(true);
        }
    }

    // ---------- HUD ----------
    private static final String[] HEART = {
            "..XXX...XXX..",
            ".X###X.X###X.",
            "X#####X#####X",
            "X###########X",
            "X###########X",
            "X###########X",
            ".X#########X.",
            "..X#######X..",
            "...X#####X...",
            "....X###X....",
            ".....X#X.....",
            "......X......"
    };
    private static final String[] INFINITY = {
            ".XX...XX.",
            "X..X.X..X",
            "X...X...X",
            "X..X.X..X",
            ".XX...XX."
    };

    static void hud(ForgeGui gui, GuiGraphics g, float pt, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientState.Cast cast = ownCast();
        if (cast != null) {
            float age = ClientState.age(cast.start(), pt);
            int bar = (int) (height * 0.11 * ease(age / 12) * (1 - ease((age - 186) / 14)));
            g.fill(0, 0, width, bar, 0xFF000000);
            g.fill(0, height - bar, width, height, 0xFF000000);
            if (age >= Timing.ERASE - 2 && age < Timing.ERASE + 26) {
                float flash = ease((age - Timing.ERASE + 2) / 2) * (1 - ease((age - Timing.ERASE) / 26));
                g.fill(0, 0, width, height, (int) (flash * 240) << 24 | 0xFFF8E0);
            }
            float title = ease((age - Timing.WINGS - 16) / 12) * (1 - ease((age - Timing.EYE + 6) / 10));
            if (title > 0.05f) {
                g.pose().pushPose();
                g.pose().translate(width / 2f, height - bar - 30, 0);
                g.pose().scale(3, 3, 1);
                g.drawCenteredString(mc.font, "✦ G O D ✦", 0, 0, (int) (title * 255) << 24 | 0xFFDD77);
                g.pose().popPose();
            }
            return;
        }
        if (!ClientState.GODS.contains(mc.player.getId()) || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;

        float pulse = 0.5f + 0.5f * (float) Math.sin((ClientState.ticks + pt) * 0.15);
        g.pose().pushPose();
        g.pose().translate(width / 2f - 91, height - 45, 0);
        g.pose().scale(1.35f, 1.35f, 1);
        int glow = (int) (40 + 70 * pulse) << 24 | 0xFFD050;
        for (int y = 0; y < HEART.length; y++) {
            for (int x = 0; x < HEART[y].length(); x++) {
                char c = HEART[y].charAt(x);
                if (c == 'X') g.fill(x - 1, y - 1, x + 2, y + 2, glow);
            }
        }
        for (int y = 0; y < HEART.length; y++) {
            for (int x = 0; x < HEART[y].length(); x++) {
                char c = HEART[y].charAt(x);
                if (c == 'X') g.fill(x, y, x + 1, y + 1, 0xFF4A1500);
                if (c == '#') g.fill(x, y, x + 1, y + 1, y < 4 ? 0xFFFF4D5E : y < 7 ? 0xFFE8203A : 0xFFB4102A);
            }
        }
        int shine = (int) ((ClientState.ticks + pt) * 0.6) % 30;
        for (int y = 0; y < INFINITY.length; y++) {
            for (int x = 0; x < INFINITY[y].length(); x++) {
                if (INFINITY[y].charAt(x) == 'X') {
                    g.fill(x + 2, y + 3, x + 3, y + 4, Math.abs(x + y - shine) < 2 ? 0xFFFFFFFF : 0xFFFFE27A);
                }
            }
        }
        g.pose().popPose();
    }

    // ---------- setup ----------
    @Mod.EventBusSubscriber(modid = GodOrigin.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("hud", ClientEvents::hud);
        }

        @SubscribeEvent
        public static void layers(EntityRenderersEvent.AddLayers event) {
            for (String skin : event.getSkins()) {
                Object renderer = event.getSkin(skin);
                if (renderer == null) continue;
                boolean slim = skin.equals("slim");
                GodPlayerModel model = new GodPlayerModel(Minecraft.getInstance().getEntityModels()
                        .bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
                swapModel(renderer, model);
            }
        }

        // Looks the field up by type, so it works with both development and release names.
        private static void swapModel(Object renderer, EntityModel<?> model) {
            for (Field field : LivingEntityRenderer.class.getDeclaredFields()) {
                if (EntityModel.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                        field.set(renderer, model);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Could not install the GOD player model", e);
                    }
                    return;
                }
            }
        }
    }
}
