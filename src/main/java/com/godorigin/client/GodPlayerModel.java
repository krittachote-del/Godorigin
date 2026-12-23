package com.godorigin.client;

import com.godorigin.Timing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;

import static com.godorigin.Timing.ease;

/** Vanilla player model plus the power-casting animations. */
public class GodPlayerModel extends PlayerModel<AbstractClientPlayer> {
    public GodPlayerModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setupAnim(AbstractClientPlayer player, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float headYaw, float headPitch) {
        super.setupAnim(player, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch);
        float pt = Minecraft.getInstance().getFrameTime();
        Integer beam = ClientState.BEAMS.get(player.getId());
        ClientState.Cast cast = ClientState.ULTS.get(player.getId());

        if (beam != null) {
            float age = ClientState.age(beam, pt);
            float w = ease(age / 6) * (1 - ease((age - Timing.BEAM_STOP) / 10));
            rightArm.xRot = Mth.lerp(w, rightArm.xRot, -Mth.HALF_PI + head.xRot);
            rightArm.yRot = Mth.lerp(w, rightArm.yRot, head.yRot - 0.05f);
            rightArm.zRot = Mth.lerp(w, rightArm.zRot, 0);
            leftArm.xRot = Mth.lerp(w, leftArm.xRot, -1.25f + head.xRot);
            leftArm.yRot = Mth.lerp(w, leftArm.yRot, 0.65f);
        }
        if (cast != null) {
            float age = ClientState.age(cast.start(), pt);
            float w = ease(age / 24) * (1 - ease((age - 180) / 18));
            float spread = ease((age - Timing.ERASE + 8) / 8);
            float arm = 0.95f + 0.7f * spread + Mth.sin(age * 0.1f) * 0.05f;
            rightArm.xRot = Mth.lerp(w, rightArm.xRot, -0.25f);
            leftArm.xRot = Mth.lerp(w, leftArm.xRot, -0.25f);
            rightArm.yRot = Mth.lerp(w, rightArm.yRot, 0);
            leftArm.yRot = Mth.lerp(w, leftArm.yRot, 0);
            rightArm.zRot = Mth.lerp(w, rightArm.zRot, arm);
            leftArm.zRot = Mth.lerp(w, leftArm.zRot, -arm);
            float lookUp = ease((age - Timing.CIRCLE) / 20) * (1 - ease((age - Timing.WINGS) / 20));
            head.xRot = Mth.lerp(lookUp, head.xRot, -0.7f);
            rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, 0.12f);
            leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, -0.18f);
        }
        hat.copyFrom(head);
        leftSleeve.copyFrom(leftArm);
        rightSleeve.copyFrom(rightArm);
        leftPants.copyFrom(leftLeg);
        rightPants.copyFrom(rightLeg);
    }
}
