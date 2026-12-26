package dev.vrcavatars.client;

import dev.vrcavatars.client.render.PlayerAvatar;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * The view while the avatar sits, lies or dances. Starting such an animation switches to third person, where the mouse looks around the
 * avatar without turning it; walking or attacking ends the animation and brings the first person view back. In first person the view
 * stays at the avatar's eyes.
 */
public final class PoseCamera {
    /** Smoothed distance of the avatar's eyes from where they are when standing. */
    private static Vec3 offset = Vec3.ZERO;
    private static long last;
    private static boolean posing;
    /** First person was left for the animation and has to come back. */
    private static boolean returnToFirst;
    /** Direction the avatar keeps while the camera circles it. */
    private static float bodyYaw, bodyPitch;
    private static float orbitYaw, orbitPitch;
    private static boolean orbiting;

    /** Follows whether an animation is running; called every tick and frame. */
    private static void follow(Minecraft mc, PlayerAvatar a) {
        boolean now = a != null && a.animated(mc.player);
        if (now == posing) return;
        posing = now;
        if (now) {
            returnToFirst = mc.options.getCameraType().isFirstPerson();
            if (returnToFirst) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        } else {
            if (returnToFirst) mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            returnToFirst = false;
            orbiting = false;
        }
    }

    /** Ends the running animation at once. */
    private static void stop(Minecraft mc) {
        String hash = VrcClient.selected();
        var m = VrcClient.myModel();
        if (m == null) return;
        for (var c : m.controls) if (c.kind == dev.vrcavatars.core.model.AvatarModel.Kind.POSE && VrcClient.values(hash).getOrDefault(c.id, c.def) != c.def) VrcClient.set(hash, c.id, c.def);
        follow(mc, avatar(mc));
    }

    /** The mouse has turned the player since the last frame: take that turn for the camera and give the player the old direction back. */
    private static void orbit(LocalPlayer p) {
        if (!orbiting) {
            orbiting = true;
            bodyYaw = orbitYaw = p.getYRot();
            bodyPitch = p.getXRot();
            orbitPitch = Mth.clamp(bodyPitch, 5, 40);
        }
        orbitYaw += p.getYRot() - bodyYaw;
        orbitPitch = Mth.clamp(orbitPitch + p.getXRot() - bodyPitch, -80, 88);
        p.setYRot(bodyYaw);
        p.setXRot(bodyPitch);
        p.yRotO = bodyYaw;
        p.xRotO = bodyPitch;
        p.yHeadRot = p.yHeadRotO = p.yBodyRot = p.yBodyRotO = bodyYaw;
    }

    private static PlayerAvatar avatar(Minecraft mc) {
        // in VR the headset alone decides where the view is
        return mc.player == null || mc.getCameraEntity() != mc.player || dev.vrcavatars.client.vr.VrMode.running() ? null : VrcClient.of(mc.player);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCamera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        PlayerAvatar a = avatar(mc);
        float pt = (float) e.getPartialTick();
        if (mc.player != null) follow(mc, a);
        boolean circle = posing && a != null && e.getCamera().isDetached() && mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK;
        if (!circle) orbiting = false;
        Vec3 want = a == null ? Vec3.ZERO : a.eyeOffset(mc.player, pt);
        long now = System.nanoTime();
        double dt = Math.min(0.25, (now - last) / 1e9);
        last = now;
        // soft enough to take the shake out of dances, quick enough to feel attached
        offset = offset.lerp(want, 1 - Math.exp((circle ? -3 : -9) * dt));
        if (circle) {
            LocalPlayer q = mc.player;
            orbit(q);
            Camera k = e.getCamera();
            k.setRotation(orbitYaw, orbitPitch);
            e.setYaw(orbitYaw);
            e.setPitch(orbitPitch);
            // around the middle of the body rather than the head
            Vec3 feet = new Vec3(Mth.lerp(pt, q.xo, q.getX()), Mth.lerp(pt, q.yo, q.getY()), Mth.lerp(pt, q.zo, q.getZ()));
            Vec3 eye = feet.add(0, q.getEyeHeight(), 0), middle = feet.add(offset.x * 0.5, Math.max(0.35, (q.getEyeHeight() + offset.y) * 0.72), offset.z * 0.5);
            double far = 3.6 * Mth.clamp(a.scale() * a.instance.model.height / 2, 0.6, 4);
            Vec3 at = clear(q, eye, middle, 0.12);
            k.setPosition(clear(q, at, at.subtract(new Vec3(k.getLookVector()).scale(far)), 0.15));
            return;
        }
        if (offset.lengthSqr() < 1e-5) {
            offset = want.lengthSqr() < 1e-5 ? Vec3.ZERO : offset;
            if (offset == Vec3.ZERO) return;
        }
        LocalPlayer p = mc.player;
        Camera c = e.getCamera();
        Vec3 look = new Vec3(c.getLookVector());
        Vec3 eye = c.getPosition();
        double behind = 0;
        if (c.isDetached()) {
            // third person: undo the step back, move, and step back again from there
            Vec3 head = new Vec3(Mth.lerp(pt, p.xo, p.getX()), Mth.lerp(pt, p.yo, p.getY()) + p.getEyeHeight(), Mth.lerp(pt, p.zo, p.getZ()));
            behind = 4;
            eye = head;
        }
        Vec3 at = clear(p, eye, eye.add(offset), 0.12);
        c.setPosition(behind > 0 ? clear(p, at, at.subtract(look.scale(behind)), 0.15) : at);
        if (!c.isDetached()) aim(mc);
    }

