package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.HumanBone;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Rotation of every humanoid bone relative to the T-pose, in avatar axes, independent of any particular skeleton. */
public final class HumanPose {
    public final Quaternionf[] rot = new Quaternionf[HumanBone.ALL.length];
    /** Offset of the hips in metres. */
    public final Vector3f offset = new Vector3f();
    /** Move the body vertically until its lowest joint touches the floor. */
    public boolean ground;
    /** Length of the left and right arm compared to the avatar's own. */
    public final float[] reach = {1, 1};

    public HumanPose() {
        for (int i = 0; i < rot.length; i++) rot[i] = new Quaternionf();
        relax();
    }

    public Quaternionf get(HumanBone b) {
        return rot[b.ordinal()];
    }

    /** Natural standing pose: arms down. */
    public HumanPose relax() {
        for (Quaternionf q : rot) q.identity();
        offset.zero();
        ground = false;
        reach[0] = reach[1] = 1;
        get(HumanBone.LEFT_UPPER_ARM).rotationZ((float) Math.toRadians(-74));
        get(HumanBone.RIGHT_UPPER_ARM).rotationZ((float) Math.toRadians(74));
        get(HumanBone.LEFT_LOWER_ARM).rotationY((float) Math.toRadians(-14));
        get(HumanBone.RIGHT_LOWER_ARM).rotationY((float) Math.toRadians(14));
        for (HumanBone b : HumanBone.ALL) if (Muscles.finger(b) && !b.unity.contains("Thumb")) get(b).rotationZ((float) Math.toRadians(b.unity.startsWith("Left") ? -13 : 13));
        return this;
    }

    /** Applies the muscle curves of a clip. With {@code hands} only the fingers of the given side(s): 1 left, 2 right. */
    public void muscles(AvatarModel.Clip clip, float time, int hands) {
        float t = clip.loop && clip.length > 0 ? time % clip.length : time;
        float[] v = new float[Muscles.ALL.size()];
        boolean[] on = new boolean[HumanBone.ALL.length];
        float[] q = {0, 0, 0, 1};
        boolean root = false;
        for (AvatarModel.Curve c : clip.curves) {
            if (c.target() == AvatarModel.Target.MUSCLE) {
                HumanBone b = Muscles.ALL.get(c.index()).bone();
                if (hands != 0 && (!Muscles.finger(b) || (hands & (b.unity.startsWith("Left") ? 1 : 2)) == 0)) continue;
                v[c.index()] = c.at(t);
                on[b.ordinal()] = true;
            } else if (c.target() == AvatarModel.Target.ROOT_Q && hands == 0) {
                q[c.sub()] = c.at(t);
                root = true;
            }
        }
        float[][] a = new float[HumanBone.ALL.length][3];
        for (int i = 0; i < v.length; i++) {
            Muscles.Muscle m = Muscles.ALL.get(i);
            if (on[m.bone().ordinal()]) a[m.bone().ordinal()][m.axis()] += m.angle(v[i]);
        }
        for (HumanBone b : HumanBone.ALL) if (on[b.ordinal()]) {
            float[] r = a[b.ordinal()];
            boolean arm = b.ordinal() >= HumanBone.LEFT_SHOULDER.ordinal();
            swingTwist(get(b), r[0], r[1], r[2], arm);
        }
        if (root) {
            Quaternionf r = new Quaternionf(q[0], -q[1], -q[2], q[3]);
            if (r.lengthSquared() > 0.01f) get(HumanBone.HIPS).set(r.normalize());
        }
        if (hands == 0) ground = true;
    }

    private static void swingTwist(Quaternionf out, float x, float y, float z, boolean alongX) {
        // half-angle tangents, the way Unity combines the two swing axes
        float lim = 3.0f;
        x = Math.max(-lim, Math.min(lim, x));
        y = Math.max(-lim, Math.min(lim, y));
        z = Math.max(-lim, Math.min(lim, z));
        if (alongX) out.set(0, (float) Math.tan(y / 2), (float) Math.tan(z / 2), 1).normalize().rotateX(x);
        else out.set((float) Math.tan(x / 2), 0, (float) Math.tan(z / 2), 1).normalize().rotateY(y);
    }

    public HumanPose set(HumanPose o) {
        for (int i = 0; i < rot.length; i++) rot[i].set(o.rot[i]);
        offset.set(o.offset);
        ground = o.ground;
        reach[0] = o.reach[0];
        reach[1] = o.reach[1];
        return this;
    }

    /** Moves towards another pose; used for smooth changes. */
    public void blend(HumanPose to, float f) {
        for (int i = 0; i < rot.length; i++) rot[i].slerp(to.rot[i], f);
        offset.lerp(to.offset, f);
        ground = to.ground;
        for (int i = 0; i < 2; i++) reach[i] += (to.reach[i] - reach[i]) * f;
    }
}
