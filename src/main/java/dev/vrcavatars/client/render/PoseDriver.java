package dev.vrcavatars.client.render;

import dev.vrcavatars.core.anim.HumanPose;
import dev.vrcavatars.core.model.HumanBone;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.joml.Quaternionf;

/** Translates what a Minecraft player is doing into a humanoid pose. Angles in radians; X tips forward, Y turns left, Z tips right. */
final class PoseDriver {
    private static void pre(HumanPose p, HumanBone b, float x, float y, float z) {
        p.get(b).premul(new Quaternionf().rotationZYX(z, y, x));
    }

    /** Direction of the body. On an animal it follows the animal, and turns along once the head has gone too far; as in vanilla. */
    static float bodyYaw(AbstractClientPlayer e, float pt) {
        if (!(e.isPassenger() && e.getVehicle() instanceof net.minecraft.world.entity.LivingEntity v && v.shouldRiderSit())) return Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        float head = Mth.rotLerp(pt, e.yHeadRotO, e.yHeadRot), turn = Mth.clamp(Mth.wrapDegrees(head - Mth.rotLerp(pt, v.yBodyRotO, v.yBodyRot)), -85, 85);
        float body = head - turn;
        return turn * turn > 2500 ? body + turn * 0.2f : body;
    }

    static void drive(HumanPose p, AbstractClientPlayer e, float pt, float hipHeight, boolean walks, boolean jumps) {
        p.relax();
        float speed = walks ? Math.min(1, e.walkAnimation.speed(pt)) : 0, phase = e.walkAnimation.position(pt) * 0.6662f;
        float age = e.tickCount + pt;
        Pose pose = e.getPose();
        float swim = e.getSwimAmount(pt);
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(pt, e.yHeadRotO, e.yHeadRot) - bodyYaw(e, pt)) * Mth.DEG_TO_RAD;
        float headPitch = Mth.lerp(pt, e.xRotO, e.getXRot()) * Mth.DEG_TO_RAD;
        boolean riding = e.isPassenger() && e.getVehicle() != null && e.getVehicle().shouldRiderSit();
        boolean flying = pose == Pose.FALL_FLYING, sleeping = pose == Pose.SLEEPING;

        // breathing
        pre(p, HumanBone.CHEST, Mth.sin(age * 0.067f) * 0.012f, 0, 0);
        pre(p, HumanBone.LEFT_UPPER_ARM, 0, 0, Mth.cos(age * 0.09f) * 0.02f);
        pre(p, HumanBone.RIGHT_UPPER_ARM, 0, 0, -Mth.cos(age * 0.09f) * 0.02f);

