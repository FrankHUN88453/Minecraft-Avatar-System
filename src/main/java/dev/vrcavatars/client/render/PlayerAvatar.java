package dev.vrcavatars.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.vrcavatars.core.anim.HumanPose;
import dev.vrcavatars.core.anim.Look;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.HumanBone;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.vr.VrBow;
import dev.vrcavatars.client.vr.VrMode;
import dev.vrcavatars.core.vr.VrPose;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;

/** An avatar worn by a player, or shown in a menu. */
public final class PlayerAvatar {
    public static final String ARMOR = "armor", PLAY = "play";

    /** Height in blocks that fits the inventory's frame, ears included. */
    private static final float FRAME = 2.05f;

    public final AvatarInstance instance;
    private Map<String, Float> values = Map.of();
    private final HumanPose target = new HumanPose(), shown = new HumanPose();
    private final float hipHeight;
    private final Vector3f eyeInHead = new Vector3f(), standingEyes;
    private long last, nextBlink, start = Util.getMillis();
    private boolean first = true;
    /** The small picture in the inventory is posed differently from the player in the world, and in VR both are on screen at once. */
    private final HumanPose menuShown = new HumanPose();
    private dev.vrcavatars.core.anim.SpringSim menuSprings;
    private long menuLast;
    private long moved;
    private double lx, ly, lz;
    private float lyaw;
    /** In VR the avatar's eyes have to be at the height of the player's; 0 otherwise. */
    private float vrScale, vrYaw;
    private final float[] armLength = {1};
    private float played = Float.NaN;
    private AvatarModel.Clip action;
    private long actionStart;
    private int frame = -1, skipped;

    /** Counts rendered frames, so that several draws in one frame share the same computation. */
    public static int currentFrame;

    public PlayerAvatar(AvatarModel m) {
        instance = new AvatarInstance(m);
        instance.rig.pose(new HumanPose(), instance.look(), 0, null, 0);
        hipHeight = instance.rig.global[m.human[HumanBone.HIPS.ordinal()]].m31();
        int head = m.human[HumanBone.HEAD.ordinal()];
        if (head >= 0) {
            Vector3f h = instance.rig.global[head].getTranslation(new Vector3f());
            new Matrix4f(instance.rig.global[head]).invert().transformPosition(h.x, m.eye, h.z + 0.08f * m.eye, eyeInHead);
        }
        standingEyes = eyes();
    }

    public void setValues(Map<String, Float> v) {
        values = Map.copyOf(v);
        instance.setValues(values);
        float p = values.getOrDefault(PLAY, 0f);
        if (!Float.isNaN(played) && p != played) {
            int i = Math.floorMod((int) p, 1000);
            if (i < instance.model.controls.size() && instance.model.controls.get(i).kind == Kind.ACTION) {
                int[] c = instance.model.controls.get(i).options.get(0).clips();
                if (c.length > 0) {
                    action = instance.model.clips.get(c[0]);
                    actionStart = Util.getMillis();
                }
            }
        }
        played = p;
    }

    public Map<String, Float> values() {
        return values;
    }

    public float scale() {
        if (vrScale > 0) return vrScale;
        return dev.vrcavatars.core.model.BodyHeight.scale(values, instance.model);
    }

    private void animate(HumanPose p, boolean still, float time) {
        for (Control c : instance.model.controls) {
            if (c.kind == Kind.POSE && still) {
                AvatarModel.Option o = Look.option(c, values.getOrDefault(c.id, 0f));
                if (o != null && o.clips().length > 0) p.muscles(instance.model.clips.get(o.clips()[0]), time, 0);
            }
        }
        for (Control c : instance.model.controls) if (c.kind == Kind.GESTURE) {
            float v = values.getOrDefault(c.id, 0f);
            if (v < 0.5f) continue;
            AvatarModel.Option o = Look.option(c, v);
            for (int k : o.clips()) p.muscles(instance.model.clips.get(k), instance.model.clips.get(k).length, c.id.equals("GestureLeft") ? 1 : 2);
        }
    }

