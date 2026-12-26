package dev.vrcavatars.client.vr;

import dev.vrcavatars.client.ClientSettings;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.render.PlayerAvatar;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.BodyHeight;
import dev.vrcavatars.core.vr.VrPose;
import dev.vrcavatars.net.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Virtual reality, with Vivecraft underneath when it is installed. Other players' poses arrive here whether or not it is. */
public final class VrMode {
    private static final boolean PRESENT = ModList.get().isLoaded("vivecraft");

    /** The last two moments received from another player in VR. */
    private static final class Remote {
        VrPose from, to;
        long at;
    }

    private static final Map<UUID, Remote> others = new HashMap<>();
    private static VrPose mine;
    private static int frame = -1;
    private static boolean sent;

    public static boolean present() {
        return PRESENT;
    }

    /** The player wants VR; it may still be starting. */
    public static boolean enabled() {
        return PRESENT && VivecraftLink.enabled();
    }

    public static boolean running() {
        return PRESENT && VivecraftLink.running();
    }

    private static String avatar() {
        String h = VrcClient.selected();
        return h.isEmpty() ? "" : VrcClient.library().id(h);
    }

    /** The avatar's own height in centimetres, as far as it can be chosen; 180 without an avatar. */
    public static int ownHeight() {
        return BodyHeight.own(VrcClient.myModel());
    }

    /** Height in VR in centimetres: the avatar's own unless another one was chosen for it. */
    public static int height() {
        return height(avatar(), VrcClient.myModel());
    }

    public static void height(int cm) {
        height(avatar(), VrcClient.myModel(), cm);
    }

    /** The same for any avatar, given by its id in the library. */
    public static int height(String id, AvatarModel m) {
        return VrcClient.settings().vrHeights.getOrDefault(id, BodyHeight.own(m));
    }

    public static void height(String id, AvatarModel m, int cm) {
        if (cm == BodyHeight.own(m)) VrcClient.settings().vrHeights.remove(id);
        else VrcClient.settings().vrHeights.put(id, net.minecraft.util.Mth.clamp(cm, 150, 220));
    }

    /** Where the eyes are at that height, in blocks. */
    private static float eyeLevel() {
        var m = VrcClient.myModel();
        return height() / 100f * (m == null ? 0.9f : net.minecraft.util.Mth.clamp(m.eye / m.height, 0.6f, 1));
    }

    /**
     * How much smaller things in the hand are drawn. Vivecraft scales them with the player, so they keep the same proportion to the
     * body at every height. Whole blocks end up about 13 cm wide, the same as others see them; tools shrink less.
     */
    public static float itemSize(boolean block) {
        return (block ? 1.08f * blockSize() : (1 + VrcClient.settings().vrItemSize) / 2) * VivecraftLink.upright() / 1.62f;
    }

    /** Sticks and torches, which Vivecraft draws much larger than blocks. */
    public static float stickSize() {
        return VrcClient.settings().vrItemSize * VivecraftLink.upright() / 1.62f;
    }

    /** The player's own choice for blocks in VR; 1 is the usual size. */
    public static float blockSize() {
        return VrcClient.settings().vrItemSize / 0.6f;
    }

    public static boolean switchable() {
        return PRESENT && VivecraftLink.switchable();
    }

    public static void enable(boolean on) {
        if (PRESENT) VivecraftLink.enable(on);
    }

    public static Screen screen(Screen parent) {
        return VivecraftLink.screen(parent);
    }

    public static boolean hasFingers() {
        return running() && VivecraftLink.hasFingers();
    }

    /** Drawing the player's own avatar for the player's own eyes: without the head, which would be in the way. */
    public static boolean inside(Entity e) {
        return running() && VivecraftLink.inside(e);
    }

    /** The player sees the avatar's body, hands included, as their own. */
    public static boolean embodied() {
        Minecraft mc = Minecraft.getInstance();
        return running() && mc.player != null && mc.level != null && VrcClient.settings().vrBody && VrcClient.of(mc.player) != null;
    }

    /** Factor by which Vivecraft enlarges a player it draws; 1 without it. */
    public static float enlarged(AbstractClientPlayer p) {
        return PRESENT ? VivecraftLink.enlarged(p) : 1;
    }

    /** Whether the picture being drawn is for one of the player's eyes. */
    public static boolean eyes() {
        return running() && VivecraftLink.eyes();
    }

    static void pulse(boolean left) {
        VivecraftLink.tick(left);
    }

    private static net.minecraft.world.phys.Vec3 before = net.minecraft.world.phys.Vec3.ZERO, now = before;

    /** While Vivecraft draws, the player is moved to where the eyes are; so the real place is noted before that. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onFrame(TickEvent.RenderTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.START || mc.player == null) return;
        before = new net.minecraft.world.phys.Vec3(mc.player.xOld, mc.player.yOld, mc.player.zOld);
        now = mc.player.position();
        long t = System.nanoTime();
        float dt = Math.min(0.1f, (t - lastFrame) / 1e9f);
        lastFrame = t;
        if (!running()) {
            crouch = 0;
            return;
        }
        // the crouch button bends the knees properly: the view goes down, and the avatar's legs follow it
        boolean down = mc.options.keyShift.isDown() && mc.screen == null && mc.player.onGround() && !mc.player.isPassenger() && !mc.player.getAbilities().flying && VivecraftLink.eyeLevel() > (VivecraftLink.sits() ? 0 : 1.2f);
        crouch += ((down ? CROUCH : 0) - crouch) * (1 - (float) Math.exp(-11 * dt));
        if (!down && crouch < 0.004f) crouch = 0;
        VivecraftLink.crouch(crouch);
        if (crouch > 0) lastCrouch = t;
        VivecraftLink.jumps(!VivecraftLink.sits() && (lastCrouch == 0 || t - lastCrouch > 700_000_000L));
    }

    /** Real metres the eyes go down with the crouch button. */
    private static final float CROUCH = 0.42f;
    private static float crouch;
    private static long lastFrame, lastCrouch;

