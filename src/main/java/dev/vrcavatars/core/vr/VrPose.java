package dev.vrcavatars.core.vr;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.ByteBuffer;

/**
 * Where the head and hands of a player in VR are, and how far the fingers are bent. Positions are in blocks from the player's feet along
 * the world's axes. Rotations are those of the devices: -Z points forward, Y up.
 */
public final class VrPose {
    public static final int BYTES = 62;
    private static final float BLOCK = 1024;

    public final Vector3f head = new Vector3f(0, 1.62f, 0), left = new Vector3f(), right = new Vector3f();
    public final Quaternionf headRot = new Quaternionf(), leftRot = new Quaternionf(), rightRot = new Quaternionf();
    /** Eye level when standing upright, in blocks. */
    public float height = 1.62f;
    /** Direction of the body in degrees, as Minecraft counts them. */
    public float yaw;
    /** 0 straight to 1 bent: thumb to little finger of the left hand, then of the right one. */
    public final float[] curl = new float[10];
    /** Whether that hand is tracked. */
    public boolean hasLeft, hasRight;
    /** The main hand is the left one. */
    public boolean swapped;
    /** In VR a bow takes both hands: one holds it, the other the arrow. */
    public static final int NO_BOW = 0, LOOSE = 1, NOCKED = 2;
    public int bow;
    /** Which hand has the bow, how far it is drawn (0..1) and the item id of the arrow, 0 for none. */
    public boolean bowLeft;
    public float pull;
    public int arrow;

    public byte[] encode() {
        ByteBuffer b = ByteBuffer.allocate(BYTES);
        for (Vector3f v : new Vector3f[]{head, left, right}) for (int i = 0; i < 3; i++) b.putShort(small(v.get(i) * BLOCK));
        for (Quaternionf q : new Quaternionf[]{headRot, leftRot, rightRot}) for (float f : new float[]{q.x, q.y, q.z, q.w}) b.putShort(small(f * 32767));
        b.putShort(small(height * BLOCK));
        b.putShort((short) Math.round(yaw / 360 * 65536));
        for (float c : curl) b.put((byte) Math.round(Math.max(0, Math.min(1, c)) * 255));
        b.put((byte) ((hasLeft ? 1 : 0) | (hasRight ? 2 : 0) | (swapped ? 4 : 0) | (bowLeft ? 8 : 0) | bow << 4));
        b.put((byte) Math.round(Math.max(0, Math.min(1, pull)) * 255));
        b.putInt(arrow);
        return b.array();
    }

    private static short small(float v) {
        return (short) Math.max(-32767, Math.min(32767, Math.round(v)));
    }

    /** Reads what another player sent; null when it makes no sense. */
    public static VrPose decode(byte[] data) {
        if (data.length != BYTES) return null;
        ByteBuffer b = ByteBuffer.wrap(data);
        VrPose p = new VrPose();
        for (Vector3f v : new Vector3f[]{p.head, p.left, p.right}) {
            v.set(b.getShort() / BLOCK, b.getShort() / BLOCK, b.getShort() / BLOCK);
            // nobody's arms are that long
            if (v.lengthSquared() > 20 * 20) return null;
        }
        for (Quaternionf q : new Quaternionf[]{p.headRot, p.leftRot, p.rightRot}) {
            q.set(b.getShort() / 32767f, b.getShort() / 32767f, b.getShort() / 32767f, b.getShort() / 32767f);
            if (q.lengthSquared() < 0.25f) return null;
            q.normalize();
        }
        p.height = b.getShort() / BLOCK;
        if (p.height < 0.2f || p.height > 20) return null;
        p.yaw = b.getShort() / 65536f * 360;
        for (int i = 0; i < 10; i++) p.curl[i] = (b.get() & 255) / 255f;
        int f = b.get();
        p.hasLeft = (f & 1) != 0;
        p.hasRight = (f & 2) != 0;
        p.swapped = (f & 4) != 0;
        p.bowLeft = (f & 8) != 0;
        p.bow = f >> 4 & 3;
        if (p.bow > NOCKED) return null;
        p.pull = (b.get() & 255) / 255f;
        p.arrow = b.getInt();
        return p;
    }

    /** Between two moments; {@code t} runs from 0 to 1. */
    public static VrPose between(VrPose a, VrPose b, float t) {
        VrPose p = new VrPose();
        a.head.lerp(b.head, t, p.head);
        a.left.lerp(b.left, t, p.left);
        a.right.lerp(b.right, t, p.right);
        a.headRot.slerp(b.headRot, t, p.headRot);
        a.leftRot.slerp(b.leftRot, t, p.leftRot);
        a.rightRot.slerp(b.rightRot, t, p.rightRot);
        p.height = a.height + (b.height - a.height) * t;
        float turn = (b.yaw - a.yaw) % 360;
        if (turn > 180) turn -= 360;
        if (turn < -180) turn += 360;
        p.yaw = a.yaw + turn * t;
        for (int i = 0; i < 10; i++) p.curl[i] = a.curl[i] + (b.curl[i] - a.curl[i]) * t;
        p.hasLeft = b.hasLeft;
        p.hasRight = b.hasRight;
        p.swapped = b.swapped;
        p.bow = b.bow;
        p.bowLeft = b.bowLeft;
        p.arrow = b.arrow;
        p.pull = a.bow == b.bow ? a.pull + (b.pull - a.pull) * t : b.pull;
        return p;
    }
}