    /** A chosen pose or dance stays on while walking, as in VRChat; only riding, sleeping and gliding interrupt it. */
    private static boolean posing(AbstractClientPlayer e) {
        return !e.isPassenger() && !e.isSleeping() && !e.isFallFlying();
    }

    /** Whether a pose, dance or similar is running. */
    public boolean animated(AbstractClientPlayer e) {
        if (!posing(e)) return false;
        for (Control c : instance.model.controls) if (c.kind == Kind.POSE) {
            AvatarModel.Option o = Look.option(c, values.getOrDefault(c.id, 0f));
            if (o != null && o.clips().length > 0) return true;
        }
        return false;
    }

    /** The lock of GoGo Loco. */
    public boolean fixed() {
        return on("Go/Stationary");
    }

    /** Whether the avatar's menu holds the player in place: the lock of GoGo Loco, or being away. */
    public boolean locked() {
        return on("Go/Stationary") || Math.abs(values.getOrDefault("VRCEmote", 0f) - 203) < 0.5f;
    }

    /** The avatar's eyes in avatar space, for the pose the rig is in. */
    private Vector3f eyes() {
        int head = instance.model.human[HumanBone.HEAD.ordinal()], l = instance.model.human[HumanBone.LEFT_EYE.ordinal()], r = instance.model.human[HumanBone.RIGHT_EYE.ordinal()];
        if (l >= 0 && r >= 0) return instance.rig.global[l].getTranslation(new Vector3f()).lerp(instance.rig.global[r].getTranslation(new Vector3f()), 0.5f);
        if (head < 0) return new Vector3f(0, instance.model.eye, 0);
        // no eye bones: a point in front of the upper head, carried along by the head bone
        return instance.rig.global[head].transformPosition(new Vector3f(eyeInHead));
    }

    /** Difference between the body's direction and a given one; for the self test. */
    public static float bodyAgainst(AbstractClientPlayer e, float yaw) {
        return Mth.wrapDegrees(PoseDriver.bodyYaw(e, 1) - yaw);
    }

    /** How far a pose has moved the eyes away from where they are when standing, in world directions. Zero without a pose. */
    public net.minecraft.world.phys.Vec3 eyeOffset(AbstractClientPlayer e, float pt) {
        if (instance.look().height == 0 && !animated(e)) return net.minecraft.world.phys.Vec3.ZERO;
        HumanPose p = new HumanPose();
        p.ground = true;
        animate(p, posing(e), (Util.getMillis() - start) / 1000f);
        instance.rig.pose(p, instance.look(), 0, null, 0);
        // in proportion to the player's own eye height, so the view also works for very large or small avatars
        Vector3f d = eyes().sub(standingEyes).mul(e.getEyeHeight() / Math.max(0.1f, standingEyes.y));
        frame = -1;
        float body = PoseDriver.bodyYaw(e, pt);
        d.rotateY(-body * Mth.DEG_TO_RAD);
        // never below the floor the player stands on
        d.y = Math.max(d.y, 0.2f - e.getEyeHeight());
        return new net.minecraft.world.phys.Vec3(d.x, d.y, d.z);
    }

    private boolean on(String key) {
        return values.getOrDefault(key, 0f) >= 0.5f;
    }

    private float blink(long now) {
        if (nextBlink == 0) nextBlink = now + 1500;
        float t = (now - nextBlink) / 75f;
        if (t > 2) nextBlink = now + 3000 + (long) (Math.random() * 3500);
        return t < 0 || t > 2 ? 0 : t < 1 ? t : 2 - t;
    }

    /** Elbow and wrist of the left arm, in blocks from the player's feet; null outside VR. */
    public Vector3f[] leftForearm() {
        int e = instance.model.human[HumanBone.LEFT_LOWER_ARM.ordinal()], h = instance.model.human[HumanBone.LEFT_HAND.ordinal()];
        if (vrScale <= 0 || e < 0 || h < 0) return null;
        return new Vector3f[]{instance.rig.global[e].getTranslation(new Vector3f()).mul(vrScale).rotateY(-vrYaw * Mth.DEG_TO_RAD), instance.rig.global[h].getTranslation(new Vector3f()).mul(vrScale).rotateY(-vrYaw * Mth.DEG_TO_RAD)};
    }