    /** Where the feet of an entity are at this moment of the frame. */
    public static net.minecraft.world.phys.Vec3 feet(Entity e, float pt) {
        if (running() && e == Minecraft.getInstance().player) return before.lerp(now, pt);
        return new net.minecraft.world.phys.Vec3(net.minecraft.util.Mth.lerp(pt, e.xOld, e.getX()), net.minecraft.util.Mth.lerp(pt, e.yOld, e.getY()), net.minecraft.util.Mth.lerp(pt, e.zOld, e.getZ()));
    }

    /** Pose of a player who is in VR, or null. */
    public static VrPose pose(AbstractClientPlayer p, float pt) {
        if (p instanceof LocalPlayer l && l == Minecraft.getInstance().player) {
            if (!running()) return null;
            if (frame != PlayerAvatar.currentFrame) {
                frame = PlayerAvatar.currentFrame;
                mine = VivecraftLink.pose(l, feet(l, pt));
            }
            return mine;
        }
        Remote r = others.get(p.getUUID());
        if (r == null) return null;
        long now = System.nanoTime();
        if (now - r.at > 2_000_000_000L) return null;
        return VrPose.between(r.from, r.to, Math.min(1, (now - r.at) / 55e6f));
    }

    public static void received(UUID id, byte[] data) {
        VrPose p = VrPose.decode(data);
        if (p == null) {
            others.remove(id);
            return;
        }
        Remote r = others.computeIfAbsent(id, k -> new Remote());
        long now = System.nanoTime();
        // continue from what is on screen now, so that uneven arrival does not show
        r.from = r.to == null ? p : VrPose.between(r.from, r.to, Math.min(1, (now - r.at) / 55e6f));
        r.to = p;
        r.at = now;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (PRESENT) {
            ClientSettings s = VrcClient.settings();
            chair(s);
            boolean worn = running() && mc.player != null && s.vrBody && VrcClient.of(mc.player) != null;
            VivecraftLink.body(worn);
            if (running()) {
                VivecraftLink.measure();
                VivecraftLink.size(eyeLevel() / VivecraftLink.upright());
            }
        }
        if (mc.player == null || mc.getConnection() == null || !Network.CHANNEL.isRemotePresent(mc.getConnection().getConnection())) return;
        VrPose p = running() ? VivecraftLink.pose(mc.player, mc.player.position()) : null;
        if (p != null) Network.CHANNEL.sendToServer(new Network.MyVr(p.encode()));
        else if (sent) Network.CHANNEL.sendToServer(new Network.MyVr(new byte[0]));
        sent = p != null;
    }

    private static int since;

    /** Keeps the controllers alive, and raises players who sit once the headset knows where it is. */
    private static void chair(ClientSettings s) {
        if (!running()) {
            since = 0;
            return;
        }
        if (VivecraftLink.withoutControllers() && s.vrControllers) {
            // chosen in Vivecraft's settings: what the player means is a chair, not a mouse
            VivecraftLink.withControllers();
            s.vrSitting = true;
            VrcClient.save();
            since = 0;
        }
        if (!VivecraftLink.headTracked()) return;
        // so low that nobody stands like that: a chair, even if the player has not said so
        if (since == 0) VivecraftLink.stand();
        if (++since == 20 && (s.vrSitting || VivecraftLink.eyeLevel() < 1.32f)) VivecraftLink.sit();
    }

    /** Playing while sitting on a chair. Switching it on also takes the present place as the middle. */
    public static void sit(boolean on) {
        VrcClient.settings().vrSitting = on;
        VrcClient.save();
        if (!running()) return;
        if (on) VivecraftLink.sit();
        else VivecraftLink.stand();
    }

    /** The headset is on, but the controllers do nothing because of Vivecraft's seated mode. */
    public static boolean withoutControllers() {
        return running() && VivecraftLink.withoutControllers();
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut e) {
        others.clear();
        sent = false;
    }

    // ---- for the self test, which has no headset ----

    public static void simulate() {
        VivecraftLink.simulate();
        enable(true);
    }

    public static void simulatedHand(boolean left, float x, float y, float z, org.joml.Quaternionf rot) {
        VivecraftLink.simulatedHand(left, x, y, z, rot);
    }

    public static void simulatedHead(float x, float y, float z) {
        VivecraftLink.simulatedHand(false, x, y, z, null);
    }

    /** As if somebody had chosen the seated mode in Vivecraft's settings. */
    public static void simulatedSeated() {
        VivecraftLink.chooseSeated();
    }

    public static void simulatedPull(float pull) {
        VivecraftLink.simulatedPull = pull;
    }

    public static void simulatedGrip(boolean left) {
        VivecraftLink.simulatedGrip(left);
    }

    /** What the eye drawn last sees. */
    public static com.mojang.blaze3d.pipeline.RenderTarget view() {
        return VivecraftLink.view();
    }

    private VrMode() {
    }
}
