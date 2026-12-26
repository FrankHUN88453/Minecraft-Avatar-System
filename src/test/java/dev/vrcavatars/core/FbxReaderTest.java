package dev.vrcavatars.core;

import dev.vrcavatars.core.fbx.*;
import dev.vrcavatars.core.unity.UnityPackage;
import org.joml.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class FbxReaderTest {
    @Test void rejectsGarbage() {
        assertThrows(IOException.class, () -> FbxReader.read(new byte[10]));
        byte[] b = Arrays.copyOf("Kaydara FBX Binary  \0".getBytes(), 400);
        b[24] = 0x1d;
        Arrays.fill(b, 27, 400, (byte) 0x7f);
        assertThrows(IOException.class, () -> FbxReader.read(b));
    }

    @Test void archer() throws IOException {
        byte[] raw = UnityPackage.open(TestAvatars.archer()).read("dd5d67a3c8220024e840db9a70b212df");
        FbxScene s = FbxReader.read(raw);
        Map<String, FbxScene.Mesh> m = s.meshes.stream().collect(Collectors.toMap(x -> x.name, x -> x));
        System.out.println("nodes " + s.nodes.size() + " materials " + s.materials.keySet());
        for (FbxScene.Mesh x : s.meshes) System.out.printf("%-26s v=%d t=%d slots=%d bones=%d shapes=%d%n", x.name, x.vertexCount(),
                Arrays.stream(x.triangles).mapToInt(t -> t.length / 3).sum(), x.triangles.length, x.boneNames.size(), x.shapes.size());
        for (String n : List.of("Body", "Pants", "Jacket", "Tail", "Tail Cyber", "Deadbolt", "H_RobotArm", "Hair Aiden", "Main Mask")) assertTrue(m.containsKey(n), n);
        Set<String> shapes = m.get("Body").shapes.stream().map(x -> x.name).collect(Collectors.toSet());
        assertTrue(shapes.containsAll(Set.of("BLINK", "Jacket On")));
        double lo = 1e9, hi = -1e9;
        for (FbxScene.Mesh x : s.meshes) {
            for (int[] t : x.triangles) for (int i : t) assertTrue(i >= 0 && i < x.vertexCount());
            for (int v = 0; v < x.boneWeight.length; v += 4) {
                assertEquals(1, x.boneWeight[v] + x.boneWeight[v + 1] + x.boneWeight[v + 2] + x.boneWeight[v + 3], 1e-3);
            }
            Vector3d p = new Vector3d();
            for (int v = 0; v < x.vertexCount(); v++) {
                x.node.global.transformPosition(p.set(x.position[v * 3], x.position[v * 3 + 1], x.position[v * 3 + 2]));
                lo = java.lang.Math.min(lo, p.y);
                hi = java.lang.Math.max(hi, p.y);
            }
        }
        System.out.println("height " + lo + " .. " + hi);
        assertTrue(hi - lo > 0.8 && hi - lo < 4, "plausible height in metres");
        assertThrows(IOException.class, () -> FbxReader.read(Arrays.copyOf(raw, raw.length / 2)));
    }
}