    /** How far clothing and fur reach out from the bone of the left forearm, in blocks. */
    public float sleeve() {
        return instance.thickness(HumanBone.LEFT_LOWER_ARM, HumanBone.LEFT_HAND) * scale();
    }

    private void compute(float dt, int light, int overlay, float[] mouth) {
        long now = Util.getMillis();
        // hands in VR must be exactly where they are
        if (vrScale > 0) shown.set(target);
        else shown.blend(target, first ? 1 : Math.min(1, dt * 14));
        first = false;
        float at = (now - actionStart) / 1000f;
        if (action != null && at > action.length + 0.05f) action = null;
        instance.speak(mouth, dt);
        instance.rig.pose(shown, instance.look(), (now - start) / 1000f, action, at);
        instance.springs.step(dt);
        instance.update(blink(now), light, overlay);
    }

    /** Like {@link #compute}, but with a pose, hair and tail of its own. */
    private void computeMenu(int light, int overlay, float[] mouth) {
        long now = Util.getMillis();
        // not on screen for a while: start still
        boolean fresh = menuSprings == null || now - menuLast > 400;
        if (fresh) menuSprings = new dev.vrcavatars.core.anim.SpringSim(instance.rig);
        float dt = fresh ? 0 : (now - menuLast) / 1000f;
        menuLast = now;
        menuShown.blend(target, fresh ? 1 : Math.min(1, dt * 14));
        instance.speak(mouth, dt);
        instance.rig.pose(menuShown, instance.look(), (now - start) / 1000f, null, 0);
        menuSprings.step(dt);
        instance.update(blink(now), light, overlay);
        // the shared vertices now hold this picture; the world has to compute its own again
        frame = -1;
    }

    /** How much the ends of hair and tail move per frame, in the world and in the inventory; for the self test. */
    public float[] unrest() {
        return new float[]{instance.springs.unrest(), menuSprings == null ? 0 : menuSprings.unrest()};
    }

    private float delta() {
        long now = Util.getMillis();
        float dt = last == 0 ? 0 : Math.min(0.25f, (now - last) / 1000f);
        last = now;
        return dt;
    }

    /** Draws the avatar in a menu. {@code pose} takes avatar space to the screen. */
    public void preview(Matrix4f pose, float headYaw, float headPitch) {
        target.relax();
        animate(target, true, (Util.getMillis() - start) / 1000f);
        target.get(HumanBone.HEAD).premul(new Quaternionf().rotationY(headYaw).rotateX(headPitch));
        compute(delta(), 0xf000f0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, dev.vrcavatars.client.voice.Voice.mouth());
        Vector3f[] lights = RenderSystem.shaderLightDirections.clone();
        menuLights();
        instance.draw(new Matrix4f(pose).scale(scale()), -1);
        RenderSystem.setShaderLights(lights[0], lights[1]);
    }

    private static void menuLights() {
        RenderSystem.setShaderLights(new Vector3f(0.35f, -0.7f, 0.8f).normalize(), new Vector3f(-0.6f, -0.35f, 0.6f).normalize());
    }

    /** Avatars never get quite dark, as if a weak lamp hung above them. */
    private static int lit(int light) {
        int least = Math.round(VrcClient.settings().avatarLight);
        return net.minecraft.client.renderer.LightTexture.pack(Math.max(net.minecraft.client.renderer.LightTexture.block(light), least), net.minecraft.client.renderer.LightTexture.sky(light));
    }

