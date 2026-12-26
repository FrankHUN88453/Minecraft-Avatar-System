package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Clip;
import dev.vrcavatars.core.model.AvatarModel.Constraint;
import dev.vrcavatars.core.model.AvatarModel.Curve;
import dev.vrcavatars.core.model.AvatarModel.Node;
import dev.vrcavatars.core.model.AvatarModel.Part;
import dev.vrcavatars.core.model.HumanBone;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;

/** The skeleton of one shown avatar: turns a pose and a look into bone matrices and skinned vertices. */
public final class Rig {
    public final AvatarModel model;
    public final Matrix4f[] global;
    final Quaternionf[] localRot, globalRot;
    private final Vector3f[] pos, scale;
    /** Rotation of each human bone away from the T-pose, in avatar axes, as last posed. */
    public final Quaternionf[] delta = new Quaternionf[HumanBone.ALL.length];
    private final Quaternionf[] tpose = new Quaternionf[HumanBone.ALL.length];
    private final int[] humanAt;
    /** Every bone between each shoulder and hand, helpers for twisting included; moving them apart makes the arm longer without pulling at the wrist. */
    private final int[][] arms = new int[2][];
    private final float floor, restHips;
    private float lift;
    /** How far the jaw bone is open, 0..1; only for avatars whose mouth has no shapes. */
    public float jaw;

    public Rig(AvatarModel m) {
        model = m;
        int n = m.nodes.size();
        global = new Matrix4f[n];
        localRot = new Quaternionf[n];
        globalRot = new Quaternionf[n];
        pos = new Vector3f[n];
        scale = new Vector3f[n];
        for (int i = 0; i < delta.length; i++) delta[i] = new Quaternionf();
        humanAt = new int[n];
        Arrays.fill(humanAt, -1);
        for (int i = 0; i < n; i++) {
            global[i] = new Matrix4f();
            localRot[i] = new Quaternionf();
            globalRot[i] = new Quaternionf();
            pos[i] = new Vector3f();
            scale[i] = new Vector3f();
        }
        rest();
        for (int i = 0; i < n; i++) node(i);
        floor = lowest();
        restHips = m.human[0] >= 0 ? global[m.human[0]].m31() - floor : 0;
        for (int s = 0; s < 2; s++) {
            int hand = m.human[(s == 0 ? HumanBone.LEFT_HAND : HumanBone.RIGHT_HAND).ordinal()], top = m.human[(s == 0 ? HumanBone.LEFT_UPPER_ARM : HumanBone.RIGHT_UPPER_ARM).ordinal()];
            java.util.List<Integer> chain = new java.util.ArrayList<>();
            boolean[] in = new boolean[n];
            if (top >= 0 && hand >= 0) for (int k = top + 1; k < n; k++) {
                int p = m.nodes.get(k).parent;
                // everything under the shoulder joint, but nothing beyond the hand itself
                if (p == top || p >= 0 && p != hand && in[p]) {
                    in[k] = true;
                    chain.add(k);
                }
            }
            arms[s] = top < 0 ? new int[0] : chain.stream().mapToInt(k -> k).toArray();
        }
        Quaternionf[] fix = new Quaternionf[HumanBone.ALL.length];
        for (HumanBone b : HumanBone.ALL) {
            int k = b.ordinal(), at = m.human[k];
            Quaternionf parent = b.parent == null ? new Quaternionf() : fix[b.parent.ordinal()];
            fix[k] = parent;
            HumanBone child = switch (b) {
                case LEFT_UPPER_ARM -> HumanBone.LEFT_LOWER_ARM;
                case LEFT_LOWER_ARM -> HumanBone.LEFT_HAND;
                case RIGHT_UPPER_ARM -> HumanBone.RIGHT_LOWER_ARM;
                case RIGHT_LOWER_ARM -> HumanBone.RIGHT_HAND;
                default -> null;
            };
            if (at < 0) continue;
            humanAt[at] = k;
            if (child != null && m.human[child.ordinal()] >= 0) {
                Vector3f d = global[m.human[child.ordinal()]].getTranslation(new Vector3f()).sub(global[at].getTranslation(new Vector3f()));
                if (d.lengthSquared() > 1e-10f) fix[k] = new Quaternionf().rotationTo(d.normalize(), new Vector3f(b.unity.startsWith("Left") ? 1 : -1, 0, 0));
            }
            tpose[k] = new Quaternionf(fix[k]).mul(globalRot[at]);
        }
    }

    private void rest() {
        for (int i = 0; i < global.length; i++) {
            Node d = model.nodes.get(i);
            pos[i].set(d.px, d.py, d.pz);
            scale[i].set(d.sx, d.sy, d.sz);
            localRot[i].set(d.qx, d.qy, d.qz, d.qw);
        }
    }

    void node(int i) {
        int p = model.nodes.get(i).parent;
        if (p < 0) {
            global[i].translationRotateScale(pos[i], localRot[i], scale[i]);
            globalRot[i].set(localRot[i]);
        } else {
            global[p].translate(pos[i], global[i]).rotate(localRot[i]).scale(scale[i]);
            globalRot[p].mul(localRot[i], globalRot[i]);
        }
    }