        if (sleeping) {
            pre(p, HumanBone.HIPS, -Mth.HALF_PI, 0, 0);
            p.offset.y = -hipHeight + 0.12f;
            return;
        }
        if (riding) {
            for (HumanBone[] l : LEGS) {
                float s = l == LEGS[0] ? 1 : -1;
                pre(p, l[0], -1.45f, 0, 0.28f * s);
                pre(p, l[1], 1.4f, 0, 0);
            }
            p.offset.y = 0.68f - hipHeight;
            speed = 0;
        } else if (swim > 0 || flying) {
            float f = flying ? Mth.clamp((e.getFallFlyingTicks() + pt) * (e.getFallFlyingTicks() + pt) / 100f, 0, 1) : swim;
            float tip = flying ? Mth.HALF_PI + headPitch : e.isInWater() ? Mth.HALF_PI + headPitch : Mth.HALF_PI;
            pre(p, HumanBone.HIPS, tip * f, 0, 0);
            p.offset.y = (0.3f - hipHeight) * f;
            p.offset.z = -hipHeight * 0.55f * f;
            pre(p, HumanBone.HEAD, -Math.min(tip, 1.3f) * f * 0.55f, 0, 0);
            pre(p, HumanBone.NECK, -Math.min(tip, 1.3f) * f * 0.35f, 0, 0);
            float kick = flying ? 0 : Mth.sin(phase * 0.9f) * 0.45f * f;
            pre(p, HumanBone.LEFT_UPPER_LEG, kick, 0, 0);
            pre(p, HumanBone.RIGHT_UPPER_LEG, -kick, 0, 0);
            pre(p, HumanBone.LEFT_LOWER_LEG, Math.max(0, kick), 0, 0);
            pre(p, HumanBone.RIGHT_LOWER_LEG, Math.max(0, -kick), 0, 0);
            for (HumanBone[] l : LEGS) pre(p, l[2], 0.7f * f, 0, 0);
            if (!flying) {
                float s = (Mth.sin(phase * 0.6f) * 0.5f + 0.5f) * f;
                pre(p, HumanBone.LEFT_UPPER_ARM, 0, 0, s * 2.3f);
                pre(p, HumanBone.RIGHT_UPPER_ARM, 0, 0, -s * 2.3f);
            } else {
                pre(p, HumanBone.LEFT_UPPER_ARM, 0, 0, 0.5f * f);
                pre(p, HumanBone.RIGHT_UPPER_ARM, 0, 0, -0.5f * f);
            }
            headYaw *= 1 - 0.5f * f;
            headPitch = 0;
        } else {
            boolean ground = e.onGround();
            float run = e.isSprinting() ? 1.15f : 0.85f, a = speed * run;
            for (int i = 0; i < 2; i++) {
                float ph = phase + (i == 0 ? Mth.PI : 0), s = i == 0 ? 1 : -1;
                // the leg that travels forward bends its knee, the standing one stays nearly straight
                float swing = Mth.cos(ph) * 0.72f * a, lift = Math.max(0, Mth.sin(ph)) * 1.15f * a;
                pre(p, LEGS[i][0], swing - lift * 0.45f, 0, 0);
                pre(p, LEGS[i][1], lift + 0.06f * a, 0, 0);
                pre(p, LEGS[i][2], -0.25f * swing, 0, 0);
                pre(p, ARMS[i][0], -Mth.cos(ph) * 0.62f * a, 0, 0);
                pre(p, ARMS[i][1], 0, -s * (0.15f + 0.7f * a * (e.isSprinting() ? 1.3f : 0.5f)), 0);
            }
            pre(p, HumanBone.SPINE, 0.1f * a * run, Mth.cos(phase) * 0.08f * a, 0);
            if (pose == Pose.CROUCHING) {
                for (int i = 0; i < 2; i++) {
                    pre(p, LEGS[i][0], -0.85f, 0, i == 0 ? 0.08f : -0.08f);
                    pre(p, LEGS[i][1], 1.25f, 0, 0);
                    pre(p, LEGS[i][2], -0.45f, 0, 0);
                }
                pre(p, HumanBone.SPINE, 0.32f, 0, 0);
                pre(p, HumanBone.CHEST, 0.14f, 0, 0);
                pre(p, HumanBone.NECK, -0.4f, 0, 0);
            } else if (jumps && !ground && !e.onClimbable() && !e.getAbilities().flying) {
                float up = Mth.clamp((float) e.getDeltaMovement().y * 1.5f, -0.6f, 0.6f);
                pre(p, HumanBone.LEFT_UPPER_LEG, -0.35f - up * 0.3f, 0, 0);
                pre(p, HumanBone.LEFT_LOWER_LEG, 0.6f, 0, 0);
                pre(p, HumanBone.RIGHT_LOWER_LEG, 0.35f, 0, 0);
                pre(p, HumanBone.LEFT_UPPER_ARM, 0, 0, 0.3f - up * 0.4f);
                pre(p, HumanBone.RIGHT_UPPER_ARM, 0, 0, -0.3f + up * 0.4f);
            }
            if (e.onClimbable() && !ground) for (int i = 0; i < 2; i++) {
                float c = Mth.sin((float) e.getY() * 4 + i * Mth.PI);
                pre(p, ARMS[i][0], -2.2f + c * 0.4f, 0, 0);
                pre(p, LEGS[i][0], -0.7f - c * 0.4f, 0, 0);
                pre(p, LEGS[i][1], 1.1f + c * 0.3f, 0, 0);
            }
            p.ground = ground || pose == Pose.CROUCHING;
        }

