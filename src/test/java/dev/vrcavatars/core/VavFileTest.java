package dev.vrcavatars.core;

import dev.vrcavatars.core.anim.*;
import dev.vrcavatars.core.model.*;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

class VavFileTest {
    /** Smallest valid avatar: one triangle on one bone, with a two-link tail. */
    static AvatarModel tiny() {
        AvatarModel m = new AvatarModel();
        m.name = "tiny";
        for (int i = 0; i < 4; i++) {
            AvatarModel.Node n = new AvatarModel.Node();
            n.name = "n" + i;
            n.parent = i - 1;
            n.py = i == 0 ? 0 : 0.5f;
            n.pz = i > 1 ? -0.3f : 0;
            m.nodes.add(n);
        }
        m.human[0] = 0;
        AvatarModel.Mat mat = new AvatarModel.Mat();
        m.materials.add(mat);
        AvatarModel.Part p = new AvatarModel.Part();
        p.name = "Pants";
        p.position = new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0};
        p.normal = new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1};
        p.uv = new float[6];
        p.triangles = new int[][]{{0, 1, 2}};
        p.materials = new int[]{0};
        p.bones = new int[]{0};
        p.inverseBind = new Matrix4f().get(new float[16]);
        p.boneIndex = new int[12];
        p.boneWeight = new float[12];
        for (int i = 0; i < 3; i++) p.boneWeight[i * 4] = 1;
        AvatarModel.Shape sh = new AvatarModel.Shape();
        sh.name = "vrc.v_aa";
        sh.index = new int[]{1};
        sh.delta = new float[]{0, 0.1f, 0};
        p.shapes.add(sh);
        m.mouth.part = 0;
        m.mouth.visemes[10] = 0;
        m.mouth.jaw = 2;
        m.parts.add(p);
        AvatarModel.Spring s = new AvatarModel.Spring();
        s.chain = new int[]{1, 2, 3};
        s.pull = 0.2f; s.spring = 0.5f; s.maxAngle = 90;
        m.springs.add(s);
        m.covers.add(new int[]{0});
        return m;
    }

    static byte[] pack(byte[] raw, int claimed) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] good = VavFile.write(tiny());
        o.write(good, 0, 4);
        o.write(ByteBuffer.allocate(4).putInt(claimed).array());
        try (DeflaterOutputStream z = new DeflaterOutputStream(o)) { z.write(raw); }
        return o.toByteArray();
    }

    @Test void roundTrip() throws IOException {
        byte[] a = VavFile.write(tiny());
        AvatarModel m = VavFile.read(a, VavFile.MAX_DECODED);
        assertArrayEquals(a, VavFile.write(m));
        assertEquals("Pants", m.parts.get(0).name);
        assertEquals(64, VavFile.hash(a).length());
    }

    @Test void hostileFilesAreRejected() throws IOException {
        byte[] good = VavFile.write(tiny());
        byte[] raw;
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(good, 8, good.length - 8))) { raw = in.readAllBytes(); }
        assertThrows(IOException.class, () -> VavFile.read(new byte[0], 1 << 20));
        assertThrows(IOException.class, () -> VavFile.read(new byte[100], 1 << 20));
        assertThrows(IOException.class, () -> VavFile.read(good, 50), "over the limit");
        byte[] bomb = pack(new byte[4 << 20], 100);
        assertThrows(IOException.class, () -> VavFile.read(bomb, 1 << 20));
        byte[] liar = pack(raw, Integer.MAX_VALUE);
        assertThrows(IOException.class, () -> VavFile.read(liar, VavFile.MAX_DECODED));
        // any damaged field must end in IOException or a still valid model, never in another exception
        Random r = new Random(7);
        int rejected = 0;
        for (int i = 0; i < 20000; i++) {
            byte[] c = raw.clone();
            int at = r.nextInt(c.length - 4);
            if (i % 2 == 0) ByteBuffer.wrap(c).putInt(at, i % 4 == 0 ? Integer.MAX_VALUE : r.nextInt());
            else c[at] = (byte) r.nextInt();
            byte[] f = pack(c, c.length);
            try {
                AvatarModel m = VavFile.read(f, VavFile.MAX_DECODED);
                Look l = Look.of(m, Map.of());
                Rig rig = new Rig(m);
                rig.pose(new HumanPose(), l, 0, null, 0);
            } catch (IOException e) {
                rejected++;
            }
        }
        assertTrue(rejected > 2000, "rejected " + rejected);
    }

    @Test void springsSurviveJumps() {
        AvatarModel m = tiny();
        Rig rig = new Rig(m);
        SpringSim s = new SpringSim(rig);
        Look l = Look.of(m, Map.of());
        float swing = 0;
        for (int i = 0; i < 300; i++) {
            rig.pose(new HumanPose(), l, 0, null, 0);
            float before = rig.global[3].m32();
            if (i == 100) s.move(new Matrix4f().translation(100, 0, 0), 1 / 60f);
            else if (i == 150) s.move(new Matrix4f().translation(Float.NaN, 0, 0), 1 / 60f);
            else if (i > 200 && i < 230) s.move(new Matrix4f().translation(0, 0, -0.1f), 1 / 60f);
            s.step(1 / 60f);
            assertTrue(rig.global[3].isFinite());
            if (i > 200) swing = Math.max(swing, Math.abs(rig.global[3].m32() - before) + Math.abs(rig.global[3].m31() - 1.5f));
        }
        assertTrue(swing > 0.02f, "the tail moves: " + swing);
        rig.pose(new HumanPose(), l, 0, null, 0);
        for (int i = 0; i < 300; i++) { rig.pose(new HumanPose(), l, 0, null, 0); s.step(1 / 60f); }
        assertEquals(-0.6f, rig.global[3].m32(), 0.02f, "and settles");
    }

    /** How far the ends of all swinging chains are from where they belong, as a share of the chain's length. */
    static float swing(AvatarModel m, float speed, float strength) {
        Rig rig = new Rig(m), still = new Rig(m);
        SpringSim s = new SpringSim(rig);
        s.strength = strength;
        Look l = Look.of(m, Map.of());
        still.pose(new HumanPose(), l, 0, null, 0);
        float sum = 0;
        int n = 0;
        for (int i = 0; i < 180; i++) {
            rig.pose(new HumanPose(), l, 0, null, 0);
            if (i > 0) s.move(new Matrix4f().translation(0, 0, -speed / 60), 1 / 60f);
            s.step(1 / 60f + 1e-5f);
            if (i > 120) for (AvatarModel.Spring c : m.springs) {
                int a = c.chain[0], b = c.chain[c.chain.length - 1];
                org.joml.Vector3f from = still.global[a].getTranslation(new org.joml.Vector3f()), to = still.global[b].getTranslation(new org.joml.Vector3f());
                float length = from.distance(to);
                if (length < 0.02f) continue;
                sum += rig.global[b].getTranslation(new org.joml.Vector3f()).distance(to) / length;
                n++;
            }
        }
        return sum / n;
    }

    @Test void hairStaysCalmWhileWalking() throws IOException {
        AvatarModel m = ConverterTest.archer();
        float stand = swing(m, 0, 1), stroll = swing(m, 0.6f, 1), walk = swing(m, 4.3f, 1), sprint = swing(m, 5.6f, 1), off = swing(m, 4.3f, 0);
        System.out.printf("swing: standing %.2f, strolling %.2f, walking %.2f, sprinting %.2f, switched off %.2f%n", stand, stroll, walk, sprint, off);
        assertTrue(walk > stand + 0.1f, "still moves");
        assertTrue(walk < 0.32f, "walking " + walk);
        assertTrue(sprint < walk * 1.1f);
        assertEquals(stand, off, 0.02f);
    }

    @Test void archerFitsAndIsKept() throws IOException {
        long t = System.nanoTime();
        byte[] b = VavFile.write(ConverterTest.archer());
        System.out.printf("archer %d KB, write %.1fs%n", b.length / 1024, (System.nanoTime() - t) / 1e9);
        assertTrue(b.length < 24 << 20);
        t = System.nanoTime();
        AvatarModel m = VavFile.read(b, VavFile.MAX_DECODED);
        System.out.printf("read %.2fs%n", (System.nanoTime() - t) / 1e9);
        assertArrayEquals(b, VavFile.write(m));
        Files.createDirectories(Path.of("build/preview"));
        Files.write(Path.of("build/preview/archer.vav"), b);
        // cost of one frame
        Rig rig = new Rig(m);
        SpringSim s = new SpringSim(rig);
        Look l = Look.of(m, Map.of());
        float[][] base = new float[m.parts.size()][], v = new float[m.parts.size()][], n = new float[m.parts.size()][];
        for (int i = 0; i < base.length; i++) { base[i] = Rig.morph(m.parts.get(i), l.shapes[i]); v[i] = new float[base[i].length]; n[i] = new float[base[i].length]; }
        for (int k = 0; k < 200; k++) {
            if (k == 100) t = System.nanoTime();
            rig.pose(new HumanPose(), l, k / 60f, null, 0);
            s.step(1 / 60f);
            for (int i = 0; i < base.length; i++) if (l.visible(m, i)) rig.skin(m.parts.get(i), base[i], v[i], n[i]);
        }
        System.out.printf("frame %.2f ms%n", (System.nanoTime() - t) / 1e8);
    }
}