    private float lowest() {
        float y = Float.MAX_VALUE;
        for (int h : model.human) if (h >= 0) y = Math.min(y, global[h].m31());
        return y == Float.MAX_VALUE ? 0 : y;
    }

    /** Computes all bone matrices. {@code action} is an optional one-shot clip at {@code actionTime}. */
    public void pose(HumanPose pose, Look look, float time, Clip action, float actionTime) {
        rest();
        for (Clip c : look.moving) bones(c, c.length > 0 ? (c.loop ? time % c.length : Math.min(time, c.length)) : 0);
        if (action != null) bones(action, actionTime);
        int jawAt = model.mouth.jaw;
        boolean closedOnly = jaw <= 0 || jawAt < 0;
        if (!closedOnly && humanAt[jawAt] < 0) {
            Quaternionf open = new Quaternionf(model.mouth.qx, model.mouth.qy, model.mouth.qz, model.mouth.qw);
            if (open.lengthSquared() > 1e-6f) localRot[jawAt].slerp(open.normalize(), jaw);
        }
        for (int s = 0; s < 2; s++) if (pose.reach[s] != 1) for (int k : arms[s]) pos[k].mul(pose.reach[s]);
        Quaternionf[] d = delta;
        for (HumanBone b : HumanBone.ALL) {
            int k = b.ordinal();
            d[k] = b.parent == null ? new Quaternionf() : new Quaternionf(d[b.parent.ordinal()]);
            if (model.human[k] >= 0 || b == HumanBone.HIPS) d[k].mul(pose.rot[k]);
        }
        if (!closedOnly && humanAt[jawAt] == HumanBone.JAW.ordinal()) d[HumanBone.JAW.ordinal()].rotateX(0.25f * jaw);
        Quaternionf inv = new Quaternionf();
        for (int i = 0; i < global.length; i++) {
            int h = humanAt[i], p = model.nodes.get(i).parent;
            if (h >= 0) {
                if (p >= 0) globalRot[p].conjugate(inv); else inv.identity();
                inv.mul(d[h], localRot[i]).mul(tpose[h]).normalize();
            }
            node(i);
            if (h == HumanBone.HIPS.ordinal()) shift(i, pose.offset.x, pose.offset.y, pose.offset.z);
        }
        lift = 0;
        int hips = model.human[HumanBone.HIPS.ordinal()];
        if (pose.ground && hips >= 0) {
            // the hips have flesh around them, so keep that joint a little above the floor
            float low = Math.min(lowest(), global[hips].m31() - 0.09f);
            lift = floor - low;
            shift(hips, 0, lift, 0);
            for (int i = hips + 1; i < global.length; i++) node(i);
        }
        if (look.height != 0 && hips >= 0) {
            shift(hips, 0, look.height * restHips, 0);
            for (int i = hips + 1; i < global.length; i++) node(i);
        }
        constraints(look, action, actionTime);
    }

    /** Vertical correction applied by the last grounded pose. */
    public float lift() {
        return lift;
    }

    private void shift(int i, float x, float y, float z) {
        if (x == 0 && y == 0 && z == 0) return;
        int p = model.nodes.get(i).parent;
        Vector3f g = global[i].getTranslation(new Vector3f()).add(x, y, z);
        if (p >= 0) new Matrix4f(global[p]).invert().transformPosition(g);
        pos[i].set(g);
        node(i);
    }

    private void bones(Clip c, float t) {
        for (Curve k : c.curves) {
            int i = k.index();
            switch (k.target()) {
                case POSITION -> pos[i].setComponent(k.sub(), k.at(t));
                case SCALE -> scale[i].setComponent(k.sub(), k.at(t));
                default -> { }
            }
        }
        for (int a = 0; a < c.curves.size(); a++) {
            Curve k = c.curves.get(a);
            if (k.sub() != 0) continue;
            if (k.target() == AvatarModel.Target.EULER && a + 2 < c.curves.size()) {
                // Unity order: Z, then X, then Y; values are already mirrored
                float x = (float) Math.toRadians(k.at(t)), y = (float) Math.toRadians(c.curves.get(a + 1).at(t)), z = (float) Math.toRadians(c.curves.get(a + 2).at(t));
                localRot[k.index()].rotationYXZ(y, x, z);
            } else if (k.target() == AvatarModel.Target.QUATERNION && a + 3 < c.curves.size()) {
                Quaternionf q = localRot[k.index()].set(k.at(t), c.curves.get(a + 1).at(t), c.curves.get(a + 2).at(t), c.curves.get(a + 3).at(t));
                if (q.lengthSquared() > 1e-6f) q.normalize(); else q.identity();
            }
        }
    }