    /** As far as possible from one point to another without entering a block. */
    private static Vec3 clear(LocalPlayer p, Vec3 from, Vec3 to, double gap) {
        Vec3 d = to.subtract(from);
        double l = d.length();
        if (l < 1e-4) return to;
        Vec3 n = d.scale(1 / l);
        BlockHitResult h = p.level().clip(new ClipContext(from, to.add(n.scale(gap)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
        return h.getType() == HitResult.Type.MISS ? to : from.add(n.scale(Math.max(0, h.getLocation().distanceTo(from) - gap)));
    }

    /** With the view moved, the crosshair has to point at what is really in the middle of the screen. */
    private static void aim(Minecraft mc) {
        if (offset.lengthSqr() < 1e-4 || mc.gameMode == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;
        LocalPlayer p = mc.player;
        Camera c = mc.gameRenderer.getMainCamera();
        Vec3 from = c.getPosition(), dir = new Vec3(c.getLookVector()), eye = p.getEyePosition();
        double blocks = p.getBlockReach(), entities = p.getEntityReach(), far = Math.max(blocks, entities) + offset.length();
        BlockHitResult b = mc.level.clip(new ClipContext(from, from.add(dir.scale(far)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        double wall = b.getLocation().distanceToSqr(from);
        EntityHitResult n = ProjectileUtil.getEntityHitResult(p, from, from.add(dir.scale(far)), p.getBoundingBox().expandTowards(dir.scale(far)).inflate(2), x -> !x.isSpectator() && x.isPickable(), wall);
        // the server measures from the real eye position, so reach is checked from there
        if (n != null && n.getLocation().distanceTo(eye) <= entities) {
            mc.hitResult = n;
            mc.crosshairPickEntity = n.getEntity();
            return;
        }
        mc.crosshairPickEntity = null;
        mc.hitResult = b.getType() != HitResult.Type.MISS && b.getLocation().distanceTo(eye) <= blocks ? b
                : BlockHitResult.miss(b.getLocation(), b.getDirection(), b.getBlockPos());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClick(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || avatar(mc) == null) return;
        if (posing && e.isAttack()) {
            // this click only gets the avatar up; the crosshair was not pointing at anything yet
            stop(mc);
            e.setSwingHand(false);
            e.setCanceled(true);
            return;
        }
        // the game looks for a target again right before a click
        aim(mc);
    }

    @SubscribeEvent
    public static void onTick(net.minecraftforge.event.TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.START || mc.player == null) return;
        follow(mc, avatar(mc));
        if (posing && mc.screen == null && mc.options.keyAttack.isDown()) stop(mc);
    }

    @SubscribeEvent
    public static void onMove(MovementInputUpdateEvent e) {
        Minecraft mc = Minecraft.getInstance();
        PlayerAvatar a = avatar(mc);
        if (a == null || e.getEntity().isPassenger()) return;
        var i = e.getInput();
        // the lock of GoGo Loco is there to stay put, so it wins over the walking keys
        if (posing && !a.fixed() && (i.up || i.down || i.left || i.right)) stop(mc);
        if (!a.locked()) return;
        i.forwardImpulse = 0;
        i.leftImpulse = 0;
        i.up = i.down = i.left = i.right = i.jumping = false;
    }

    /** VRChat does not keep emotes between visits either. */
    @SubscribeEvent
    public static void onJoin(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn e) {
        posing = orbiting = returnToFirst = false;
        offset = Vec3.ZERO;
        String hash = VrcClient.selected();
        if (!hash.isEmpty()) VrcClient.values(hash).keySet().removeAll(java.util.List.of("VRCEmote", "Go/Float", "Go/Stationary"));
    }

    private PoseCamera() {
    }
}
