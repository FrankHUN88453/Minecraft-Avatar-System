package dev.vrcavatars.core.fbx;

import org.joml.Matrix4d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parsed model. Right-handed, Y up, metres; node scales are kept as authored (as Unity does). */
public final class FbxScene {
    public final List<Node> nodes = new ArrayList<>();
    public final List<Mesh> meshes = new ArrayList<>();
    public final Map<String, Material> materials = new LinkedHashMap<>();

    public static final class Node {
        public String name;
        /** Object id inside the file. */
        public long id;
        public Node parent;
        public Matrix4d local = new Matrix4d();
        public Matrix4d global = new Matrix4d();
        public Mesh mesh;
        public List<String> materials = new ArrayList<>();
    }

    public static final class Material {
        public float[] diffuse = {1, 1, 1};
        public String texture;
    }

    public static final class Shape {
        public String name;
        public int[] index;
        /** xyz per index, in mesh space. */
        public float[] delta;
    }

    public static final class Mesh {
        public String name;
        public Node node;
        public float[] position;
        public float[] normal;
        public float[] uv;
        /** Triangle indices per material slot. */
        public int[][] triangles;
        /** Four per vertex; index into {@link #boneNames}. Empty when the mesh is not skinned. */
        public int[] boneIndex = new int[0];
        public float[] boneWeight = new float[0];
        public List<String> boneNames = new ArrayList<>();
        /** {@link Node#id} of each bone; names need not be unique. */
        public List<Long> boneIds = new ArrayList<>();
        /** Global bind matrix of each bone. */
        public List<Matrix4d> boneBind = new ArrayList<>();
        public List<Shape> shapes = new ArrayList<>();

        public int vertexCount() {
            return position.length / 3;
        }
    }
}
