package dev.vrcavatars.core;

import dev.vrcavatars.core.anim.*;
import dev.vrcavatars.core.model.*;
import dev.vrcavatars.core.vr.VrPose;
import org.joml.*;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class VrTest {
    static VrPose pose(float yaw, Vector3f left, Vector3f right, float headY) {
        VrPose v = new VrPose();
        v.yaw = yaw;
        Quaternionf w = new Quaternionf().rotationY((float) java.lang.Math.toRadians(-yaw));
        // devices look along -Z, the body along +Z
        Quaternionf look = new Quaternionf(w).rotateY((float) java.lang.Math.PI);
        v.head.set(0, headY, 0);
        v.headRot.set(look);
        v.left.set(w.transform(new Vector3f(left)));
        v.right.set(w.transform(new Vector3f(right)));
        v.leftRot.set(look);
        v.rightRot.set(look);
        v.hasLeft = v.hasRight = true;
        return v;
    }

    @Test void travelsThroughTheNetwork() {
        VrPose v = pose(123, new Vector3f(0.3f, 1.2f, 0.4f), new Vector3f(-0.2f, 1.7f, 0.3f), 1.55f);
        v.curl[3] = 0.4f;
        v.bow = VrPose.NOCKED;
        v.bowLeft = v.swapped = true;
        v.pull = 0.7f;
        v.arrow = 1234;
        byte[] b = v.encode();
        assertEquals(VrPose.BYTES, b.length);
        VrPose r = VrPose.decode(b);
        assertTrue(r.left.distance(v.left) < 0.002f && r.right.distance(v.right) < 0.002f);
        assertTrue(java.lang.Math.abs(r.headRot.dot(v.headRot)) > 0.9999f);
        assertEquals(123, r.yaw, 0.01f);
        assertEquals(0.4f, r.curl[3], 0.01f);
        assertTrue(r.bow == VrPose.NOCKED && r.bowLeft && r.swapped && r.arrow == 1234 && r.hasLeft && r.hasRight);
        assertEquals(0.7f, r.pull, 0.01f);
        assertNull(VrPose.decode(new byte[3]));
        Random rnd = new Random(5);
        for (int i = 0; i < 5000; i++) {
            rnd.nextBytes(b);
            VrPose x = VrPose.decode(b);
            if (x != null) assertTrue(x.head.isFinite() && x.leftRot.isFinite());
        }
        VrPose a = pose(350, v.left, v.right, 1.5f), c = pose(10, v.left, v.right, 1.5f);
        assertEquals(360, VrPose.between(a, c, 0.5f).yaw, 0.1f);
    }

    static Vector3f joint(Rig r, HumanBone b) {
        return r.global[r.model.human[b.ordinal()]].getTranslation(new Vector3f());
    }

    @Test void handsAndEyesReachTheirPlace() throws IOException {
        AvatarModel m = ConverterTest.archer();
        Rig rig = new Rig(m);
        Look l = Look.of(m, Map.of());
        HumanPose rest = new HumanPose();
        rig.pose(rest, l, 0, null, 0);
        Vector3f h = joint(rig, HumanBone.HEAD);
        Vector3f eye = new Matrix4f(rig.global[m.human[HumanBone.HEAD.ordinal()]]).invert().transformPosition(new Vector3f(h.x, m.eye, h.z + 0.08f * m.eye));
        float s = 1.62f / m.eye;
        List<BufferedImage> pictures = new ArrayList<>();
        Vector3f[][] hands = {{new Vector3f(0.25f, 1.15f, 0.35f), new Vector3f(-0.25f, 1.15f, 0.35f)}, {new Vector3f(0.15f, 1.35f, 0.4f), new Vector3f(-0.35f, 1.75f, 0.2f)},
                {new Vector3f(0.5f, 1.3f, 0.1f), new Vector3f(-0.12f, 1.0f, 0.3f)}, {new Vector3f(0.2f, 0.8f, 0.3f), new Vector3f(-0.2f, 0.8f, 0.3f)}};
        float[] heads = {1.62f, 1.62f, 1.6f, 1.05f};
        for (int i = 0; i < hands.length; i++) for (float yaw : new float[]{0, 130}) {
            VrPose v = pose(yaw, hands[i][0], hands[i][1], heads[i]);
            if (i == 1) Arrays.fill(v.curl, 1);
            HumanPose p = new HumanPose();
            p.ground = true;
            VrBody.apply(rig, p, l, v, s, eye, new float[]{1});
            rig.pose(p, l, 0, null, 0);
            Vector3f at = rig.global[m.human[HumanBone.HEAD.ordinal()]].transformPosition(new Vector3f(eye)).mul(s);
            assertEquals(heads[i], at.y, 0.02f, "eye level of pose " + i);
            assertTrue(new Vector2f(at.x, at.z).length() < 0.02f, "eyes above the feet: " + at);
            for (int k = 0; k < 2; k++) {
                Vector3f wrist = joint(rig, k == 0 ? HumanBone.LEFT_HAND : HumanBone.RIGHT_HAND).mul(s), want = new Vector3f(hands[i][k]).sub(0, 0, 0.11f);
                assertTrue(wrist.distance(want) < 0.03f, "pose " + i + " yaw " + yaw + " hand " + k + ": " + wrist + " instead of " + want);
                Vector3f finger = joint(rig, k == 0 ? HumanBone.L_MIDDLE1 : HumanBone.R_MIDDLE1).mul(s).sub(wrist).normalize();
                assertTrue(finger.z > 0.8f, "fingers point forward: " + finger);
                Vector3f thumb = joint(rig, k == 0 ? HumanBone.L_THUMB3 : HumanBone.R_THUMB3), little = joint(rig, k == 0 ? HumanBone.L_LITTLE1 : HumanBone.R_LITTLE1);
                assertTrue(thumb.y > little.y, "thumb on top");
                Vector3f elbow = joint(rig, k == 0 ? HumanBone.LEFT_LOWER_ARM : HumanBone.RIGHT_LOWER_ARM).mul(s);
                if (i == 0) assertTrue(elbow.y < joint(rig, k == 0 ? HumanBone.LEFT_UPPER_ARM : HumanBone.RIGHT_UPPER_ARM).y * s, "elbow below the shoulder: " + elbow);
            }
            for (HumanBone f : new HumanBone[]{HumanBone.LEFT_FOOT, HumanBone.RIGHT_FOOT}) assertTrue(joint(rig, f).y * s < 0.25f, "foot on the ground: " + joint(rig, f));
            if (yaw == 0) for (float view : new float[]{0.4f, 1.6f}) pictures.add(Preview.render(m, Map.of("Jacket", 1f), p, 0, null, view, 420, 760));
        }
        new File("build/preview").mkdirs();
        ImageIO.write(Preview.row(pictures), "png", new File("build/preview/vr.png"));
    }

    @Test void longArmsAreLearned() throws IOException {
        AvatarModel m = ConverterTest.archer();
        Rig rig = new Rig(m);
        Look l = Look.of(m, Map.of());
        rig.pose(new HumanPose(), l, 0, null, 0);
        Vector3f h = joint(rig, HumanBone.HEAD);
        Vector3f eye = new Matrix4f(rig.global[m.human[HumanBone.HEAD.ordinal()]]).invert().transformPosition(new Vector3f(h.x, m.eye, h.z + 0.08f * m.eye));
        float s = 1.62f / m.eye;
        float own = joint(rig, HumanBone.LEFT_UPPER_ARM).distance(joint(rig, HumanBone.LEFT_LOWER_ARM)) * s + joint(rig, HumanBone.LEFT_LOWER_ARM).distance(joint(rig, HumanBone.LEFT_HAND)) * s;
        float[] learned = {1};
        // stretched forward, further than the avatar could reach
        VrPose v = pose(0, new Vector3f(0.2f, 1.35f, 0.52f), new Vector3f(-0.2f, 1.35f, 0.3f), 1.62f);
        for (int i = 0; i < 100; i++) {
            HumanPose p = new HumanPose();
            p.ground = true;
            VrBody.apply(rig, p, l, v, s, eye, learned);
            rig.pose(p, l, 0, null, 0);
            Vector3f wrist = joint(rig, HumanBone.LEFT_HAND).mul(s);
            assertTrue(wrist.distance(new Vector3f(0.2f, 1.35f, 0.41f)) < 0.03f, "left behind at " + wrist);
        }
        System.out.printf("avatar's arm %.2f m, made %.2f times as long%n", own, learned[0]);
        assertTrue(learned[0] > 1.02f && learned[0] <= 1.15f);
        // and stays that long when the arm is bent again
        HumanPose p = new HumanPose();
        VrBody.apply(rig, p, l, pose(0, new Vector3f(0.2f, 1.2f, 0.35f), new Vector3f(-0.2f, 1.2f, 0.35f), 1.62f), s, eye, learned);
        assertEquals(learned[0], p.reach[0], 1e-4f);
        assertEquals(learned[0], p.reach[1], 1e-4f);
    }

    @Test void surviveAnyInput() throws IOException {
        AvatarModel m = ConverterTest.archer();
        Rig rig = new Rig(m);
        Look l = Look.of(m, Map.of());
        Random r = new Random(9);
        for (int i = 0; i < 400; i++) {
            VrPose v = new VrPose();
            for (Vector3f q : new Vector3f[]{v.head, v.left, v.right}) q.set(r.nextFloat() * 6 - 3, r.nextFloat() * 6 - 3, r.nextFloat() * 6 - 3);
            for (Quaternionf q : new Quaternionf[]{v.headRot, v.leftRot, v.rightRot}) q.set(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f).normalize();
            v.hasLeft = v.hasRight = true;
            HumanPose p = new HumanPose();
            p.ground = i % 2 == 0;
            VrBody.apply(rig, p, l, v, 0.9f, new Vector3f(0, 0.1f, 0.1f), new float[]{1});
            rig.pose(p, l, 0, null, 0);
            for (Matrix4f g : rig.global) assertTrue(g.isFinite());
        }
    }
}
