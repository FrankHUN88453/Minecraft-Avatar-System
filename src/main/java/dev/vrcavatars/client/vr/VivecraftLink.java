package dev.vrcavatars.client.vr;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.vr.VrPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.openvr.VRInput;
import org.lwjgl.openvr.VRSkeletalSummaryData;
import org.lwjgl.system.MemoryStack;
import org.vivecraft.api.client.VRClientAPI;
import org.vivecraft.api.data.VRBodyPart;
import org.vivecraft.api.data.VRBodyPartData;
import org.vivecraft.api.data.VRPose;
import org.vivecraft.client.gui.settings.GuiMainVRSettings;
import org.vivecraft.client.network.ClientNetworking;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.VRState;
import org.vivecraft.client_vr.gameplay.trackers.BowTracker;
import org.vivecraft.client_vr.provider.ControllerType;
import org.vivecraft.client_vr.provider.openvr_lwjgl.MCOpenVR;
import org.vivecraft.client_vr.render.helpers.VREffectsHelper;
import org.vivecraft.client_vr.settings.AutoCalibration;
import org.vivecraft.client_vr.settings.VRSettings;

import java.nio.LongBuffer;
import java.util.Arrays;

/** The only class that touches Vivecraft. It must not be loaded without that mod; go through {@link VrMode}. */
final class VivecraftLink {
    /** Highest the real eyes have been, in metres. */
    private static float tallest;
    private static final float UPRIGHT = 1.62f;
    private static boolean askedForFingers;
    private static final long[] fingers = new long[2];
    private static final float[] curl = new float[10];
    private static final boolean[] tracked = new boolean[2];

    private static VRSettings settings() {
        return ClientDataHolderVR.getInstance().vrSettings;
    }

    static boolean enabled() {
        return VRState.VR_ENABLED;
    }

    static boolean running() {
        return VRState.VR_RUNNING;
    }

    static boolean switchable() {
        return Minecraft.getInstance().player == null || ClientNetworking.SERVER_ALLOWS_VR_SWITCHING || Minecraft.getInstance().hasSingleplayerServer();
    }

    static void enable(boolean on) {
        jumps(true);
        VRState.VR_ENABLED = on;
        settings().vrEnabled = on;
        settings().saveOptions();
        askedForFingers = false;
        stand();
    }

    /** Without a headset, for the self test: Vivecraft's own stand-in for one. */
    static void simulate() {
        settings().stereoProviderPluginID = VRSettings.VRProvider.NULLVR;
    }

    static Screen screen(Screen parent) {
        return new GuiMainVRSettings(parent);
    }

    /** Vivecraft's seated mode is made for mouse and keyboard and switches the controllers off. */
    static boolean withoutControllers() {
        return settings().seated;
    }

    static void withControllers() {
        settings().seated = false;
        settings().saveOptions();
    }

    /** Shift of the whole room, in metres: what a chair needs, and how far the crouch button has lowered it. */
    private static final Vector3f chair = new Vector3f();
    private static boolean seated;
    private static float crouch;

    /** Forgets every shift, also one left over from an earlier game. */
    static void stand() {
        seated = false;
        crouch = 0;
        chair.zero();
        shift();
        tallest = 0;
    }

    /**
     * Playing in a chair with the controllers: everything is raised so that the eyes, as they are now, count as standing upright in the
     * middle of the room.
     */
    static void sit() {
        stand();
        settings().seated = false;
        var eye = ClientDataHolderVR.getInstance().vr.getEyePosition(org.vivecraft.api.client.data.RenderPass.CENTER);
        chair.set(-eye.x, UPRIGHT - eye.y, -eye.z);
        seated = true;
        shift();
    }

    /** Vivecraft's own seated mode; for the self test. */
    static void chooseSeated() {
        settings().seated = true;
    }

    static boolean sits() {
        return seated;
    }

    /** Lowers the view as if the player bent the knees, by this many metres of the real room. */
    static void crouch(float metres) {
        if (metres == crouch) return;
        crouch = metres;
        shift();
    }

    private static void shift() {
        VRSettings s = settings();
        s.originOffset.set(chair.x, chair.y - crouch, chair.z);
        s.allowStandingOriginOffset = seated || crouch > 0;
    }

    /** How large the player is in the world; Vivecraft moves there smoothly and keeps to the limits of the server. */
    static void size(float s) {
        settings().worldScale = s;
    }

    /** Real height of the eyes above the real floor, in metres. */
    static float eyeLevel() {
        float y = ClientDataHolderVR.getInstance().vr.getEyePosition(org.vivecraft.api.client.data.RenderPass.CENTER).y;
        return settings().allowStandingOriginOffset ? y - settings().originOffset.y : y;
    }

