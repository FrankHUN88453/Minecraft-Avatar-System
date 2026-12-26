package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Spring;
import dev.vrcavatars.core.model.HumanBone;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Swinging tails, ears, hair and straps. Works in avatar space; movement of the avatar itself is fed in with {@link #move}. */
public final class SpringSim {
    private static final float STEP = 1 / 60f;
    private final Rig rig;
    /** Current and previous tip position per chain link. */
    private final Vector3f[][] cur, prev;
    /** Chains hanging from the hips, i.e. tails. */
    private final boolean[] lower;
    private final float size;
    private boolean fresh = true;
    private float left;

    public SpringSim(Rig rig) {
        this.rig = rig;
        int n = rig.model.springs.size();
        size = rig.model.height;
        lower = new boolean[n];
        for (int i = 0; i < n; i++) for (int p = rig.model.springs.get(i).chain[0]; p >= 0; p = rig.model.nodes.get(p).parent) {
            if (p == rig.model.human[HumanBone.HIPS.ordinal()]) lower[i] = true;
            int q = p;
            if (java.util.Arrays.stream(rig.model.human).anyMatch(h -> h == q)) break;
        }
        cur = new Vector3f[n][];
        prev = new Vector3f[n][];
        for (int i = 0; i < n; i++) {
            int l = rig.model.springs.get(i).chain.length;
            cur[i] = new Vector3f[l];
            prev[i] = new Vector3f[l];
            for (int k = 0; k < l; k++) {
                cur[i][k] = new Vector3f();
                prev[i][k] = new Vector3f();
            }
        }
    }

    public void reset() {
        fresh = true;
    }

    /** Metres and radians per second that hair and tails feel at most. Minecraft's players walk three times as fast as people do. */
    private static final float SPEED = 0.38f, TURN = 1.6f;
    /** 1 is normal, 0 means that only the avatar's own movements are felt. */
    public float strength = 1;

    /**
     * Call when the avatar moved: {@code change} takes old avatar space to new avatar space, {@code dt} is the time that took. Large jumps
     * restart the simulation.
     */
    public void move(Matrix4f change, float dt) {
        Vector3f way = change.getTranslation(new Vector3f());
        if (!change.isFinite() || way.length() > 3) {
            reset();
            return;
        }
        dt = Math.max(1e-3f, dt);
        way.mul(soften(way.length() / dt, SPEED) * strength);
        Quaternionf turn = change.getNormalizedRotation(new Quaternionf());
        float angle = 2 * (float) Math.acos(Math.min(1, Math.abs(turn.w)));
        turn = new Quaternionf().slerp(turn, soften(angle / dt, TURN) * Math.min(1, strength));
        Matrix4f felt = new Matrix4f().translation(way).rotate(turn);
        for (int i = 0; i < cur.length; i++) {
            float follow = Math.min(1, Math.max(0.25f, rig.model.springs.get(i).immobile));
            for (int k = 0; k < cur[i].length; k++) for (Vector3f v : new Vector3f[]{cur[i][k], prev[i][k]}) {
                Vector3f m = felt.transformPosition(new Vector3f(v));
                v.set(m.lerp(v, follow));
            }
        }
    }

    /** Factor that leaves slow movement as it is and lets fast movement approach a limit. */
    private static float soften(float speed, float most) {
        return speed < 1e-4f ? 1 : most * (float) Math.tanh(speed / most) / speed;
    }

    /** Bends the chains of an already posed rig. */
    public void step(float dt) {
        if (cur.length == 0) return;
        if (fresh) {
            for (int i = 0; i < cur.length; i++) for (int k = 0; k < cur[i].length; k++) {
                tip(i, k, cur[i][k]);
                prev[i][k].set(cur[i][k]);
            }
            fresh = false;
            left = 0;
        }
        left = Math.min(left + Math.max(0, dt), 0.1f);
        int steps = 0;
        for (; left >= STEP; left -= STEP) steps++;
        for (int i = 0; i < cur.length; i++) chain(i, steps);
    }

    private int last(int i) {
        return rig.model.springs.get(i).chain.length - 1;
    }

    /** Where the end of link k would be without swinging. */
    private void tip(int i, int k, Vector3f out) {
        int[] c = rig.model.springs.get(i).chain;
        if (k < last(i)) rig.global[c[k + 1]].getTranslation(out);
        else rig.global[c[k]].getTranslation(out);
    }

    private void chain(int i, int steps) {
        Spring s = rig.model.springs.get(i);
        int[] c = s.chain;
        float pull = Math.min(0.95f, Math.max(0.02f, s.pull * 0.45f)), keep = Math.min(0.97f, 0.55f + 0.42f * Math.max(0, s.spring));
        float limit = (float) Math.toRadians(Math.min(180, Math.max(1, s.maxAngle)));
        Vector3f head = new Vector3f(), rest = new Vector3f(), next = new Vector3f(), a = new Vector3f(), b = new Vector3f();
        Quaternionf q = new Quaternionf(), inv = new Quaternionf();
        for (int k = 0; k < c.length; k++) {
            int n = c[k];
            rig.node(n);
            if (k == last(i)) break;
            rig.node(c[k + 1]);
            rig.global[n].getTranslation(head);
            tip(i, k, rest);
            a.set(rest).sub(head);
            float len = a.length();
            if (len < 1e-5f) continue;
            for (int t = 0; t < steps; t++) {
                next.set(cur[i][k]).sub(prev[i][k]).mul(keep).add(cur[i][k]);
                next.lerp(rest, pull);
                next.y -= s.gravity * len * 0.08f;
                b.set(next).sub(head);
                if (b.lengthSquared() < 1e-12f) b.set(a);
                b.normalize(len);
                if (lower[i] && k > 0) keepOut(b, head, rest, len);
                prev[i][k].set(cur[i][k]);
                cur[i][k].set(head).add(b);
            }
            b.set(cur[i][k]).sub(head);
            if (!(b.lengthSquared() > 1e-12f) || !b.isFinite()) {
                cur[i][k].set(rest);
                prev[i][k].set(rest);
                continue;
            }
            q.rotationTo(a, b);
            float ang = 2 * (float) Math.acos(Math.min(1, Math.abs(q.w)));
            if (ang > limit) {
                q.set(new Quaternionf().slerp(q, limit / ang));
                cur[i][k].set(q.transform(b.set(a))).add(head);
            }
            int p = rig.model.nodes.get(n).parent;
            if (p >= 0) rig.globalRot[p].conjugate(inv); else inv.identity();
            rig.localRot[n].set(inv.mul(q).mul(rig.globalRot[n])).normalize();
            rig.node(n);
        }
        // side branches hanging off the chain
        rig.below(c[0]);
    }

    /** Pushes a tip out of the hips and thighs, unless that is where it belongs. */
    private void keepOut(Vector3f b, Vector3f head, Vector3f rest, float len) {
        Vector3f p = new Vector3f(head).add(b), u = new Vector3f(), v = new Vector3f();
        for (HumanBone[] c : BODY) {
            int x = rig.model.human[c[0].ordinal()], y = rig.model.human[c[1].ordinal()];
            if (x < 0 || y < 0) continue;
            float r = c[2] == null ? size * 0.075f : size * 0.052f;
            rig.global[x].getTranslation(u);
            rig.global[y].getTranslation(v).sub(u);
            if (near(u, v, rest).distance(rest) < r * 1.05f) continue;
            Vector3f n = near(u, v, p), d = new Vector3f(p).sub(n);
            float l = d.length();
            if (l >= r || l < 1e-6f) continue;
            // leave towards the side the tail starts from, so it cannot slip through to the front
            Vector3f out = new Vector3f(rest).sub(near(u, v, rest)).normalize();
            p.set(n).add(out.mul(0.6f * r).add(d.mul(r / l))).sub(head);
            b.set(p.normalize(len));
            p.set(head).add(b);
        }
    }

    private static Vector3f near(Vector3f a, Vector3f ab, Vector3f p) {
        float t = new Vector3f(p).sub(a).dot(ab) / Math.max(1e-8f, ab.lengthSquared());
        return new Vector3f(ab).mul(Math.min(1, Math.max(0, t))).add(a);
    }

    private static final HumanBone[][] BODY = {{HumanBone.HIPS, HumanBone.SPINE, null}, {HumanBone.LEFT_UPPER_LEG, HumanBone.LEFT_LOWER_LEG, HumanBone.HIPS}, {HumanBone.RIGHT_UPPER_LEG, HumanBone.RIGHT_LOWER_LEG, HumanBone.HIPS}};

    /** Average distance the tips have moved in the last step. */
    public float unrest() {
        float sum = 0;
        int n = 0;
        for (int i = 0; i < cur.length; i++) for (int k = 0; k < cur[i].length - 1; k++, n++) sum += cur[i][k].distance(prev[i][k]);
        return n == 0 ? 0 : sum / n;
    }

    boolean finite() {
        for (Vector3f[] v : cur) for (Vector3f p : v) if (!p.isFinite()) return false;
        return true;
    }

    AvatarModel model() {
        return rig.model;
    }
}