    /** Replaces the vanilla player model. */
    public void render(AbstractClientPlayer e, PlayerRenderer renderer, float pt, PoseStack ps, MultiBufferSource buffers, int light) {
        Vector3f size = ps.last().pose().getScale(new Vector3f());
        boolean menu = size.x > 4;
        // what Vivecraft adds for the player's height has no place in a picture
        float extra = menu ? VrMode.enlarged(e) : 1;
        VrPose vr = menu || e.isSleeping() || e.isFallFlying() || e.deathTime > 0 ? null : VrMode.pose(e, pt);
        vrScale = vr == null ? 0 : vr.height / instance.model.eye;
        vrYaw = vr == null ? 0 : vr.yaw;
        float body = vr != null ? vr.yaw : PoseDriver.bodyYaw(e, pt), s = menu ? Math.min(scale(), FRAME / instance.model.height) : scale();
        boolean inside = !dev.vrcavatars.client.mirror.Reflections.active() && VrMode.inside(e);
        ps.pushPose();
        // Vivecraft has already scaled the player to its own idea of their height
        if (vr != null) ps.scale(1 / size.x, 1 / size.y, 1 / size.z);
        if (extra != 1) ps.scale(1 / extra, 1 / extra, 1 / extra);
        if (e.isCrouching() && vr == null) ps.translate(0, 0.125, 0);
        if (e.getPose() == net.minecraft.world.entity.Pose.SLEEPING) {
            Direction d = e.getBedOrientation();
            if (d != null) {
                float eye = e.getEyeHeight(net.minecraft.world.entity.Pose.STANDING) - 0.1f;
                ps.translate(-d.getStepX() * eye, 0, -d.getStepZ() * eye);
                body = d.toYRot() + 180;
                ps.translate(d.getStepX() * 0.9, 0, d.getStepZ() * 0.9);
            }
        }
        ps.mulPose(Axis.YP.rotationDegrees(-body));
        if (e.deathTime > 0) ps.mulPose(Axis.ZP.rotationDegrees(Math.min(1, Mth.sqrt((e.deathTime + pt - 1) / 20 * 1.6f)) * 90));
        ps.scale(s, s, s);

        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        if (menu || frame != currentFrame) {
            Minecraft mc = Minecraft.getInstance();
            double far = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position());
            int every = menu || far < 32 * 32 ? 1 : far < 64 * 64 ? 2 : 4;
            if (++skipped >= every || first) {
                skipped = 0;
                PoseDriver.drive(target, e, pt, hipHeight * s, !on("Go/Locomotion"), !on("Go/JumpAndFall"));
                target.offset.div(s);
                animate(target, posing(e) && vr == null, (Util.getMillis() - start) / 1000f);
                if (vr != null) dev.vrcavatars.core.anim.VrBody.apply(instance.rig, target, instance.look(), vr, s, eyeInHead, armLength);
                double x = Mth.lerp(pt, e.xo, e.getX()), y = Mth.lerp(pt, e.yo, e.getY()), z = Mth.lerp(pt, e.zo, e.getZ());
                if (!menu) {
                    long t = System.nanoTime();
                    instance.springs.strength = VrcClient.settings().physics;
                    if (!first) instance.springs.move(new Matrix4f().scale(1 / s).rotateY(body * Mth.DEG_TO_RAD).translate((float) (lx - x), (float) (ly - y), (float) (lz - z)).rotateY(-lyaw * Mth.DEG_TO_RAD).scale(s), (t - moved) / 1e9f);
                    moved = t;
                    lx = x; ly = y; lz = z; lyaw = body;
                }
                if (menu) computeMenu(lit(light), overlay, dev.vrcavatars.client.voice.Voice.mouth(e.getUUID()));
                else compute(delta(), lit(light), overlay, dev.vrcavatars.client.voice.Voice.mouth(e.getUUID()));
            }
            if (!menu) frame = currentFrame;
        }
        if (buffers instanceof MultiBufferSource.BufferSource b) b.endLastBatch();
        Vector3f[] lights = RenderSystem.shaderLightDirections.clone();
        if (menu) menuLights();
        instance.draw(new Matrix4f(ps.last().pose()), inside ? 2 : -1);
        RenderSystem.setShaderLights(lights[0], lights[1]);