    /** Follows how tall the player really is. */
    static void measure() {
        float y = eyeLevel();
        // rises slowly, so that a jump does not count
        if (headTracked() && y > tallest && y < 2.2f) tallest += (y - tallest) * (tallest == 0 ? 1 : 0.03f);
    }

    /** Eye level the player has when upright, in metres of the real room. */
    static float upright() {
        return seated ? UPRIGHT : Mth.clamp(tallest, 1.4f, 2.1f);
    }

    static boolean headTracked() {
        return ClientDataHolderVR.getInstance().vr.isHMDTracking();
    }

    private static Boolean bodyBefore;
    private static VRSettings.ModelArmsMode armsBefore;

    /** Has Vivecraft draw the player's own body, which the avatar then replaces; and puts its settings back. */
    static void body(boolean on) {
        VRSettings s = settings();
        if (on) {
            if (bodyBefore == null) {
                bodyBefore = s.shouldRenderSelf;
                armsBefore = s.modelArmsMode;
            }
            s.shouldRenderSelf = true;
            s.modelArmsMode = VRSettings.ModelArmsMode.COMPLETE;
        } else if (bodyBefore != null) {
            s.shouldRenderSelf = bodyBefore;
            s.modelArmsMode = armsBefore;
            bodyBefore = null;
        }
    }

    /** Whether this drawing of the entity is what its own player sees from inside. */
    static boolean inside(Entity e) {
        return VREffectsHelper.isRenderingFirstPersonPlayer(e);
    }

    static float enlarged(net.minecraft.client.player.AbstractClientPlayer p) {
        var players = org.vivecraft.client.ClientVRPlayers.getInstance();
        if (!players.isVRPlayer(p)) return 1;
        var r = players.getRotationsForPlayer(p.getUUID());
        if (r == null) return 1;
        boolean world = VRState.VR_RUNNING && p == Minecraft.getInstance().player || settings().applyPlayerWorldscale;
        return Math.max(0.05f, r.heightScale * (world ? r.worldScale : 1));
    }

    static boolean eyes() {
        return org.vivecraft.api.client.data.RenderPass.isFirstPerson(ClientDataHolderVR.getInstance().currentPass);
    }

    static VrPose pose(LocalPlayer p, Vec3 feet) {
        VRPose w = VRClientAPI.instance().getWorldRenderPose();
        if (w == null || w.isSeated()) return null;
        ClientDataHolderVR dh = ClientDataHolderVR.getInstance();
        VrPose v = new VrPose();
        put(w.getHead(), feet, v.head, v.headRot);
        boolean swapped = w.isLeftHanded();
        put(w.getHand(swapped ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND), feet, v.left, v.leftRot);
        put(w.getHand(swapped ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND), feet, v.right, v.rightRot);
        v.hasLeft = dh.vr.isControllerTracking(ControllerType.LEFT) || simulated();
        v.hasRight = dh.vr.isControllerTracking(ControllerType.RIGHT) || simulated();
        v.yaw = dh.vrPlayer.getVRDataWorld().getBodyYaw();
        v.height = upright() * VRClientAPI.instance().getWorldScale();
        v.swapped = swapped;
        bow(dh, p, v);
        fingers(dh);
        System.arraycopy(curl, 0, v.curl, 0, 10);
        for (int h = 0; h < 2; h++) if (!tracked[h]) {
            // no finger data: a relaxed hand, closed around whatever it holds
            boolean holds = !p.getItemInHand((h == 0) == swapped ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND).isEmpty();
            Arrays.fill(v.curl, h * 5, h * 5 + 5, holds ? 0.85f : 0.2f);
        }
        return v;
    }

    /** Development only: a bow drawn this far, or nocked at 0; negative for what the hands really do. */
    static float simulatedPull = -1;

    private static void bow(ClientDataHolderVR dh, LocalPlayer p, VrPose v) {
        if (!BowTracker.isHoldingBowEither(p)) return;
        boolean main = BowTracker.isHoldingBow(p, InteractionHand.MAIN_HAND), nocked = dh.bowTracker.isNotched() || simulatedPull >= 0;
        v.bow = nocked ? VrPose.NOCKED : VrPose.LOOSE;
        // the second controller has the bow, unless the player aims with the other eye
        boolean second = !(settings().reverseShootingEye && ClientNetworking.supportsReversedBow());
        v.bowLeft = second != v.swapped;
        v.pull = simulatedPull >= 0 ? simulatedPull : dh.bowTracker.isDrawing() ? Mth.clamp(dh.bowTracker.getDrawPercent(), 0, 1) : 0;
        v.arrow = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId((main ? p.getProjectile(p.getMainHandItem()) : p.getMainHandItem()).getItem());
    }