        pre(p, HumanBone.NECK, headPitch * 0.35f, -headYaw * 0.4f, 0);
        pre(p, HumanBone.HEAD, headPitch * 0.6f, -headYaw * 0.55f, 0);
        items(p, e, pt, headPitch, headYaw);
    }

    private static final HumanBone[][] LEGS = {{HumanBone.LEFT_UPPER_LEG, HumanBone.LEFT_LOWER_LEG, HumanBone.LEFT_FOOT}, {HumanBone.RIGHT_UPPER_LEG, HumanBone.RIGHT_LOWER_LEG, HumanBone.RIGHT_FOOT}};
    private static final HumanBone[][] ARMS = {{HumanBone.LEFT_UPPER_ARM, HumanBone.LEFT_LOWER_ARM, HumanBone.LEFT_HAND}, {HumanBone.RIGHT_UPPER_ARM, HumanBone.RIGHT_LOWER_ARM, HumanBone.RIGHT_HAND}};

    private static void items(HumanPose p, AbstractClientPlayer e, float pt, float pitch, float yaw) {
        int main = e.getMainArm() == HumanoidArm.LEFT ? 0 : 1;
        boolean two = false;
        for (int h = 0; h < 2; h++) {
            InteractionHand hand = h == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack stack = e.getItemInHand(hand);
            int arm = h == 0 ? main : 1 - main;
            float s = arm == 0 ? 1 : -1;
            if (stack.isEmpty() || two) continue;
            grip(p, arm);
            boolean using = e.isUsingItem() && e.getUsedItemHand() == hand;
            UseAnim use = using ? stack.getUseAnimation() : UseAnim.NONE;
            if (use == UseAnim.BOW || use == UseAnim.CROSSBOW || (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack))) {
                for (int i = 0; i < 2; i++) {
                    float q = i == 0 ? 1 : -1;
                    p.get(ARMS[i][0]).rotationZ(-Mth.HALF_PI * q);
                    pre(p, ARMS[i][0], pitch - Mth.HALF_PI, -yaw + (i == arm ? 0.1f : -0.55f) * -q, 0);
                }
                p.get(ARMS[1 - arm][1]).rotationY((arm == 1 ? -1 : 1) * 0.3f);
                p.get(ARMS[arm][1]).rotationY(-s * 0.9f);
                two = true;
            } else if (use == UseAnim.BLOCK) {
                p.get(ARMS[arm][0]).rotationZ(-1.35f * s);
                pre(p, ARMS[arm][0], -0.95f, -s * 0.35f, 0);
                p.get(ARMS[arm][1]).rotationY(-s * 0.9f);
            } else if (use == UseAnim.EAT || use == UseAnim.DRINK) {
                float bob = Mth.abs(Mth.sin((e.tickCount + pt) * 0.9f)) * 0.08f;
                p.get(ARMS[arm][0]).rotationZ(-1.3f * s);
                pre(p, ARMS[arm][0], -0.95f - bob, -s * 0.35f, 0);
                p.get(ARMS[arm][1]).rotationY(-s * 2.0f);
            } else if (use == UseAnim.SPEAR) {
                p.get(ARMS[arm][0]).rotationZ(-Mth.HALF_PI * s);
                pre(p, ARMS[arm][0], -2.8f, 0, 0);
            } else {
                pre(p, ARMS[arm][0], -0.18f, 0, 0);
                p.get(ARMS[arm][1]).premul(new Quaternionf().rotationY(-s * 0.55f));
            }
        }
        float at = e.getAttackAnim(pt);
        if (at > 0) {
            int arm = e.swingingArm == InteractionHand.OFF_HAND ? 1 - main : main;
            float s = arm == 0 ? 1 : -1, f = Mth.sin(Mth.sqrt(at) * Mth.PI), g = Mth.sin(at * Mth.PI);
            pre(p, HumanBone.CHEST, 0, s * -0.25f * Mth.sin(Mth.sqrt(at) * Mth.TWO_PI), 0);
            pre(p, ARMS[arm][0], -1.35f * f - 0.3f * g, -s * 0.3f * g, 0);
        }
    }

    static void grip(HumanPose p, int arm) {
        String side = arm == 0 ? "Left " : "Right ";
        for (HumanBone b : HumanBone.ALL) if (b.ordinal() >= HumanBone.L_THUMB1.ordinal() && b.unity.startsWith(side) && !b.unity.contains("Thumb"))
            p.get(b).rotationZ(arm == 0 ? -1.15f : 1.15f);
    }

    private PoseDriver() {
    }
}