    private void constraints(Look look, Clip action, float t) {
        // constraints may depend on each other in any order; a second round settles them
        for (int round = 0; round < 2; round++) for (int c = 0; c < model.constraints.size(); c++) {
            Constraint k = model.constraints.get(c);
            float[] w = look.constraintWeights[c];
            if (action != null) {
                float[] o = w;
                for (Curve v : action.curves) if (v.target() == AvatarModel.Target.CONSTRAINT && v.index() == c) {
                    if (o == w) w = w.clone();
                    w[v.sub()] = v.at(t);
                }
            }
            int best = -1;
            for (int s = 0; s < k.sources.length; s++) if (k.sources[s] >= 0 && w[s] > 0.001f && (best < 0 || w[s] > w[best])) best = s;
            if (best < 0 || k.weight <= 0) continue;
            int src = k.sources[best], o = best * 7, n = k.node;
            Vector3f at = globalRot[src].transform(new Vector3f(k.offsets[o], k.offsets[o + 1], k.offsets[o + 2])).add(global[src].m30(), global[src].m31(), global[src].m32());
            Vector3f size = global[n].getScale(new Vector3f());
            if (!k.position) global[n].getTranslation(at);
            else if (!k.rotation) at.set(k.offsets[o], k.offsets[o + 1], k.offsets[o + 2]).add(global[src].m30(), global[src].m31(), global[src].m32());
            if (k.rotation) globalRot[src].mul(new Quaternionf(k.offsets[o + 3], k.offsets[o + 4], k.offsets[o + 5], k.offsets[o + 6]), globalRot[n]);
            global[n].translationRotateScale(at, globalRot[n], size);
            below(n);
        }
    }

    /** Recomputes everything under a node whose matrix was set directly. */
    void below(int n) {
        boolean[] dirty = new boolean[global.length];
        dirty[n] = true;
        for (int i = n + 1; i < global.length; i++) {
            int p = model.nodes.get(i).parent;
            if (p >= 0 && dirty[p]) {
                dirty[i] = true;
                node(i);
            }
        }
    }

    /** Base vertices with the shapes applied; feed the result to {@link #skin}. */
    public static float[] morph(Part p, float[] weights) {
        float[] out = p.position.clone();
        for (int s = 0; s < weights.length; s++) {
            float w = weights[s];
            if (Math.abs(w) < 1e-4f) continue;
            AvatarModel.Shape h = p.shapes.get(s);
            for (int i = 0; i < h.index.length; i++) {
                int v = h.index[i] * 3;
                out[v] += h.delta[i * 3] * w;
                out[v + 1] += h.delta[i * 3 + 1] * w;
                out[v + 2] += h.delta[i * 3 + 2] * w;
            }
        }
        return out;
    }

    public void skin(Part p, float[] base, float[] outPos, float[] outNrm) {
        int nb = p.bones.length;
        float[] m = new float[nb * 12];
        Matrix4f t = new Matrix4f(), ib = new Matrix4f();
        for (int b = 0; b < nb; b++) {
            ib.set(p.inverseBind, b * 16);
            global[p.bones[b]].mul(ib, t);
            int o = b * 12;
            m[o] = t.m00(); m[o + 1] = t.m10(); m[o + 2] = t.m20(); m[o + 3] = t.m30();
            m[o + 4] = t.m01(); m[o + 5] = t.m11(); m[o + 6] = t.m21(); m[o + 7] = t.m31();
            m[o + 8] = t.m02(); m[o + 9] = t.m12(); m[o + 10] = t.m22(); m[o + 11] = t.m32();
        }
        float[] nrm = p.normal, weight = p.boneWeight;
        int[] index = p.boneIndex;
        for (int v = 0, n = p.vertexCount(); v < n; v++) {
            float a = 0, b = 0, c = 0, d = 0, e = 0, f = 0, g = 0, h = 0, i = 0, j = 0, k = 0, l = 0;
            for (int q = v * 4; q < v * 4 + 4; q++) {
                float w = weight[q];
                if (w == 0) continue;
                int o = index[q] * 12;
                a += m[o] * w; b += m[o + 1] * w; c += m[o + 2] * w; d += m[o + 3] * w;
                e += m[o + 4] * w; f += m[o + 5] * w; g += m[o + 6] * w; h += m[o + 7] * w;
                i += m[o + 8] * w; j += m[o + 9] * w; k += m[o + 10] * w; l += m[o + 11] * w;
            }
            int o = v * 3;
            float x = base[o], y = base[o + 1], z = base[o + 2];
            outPos[o] = a * x + b * y + c * z + d;
            outPos[o + 1] = e * x + f * y + g * z + h;
            outPos[o + 2] = i * x + j * y + k * z + l;
            x = nrm[o]; y = nrm[o + 1]; z = nrm[o + 2];
            float nx = a * x + b * y + c * z, ny = e * x + f * y + g * z, nz = i * x + j * y + k * z;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-12f) { nx = 0; ny = 1; nz = 0; len = 1; }
            outNrm[o] = nx / len;
            outNrm[o + 1] = ny / len;
            outNrm[o + 2] = nz / len;
        }
    }
}