    private static VRSettings.RealisticJump jumpBefore;

    /** Vivecraft takes eyes that rise quickly for a real jump. That must not happen when only the crouch button is let go, or in a chair. */
    static void jumps(boolean allowed) {
        VRSettings s = settings();
        if (!allowed) {
            if (jumpBefore == null) jumpBefore = s.realisticJumpEnabled;
            s.realisticJumpEnabled = VRSettings.RealisticJump.OFF;
        } else if (jumpBefore != null) {
            s.realisticJumpEnabled = jumpBefore;
            jumpBefore = null;
        }
    }

    private static boolean simulated() {
        return settings().stereoProviderPluginID == VRSettings.VRProvider.NULLVR;
    }

    private static void put(VRBodyPartData d, Vec3 feet, Vector3f at, Quaternionf rot) {
        if (d == null) return;
        Vec3 p = d.getPos().subtract(feet);
        at.set((float) p.x, (float) p.y, (float) p.z);
        rot.set(d.getRotation()).normalize();
        if (!at.isFinite()) at.zero();
        if (!rot.isFinite()) rot.identity();
    }

    /** Asks SteamVR how far the fingers are bent. */
    private static void fingers(ClientDataHolderVR dh) {
        if (!(dh.vr instanceof MCOpenVR)) return;
        try (MemoryStack m = MemoryStack.stackPush()) {
            if (!askedForFingers) {
                askedForFingers = true;
                LongBuffer b = m.callocLong(1);
                for (int h = 0; h < 2; h++) {
                    int e = VRInput.VRInput_GetActionHandle(h == 0 ? FingerActions.LEFT : FingerActions.RIGHT, b);
                    fingers[h] = e == 0 ? b.get(0) : 0;
                }
            }
            VRSkeletalSummaryData d = VRSkeletalSummaryData.calloc(m);
            for (int h = 0; h < 2; h++) {
                // 0: as animated, which is smooth on every controller
                boolean ok = fingers[h] != 0 && VRInput.VRInput_GetSkeletalSummaryData(fingers[h], 0, d) == 0;
                if (ok != tracked[h]) VrcAvatars.LOG.info("Finger tracking of the {} hand: {}", h == 0 ? "left" : "right", ok);
                tracked[h] = ok;
                if (ok) for (int f = 0; f < 5; f++) curl[h * 5 + f] = Mth.clamp(d.flFingerCurl(f), 0, 1);
            }
        }
    }

    static boolean hasFingers() {
        return tracked[0] || tracked[1];
    }

    static void tick(boolean left) {
        boolean main = left == VRClientAPI.instance().isLeftHanded();
        VRClientAPI.instance().triggerHapticPulse(main ? VRBodyPart.MAIN_HAND : VRBodyPart.OFF_HAND, 0.03f, 160, 0.6f, 0);
    }

    /** Moves the simulated controllers; for the self test. */
    static void simulatedHand(boolean left, float x, float y, float z, Quaternionf rot) {
        try {
            var c = org.vivecraft.client_vr.provider.nullvr.NullVR.class;
            var at = c.getDeclaredField("deviceOffsets");
            var turn = c.getDeclaredField("deviceRotations");
            at.setAccessible(true);
            turn.setAccessible(true);
            int i = left ? 1 : 0;
            if (rot == null) {
                ((Vector3f[]) at.get(ClientDataHolderVR.getInstance().vr))[2].set(x, y, z);
                return;
            }
            ((Vector3f[]) at.get(ClientDataHolderVR.getInstance().vr))[i].set(x, y, z);
            ((Quaternionf[]) turn.get(ClientDataHolderVR.getInstance().vr))[i].set(rot);
        } catch (ReflectiveOperationException e) {
            VrcAvatars.LOG.warn("No simulated hands", e);
        }
    }

    /** What pressing a grip does with Vivecraft's own bindings; for the self test. */
    static void simulatedGrip(boolean left) {
        var k = left ? org.vivecraft.client.VivecraftVRMod.INSTANCE.keyHotbarPrev : org.vivecraft.client.VivecraftVRMod.INSTANCE.keyHotbarNext;
        var a = ClientDataHolderVR.getInstance().vr.getInputAction(k);
        a.pressBinding();
        a.unpressBinding();
    }

    static com.mojang.blaze3d.pipeline.RenderTarget view() {
        return ClientDataHolderVR.getInstance().vrRenderer.framebufferVrRender;
    }

    private VivecraftLink() {
    }
}