        // Vivecraft draws what the player's own hands hold, right at the controllers
        if (!inside) {
            item(e, HumanoidArm.RIGHT, s, ps, buffers, light, vr);
            item(e, HumanoidArm.LEFT, s, ps, buffers, light, vr);
        }
        ps.popPose();
        if (vr == null && values.getOrDefault(ARMOR, 0f) >= 0.5f) armor(e, renderer, pt, ps, buffers, light, body);
    }

    /** What a hand of a player in VR shows: with a bow, one hand has the bow and the other the arrow. */
    private static ItemStack held(AbstractClientPlayer e, HumanoidArm arm, VrPose v) {
        if (v == null) return e.getMainArm() == arm ? e.getMainHandItem() : e.getOffhandItem();
        boolean left = arm == HumanoidArm.LEFT;
        ItemStack mine = left == v.swapped ? e.getMainHandItem() : e.getOffhandItem();
        if (v.bow == VrPose.NO_BOW) return mine;
        boolean main = VrBow.is(e.getMainHandItem());
        if (left == v.bowLeft) return main ? e.getMainHandItem() : e.getOffhandItem();
        // on the string the arrow is part of the bow's picture
        if (v.bow == VrPose.NOCKED) return ItemStack.EMPTY;
        return new ItemStack(net.minecraft.world.item.Item.byId(v.arrow));
    }

    /** Where a hand holds things, in avatar space. */
    private Vector3f palm(boolean left) {
        int node = instance.model.human[(left ? HumanBone.LEFT_HAND : HumanBone.RIGHT_HAND).ordinal()], f = instance.model.human[(left ? HumanBone.L_MIDDLE1 : HumanBone.R_MIDDLE1).ordinal()];
        if (node < 0) return null;
        Vector3f at = instance.rig.global[node].getTranslation(new Vector3f());
        if (f >= 0) at.lerp(instance.rig.global[f].getTranslation(new Vector3f()), 0.85f);
        return at;
    }

    /** Minecraft shows blocks in other people's hands far larger than in one's own; the factor that makes both alike. */
    private static float outside(AbstractClientPlayer e, ItemStack stack, boolean vr) {
        if (!(stack.getItem() instanceof net.minecraft.world.item.BlockItem)) return 1;
        if (!vr) return 0.62f;
        boolean cube = Minecraft.getInstance().getItemRenderer().getModel(stack, e.level(), e, 0).isGui3d();
        return (cube ? 0.35f : 0.5f) * (e == Minecraft.getInstance().player ? VrMode.blockSize() : 1);
    }

    private void item(AbstractClientPlayer e, HumanoidArm arm, float s, PoseStack ps, MultiBufferSource buffers, int light, VrPose v) {
        ItemStack stack = held(e, arm, v);
        boolean left = arm == HumanoidArm.LEFT;
        Vector3f at = palm(left);
        if (stack.isEmpty() || at == null) return;
        boolean bow = v != null && v.bow != VrPose.NO_BOW && left == v.bowLeft, arrow = v != null && v.bow == VrPose.LOOSE && !bow;
        Quaternionf hand = new Quaternionf(instance.rig.delta[(left ? HumanBone.LEFT_HAND : HumanBone.RIGHT_HAND).ordinal()]);
        Vector3f string = bow && v.bow == VrPose.NOCKED ? palm(!left) : null;
        if (string != null && string.distance(at) > 0.05f) {
            // a drawn bow points away from the hand on the string, whatever the wrist does
            Vector3f along = new Vector3f(left ? 1 : -1, 0, 0), up = new Vector3f(0, 0, 1);
            hand = dev.vrcavatars.core.anim.VrBody.map(along, up, new Vector3f(at).sub(string).normalize(), hand.transform(new Vector3f(up)));
        }
        ps.pushPose();
        ps.translate(at.x, at.y, at.z);
        // to the frame of a vanilla arm: Y runs down the arm, Z points backwards
        ps.mulPose(hand.rotateZ(left ? Mth.HALF_PI : -Mth.HALF_PI).rotateX(Mth.PI));
        // things grow with the player, and blocks look as large from outside as they do in the player's own view
        float size = s * instance.model.height / 1.8f * outside(e, stack, v != null);
        ps.scale(size / s, size / s, size / s);
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer();
        if (arrow) {
            // held near the feathers, the tip pointing where the fingers point
            ps.translate(0, 0.16, 0);
            ps.scale(0.62f, 0.62f, 0.62f);
            ps.mulPose(Axis.ZP.rotationDegrees(45));
            renderer.renderItem(e, stack, ItemDisplayContext.NONE, left, ps, buffers, light);
        } else {
            ps.mulPose(Axis.XP.rotationDegrees(-90));
            ps.mulPose(Axis.YP.rotationDegrees(180));
            ps.translate(0, 0.02, 0);
            if (bow) VrBow.drawn(v.bow == VrPose.NOCKED ? v.pull : -1);
            try {
                renderer.renderItem(e, stack, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, ps, buffers, light);
            } finally {
                if (bow) VrBow.drawn(-1);
            }
        }
        ps.popPose();
    }

    /** Vanilla armour keeps its own shape; it is drawn around the avatar with vanilla movement. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void armor(AbstractClientPlayer e, PlayerRenderer renderer, float pt, PoseStack ps, MultiBufferSource buffers, int light, float body) {
        PlayerModel<AbstractClientPlayer> m = renderer.getModel();
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180 - body));
        ps.scale(-0.9375f, -0.9375f, 0.9375f);
        ps.translate(0, -1.501f, 0);
        float limb = e.walkAnimation.position(pt), speed = Math.min(1, e.walkAnimation.speed(pt));
        float yaw = Mth.rotLerp(pt, e.yHeadRotO, e.yHeadRot) - body, pitch = Mth.lerp(pt, e.xRotO, e.getXRot());
        m.attackTime = e.getAttackAnim(pt);
        m.riding = e.isPassenger();
        m.young = false;
        m.crouching = e.isCrouching();
        m.leftArmPose = m.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        m.prepareMobModel(e, limb, speed, pt);
        m.setupAnim(e, limb, speed, e.tickCount + pt, yaw, pitch);
        for (Object l : renderer.layers) if (l instanceof HumanoidArmorLayer || l instanceof ElytraLayer) ((RenderLayer) l).render(ps, buffers, light, e, limb, speed, pt, e.tickCount + pt, yaw, pitch);
        ps.popPose();
    }

    /** Poses the rig with straight arms for first person; returns false when the avatar has no such arm. */
    private boolean armPose(HumanoidArm arm, boolean fist, int light) {
        boolean left = arm == HumanoidArm.LEFT;
        if (instance.model.human[(left ? HumanBone.LEFT_UPPER_ARM : HumanBone.RIGHT_UPPER_ARM).ordinal()] < 0 || instance.model.human[(left ? HumanBone.LEFT_HAND : HumanBone.RIGHT_HAND).ordinal()] < 0) return false;
        HumanPose p = new HumanPose();
        p.get(HumanBone.LEFT_UPPER_ARM).rotationZ(-Mth.HALF_PI);
        p.get(HumanBone.RIGHT_UPPER_ARM).rotationZ(Mth.HALF_PI);
        p.get(HumanBone.LEFT_LOWER_ARM).identity();
        p.get(HumanBone.RIGHT_LOWER_ARM).identity();
        if (fist) PoseDriver.grip(p, left ? 0 : 1);
        else animate(p, false, 0);
        instance.rig.pose(p, instance.look(), 0, null, 0);
        // the shared vertices now hold this pose; the next third person draw has to compute its own
        frame = -1;
        return true;
    }

    /** Draws a first person arm, lit from where the sky really is. */
    private void drawArm(Matrix4f pose, int side, int light) {
        float pitch = Minecraft.getInstance().gameRenderer.getMainCamera().getXRot() * Mth.DEG_TO_RAD;
        Vector3f up = new Vector3f(0, Mth.cos(pitch), Mth.sin(pitch));
        new org.joml.Matrix3f(pose).invert().transform(up).normalize();
        instance.update(0, lit(light), net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, up);
        instance.draw(pose, side);
    }

    private Vector3f joint(HumanBone left, HumanBone right, HumanoidArm arm) {
        return instance.rig.global[instance.model.human[(arm == HumanoidArm.LEFT ? left : right).ordinal()]].getTranslation(new Vector3f());
    }

    /** Draws one arm where the vanilla arm would be in first person. */
    public void firstPersonArm(PoseStack ps, HumanoidArm arm, int light) {
        if (!armPose(arm, false, light)) return;
        Vector3f a = joint(HumanBone.LEFT_UPPER_ARM, HumanBone.RIGHT_UPPER_ARM, arm), b = joint(HumanBone.LEFT_HAND, HumanBone.RIGHT_HAND, arm);
        float k = 0.86f / Math.max(0.05f, a.distance(b));
        boolean left = arm == HumanoidArm.LEFT;
        drawArm(new Matrix4f(ps.last().pose()).translate(left ? 0.3125f : -0.3125f, 0.0625f, 0).scale(k, -k, -k).translate(-a.x, -a.y, -a.z), left ? 0 : 1, light);
    }

    /** Draws an item in first person together with the hand around it; returns false when there is no hand to draw. */
    public boolean firstPersonHold(AbstractClientPlayer e, ItemStack stack, PoseStack ps, MultiBufferSource buffers, HumanoidArm arm, float swing, float equip, int light) {
        if (!armPose(arm, true, light)) return false;
        boolean left = arm == HumanoidArm.LEFT;
        float i = left ? -1 : 1, root = Mth.sqrt(swing);
        ps.pushPose();
        // the same path the game moves the item along
        ps.translate(i * -0.4f * Mth.sin(root * Mth.PI), 0.2f * Mth.sin(root * Mth.TWO_PI), -0.2f * Mth.sin(swing * Mth.PI));
        // a little higher and further in than vanilla, which hides the grip below the screen
        ps.translate(i * 0.5f, -0.36f - equip * 0.6f, -0.82f);
        ps.mulPose(Axis.YP.rotationDegrees(i * (45 + Mth.sin(swing * swing * Mth.PI) * -20)));
        float f = Mth.sin(root * Mth.PI);
        ps.mulPose(Axis.ZP.rotationDegrees(i * f * -20));
        ps.mulPose(Axis.XP.rotationDegrees(f * -80));
        ps.mulPose(Axis.YP.rotationDegrees(i * -45));

        Vector3f a = joint(HumanBone.LEFT_UPPER_ARM, HumanBone.RIGHT_UPPER_ARM, arm), wrist = joint(HumanBone.LEFT_HAND, HumanBone.RIGHT_HAND, arm);
        int finger = instance.model.human[(left ? HumanBone.L_MIDDLE1 : HumanBone.R_MIDDLE1).ordinal()];
        Vector3f palm = finger < 0 ? wrist : new Vector3f(wrist).lerp(instance.rig.global[finger].getTranslation(new Vector3f()), 0.8f);
        float k = 0.86f / Math.max(0.05f, a.distance(wrist));
        // avatar: arm hangs along -Y with the thumb towards +Z; view: forearm points into the screen with the thumb on top
        Vector3f y = new Vector3f(i * 0.34f, -0.62f, 0.78f).normalize(), z = new Vector3f(0, 1, 0), x;
        z.sub(new Vector3f(y).mul(z.dot(y))).normalize();
        x = new Vector3f(y).cross(z);
        Matrix4f turn = new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, 0, 0, 0, 1);
        boolean block = Minecraft.getInstance().getItemRenderer().getModel(stack, e.level(), e, 0).isGui3d();
        Vector3f grip = block ? new Vector3f(i * -0.06f, -0.1f, 0.2f) : new Vector3f(0, -0.05f, 0.1f);
        drawArm(new Matrix4f(ps.last().pose()).translate(grip).mul(turn).scale(k).translate(-palm.x, -palm.y, -palm.z), left ? 0 : 1, light);
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(e, stack, left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, left, ps, buffers, light);
        ps.popPose();
        return true;
    }

    public void close() {
        instance.close();
    }
}
