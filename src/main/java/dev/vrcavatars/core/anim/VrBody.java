package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.HumanBone;
import dev.vrcavatars.core.vr.VrPose;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Bends an avatar so that its eyes and hands are where the headset and the controllers are. */
public final class VrBody {
    /** Metres from the point a controller reports to the wrist. */
    private static final float WRIST = 0.11f;
    private static final float LONGEST = 1.15f;
    private static final HumanBone[][] ARMS = {{HumanBone.LEFT_UPPER_ARM, HumanBone.LEFT_LOWER_ARM, HumanBone.LEFT_HAND}, {HumanBone.RIGHT_UPPER_ARM, HumanBone.RIGHT_LOWER_ARM, HumanBone.RIGHT_HAND}};
    private static final HumanBone[][] LEGS = {{HumanBone.LEFT_UPPER_LEG, HumanBone.LEFT_LOWER_LEG, HumanBone.LEFT_FOOT}, {HumanBone.RIGHT_UPPER_LEG, HumanBone.RIGHT_LOWER_LEG, HumanBone.RIGHT_FOOT}};
    private static final Vector3f X = new Vector3f(1, 0, 0), Y = new Vector3f(0, 1, 0);

    /**
     * Changes {@code p}, which already holds what the legs are doing. {@code eye} is the point between the eyes in the space of the head
     * bone, {@code scale} the size the avatar is shown at. {@code longest} remembers how much longer the player's arms are than the avatar's.
     */
    public static void apply(Rig rig, HumanPose p, Look look, VrPose v, float scale, Vector3f eye, float[] longest) {
        Quaternionf world = new Quaternionf().rotationY((float) Math.toRadians(v.yaw));
        // the body stays upright; only the neck and head follow the headset
        for (HumanBone b : new HumanBone[]{HumanBone.HIPS, HumanBone.SPINE, HumanBone.CHEST, HumanBone.UPPER_CHEST, HumanBone.LEFT_SHOULDER, HumanBone.RIGHT_SHOULDER}) p.get(b).identity();
        Quaternionf head = new Quaternionf(world).mul(v.headRot).rotateY((float) Math.PI), neck = new Quaternionf().slerp(head, 0.35f);
        p.get(HumanBone.NECK).set(neck);
        p.get(HumanBone.HEAD).set(neck.conjugate(new Quaternionf()).mul(head));
        p.offset.zero();
        boolean ground = p.ground;
        rig.pose(p, look, 0, null, 0);

        int headAt = rig.model.human[HumanBone.HEAD.ordinal()], hips = rig.model.human[HumanBone.HIPS.ordinal()];
        Vector3f shift = world.transform(new Vector3f(v.head)).div(scale).sub(rig.global[headAt].transformPosition(new Vector3f(eye)));
        // never through the floor, never far above it
        float hip = rig.global[hips].m31();
        shift.y = Math.max(shift.y, 0.1f / scale - hip);
        if (ground) shift.y = Math.min(shift.y, 0.12f / scale);
        // the pose measures its offset from where the hips are without a floor under them
        p.offset.set(shift).add(0, rig.lift(), 0);
        p.ground = false;

        for (int i = 0; i < 2; i++) {
            if (ground) leg(rig, p, LEGS[i], shift, i == 0 ? 1 : -1);
            if (i == 0 ? v.hasLeft : v.hasRight) arm(rig, p, i, i == 0 ? v.left : v.right, i == 0 ? v.leftRot : v.rightRot, world, shift, scale, longest);
            fingers(p, i, v.curl, i * 5);
        }
    }

    /** Rotation of a bone away from the T-pose, with everything above it. */
    private static Quaternionf absolute(HumanPose p, HumanBone b) {
        Quaternionf q = new Quaternionf();
        for (HumanBone k = b; k != null; k = k.parent) q.premul(p.get(k));
        return q;
    }

    private static Vector3f joint(Rig rig, HumanBone b) {
        int n = rig.model.human[b.ordinal()];
        return n < 0 ? null : rig.global[n].getTranslation(new Vector3f());
    }

    private static void arm(Rig rig, HumanPose p, int side, Vector3f at, Quaternionf device, Quaternionf world, Vector3f shift, float scale, float[] longest) {
        Vector3f s = joint(rig, ARMS[side][0]), e = joint(rig, ARMS[side][1]), h = joint(rig, ARMS[side][2]);
        if (s == null || e == null || h == null) return;
        float l1 = s.distance(e), l2 = e.distance(h), out = side == 0 ? 1 : -1;
        s.add(shift);
        Quaternionf turned = new Quaternionf(world).mul(device);
        Vector3f wrist = world.transform(new Vector3f(at)).add(turned.transform(new Vector3f(0, 0, WRIST))).div(scale);
        // real arms are often longer than the avatar's; learn by how much, so that the hand is never left behind
        float need = Math.min(LONGEST, s.distance(wrist) / ((l1 + l2) * 0.985f));
        if (need > longest[0]) longest[0] += (need - longest[0]) * 0.04f;
        float k = Math.max(longest[0], need);
        p.reach[side] = k;
        l1 *= k;
        l2 *= k;
        // fingers along the controller, thumb up, palms facing each other
        Quaternionf hand = turned.mul(side == 0 ? basis(new Vector3f(0, 0, -1), new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0)) : basis(new Vector3f(0, 0, 1), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0)), new Quaternionf());
        Vector3f along = new Vector3f(X).mul(out), upper = new Vector3f(), fore = new Vector3f(), normal = new Vector3f();
        bend(s, wrist, l1, l2, new Vector3f(0.4f * out, -1, -0.4f), upper, fore, normal);
        Vector3f rest = new Vector3f(0, -out, 0);
        Quaternionf a = map(along, rest, upper, normal), b = map(along, rest, fore, normal);
        // the forearm shares the turn of the hand, as the two bones in it do
        Quaternionf turn = b.conjugate(new Quaternionf()).mul(hand);
        float twist = 2 * (float) Math.atan2(turn.x, turn.w);
        if (twist > Math.PI) twist -= 2 * (float) Math.PI;
        if (twist < -Math.PI) twist += 2 * (float) Math.PI;
        b.rotateX(twist * 0.5f);
        p.get(ARMS[side][0]).set(absolute(p, ARMS[side][0].parent).conjugate().mul(a));
        p.get(ARMS[side][1]).set(a.conjugate(new Quaternionf()).mul(b));
        p.get(ARMS[side][2]).set(b.conjugate(new Quaternionf()).mul(hand));
    }

    /** Keeps the foot where it is while the hips move. */
    private static void leg(Rig rig, HumanPose p, HumanBone[] l, Vector3f shift, float out) {
        Vector3f s = joint(rig, l[0]), e = joint(rig, l[1]), f = joint(rig, l[2]);
        if (s == null || e == null || f == null) return;
        float l1 = s.distance(e), l2 = e.distance(f);
        Quaternionf foot = absolute(p, l[2]);
        s.add(shift);
        f.add(shift.x, 0, shift.z);
        Vector3f upper = new Vector3f(), lower = new Vector3f(), normal = new Vector3f(), down = new Vector3f(0, -1, 0);
        bend(s, f, l1, l2, new Vector3f(0.25f * out, 0, 1), upper, lower, normal);
        // a stretched leg lifts the heel instead of tearing off
        Quaternionf a = map(down, X, upper, normal), b = map(down, X, lower, normal);
        p.get(l[0]).set(absolute(p, l[0].parent).conjugate().mul(a));
        p.get(l[1]).set(a.conjugate(new Quaternionf()).mul(b));
        p.get(l[2]).set(b.conjugate(new Quaternionf()).mul(foot));
    }

    /** Two bones from {@code from} towards {@code to} with the joint between them pushed towards {@code pole}. */
    static void bend(Vector3f from, Vector3f to, float l1, float l2, Vector3f pole, Vector3f first, Vector3f second, Vector3f normal) {
        Vector3f u = new Vector3f(to).sub(from);
        float d = u.length();
        if (d < 1e-5f) u.set(0, 0, 1);
        else u.div(d);
        d = Math.max(Math.abs(l1 - l2) + 1e-3f, Math.min((l1 + l2) * 0.9995f, d));
        Vector3f side = new Vector3f(pole).sub(new Vector3f(u).mul(pole.dot(u)));
        if (side.lengthSquared() < 1e-6f) side.set(Math.abs(u.y) < 0.9f ? Y : X).sub(new Vector3f(u).mul((Math.abs(u.y) < 0.9f ? Y : X).dot(u)));
        side.normalize();
        float cos = Math.max(-1, Math.min(1, (l1 * l1 + d * d - l2 * l2) / (2 * l1 * d))), sin = (float) Math.sqrt(1 - cos * cos);
        first.set(u).mul(cos).add(new Vector3f(side).mul(sin)).normalize();
        second.set(u).mul(d).sub(new Vector3f(first).mul(l1)).normalize();
        normal.set(side).cross(u).normalize();
    }

    /** The rotation taking the direction {@code a} and its perpendicular {@code n} to {@code b} and {@code m}. */
    public static Quaternionf map(Vector3f a, Vector3f n, Vector3f b, Vector3f m) {
        Vector3f m2 = new Vector3f(m).sub(new Vector3f(b).mul(m.dot(b))).normalize();
        Matrix3f from = new Matrix3f(a, n, new Vector3f(a).cross(n)), to = new Matrix3f(b, m2, new Vector3f(b).cross(m2));
        return to.mul(from.transpose()).getNormalizedRotation(new Quaternionf());
    }

    private static Quaternionf basis(Vector3f x, Vector3f y, Vector3f z) {
        return new Matrix3f(x, y, z).getNormalizedRotation(new Quaternionf());
    }

    private static final HumanBone[] THUMBS = {HumanBone.L_THUMB1, HumanBone.R_THUMB1};

    /** Bends the fingers of one hand; {@code curl[from]} is the thumb. */
    public static void fingers(HumanPose p, int side, float[] curl, int from) {
        float s = side == 0 ? -1 : 1;
        for (int f = 0; f < 5; f++) for (int j = 0; j < 3; j++) {
            Quaternionf q = p.get(HumanBone.ALL[THUMBS[side].ordinal() + f * 3 + j]);
            float c = Math.max(0, Math.min(1, curl[from + f]));
            if (f == 0) q.rotationX(c * (j == 0 ? 0.35f : 0.7f));
            else q.rotationZ(s * (0.06f + c * (j == 0 ? 1.3f : j == 1 ? 1.6f : 1.0f)));
        }
    }

    private VrBody() {
    }
}
