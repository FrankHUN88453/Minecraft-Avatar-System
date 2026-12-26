package dev.vrcavatars.core.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A converted avatar. Right-handed, Y up, facing +Z, metres. Immutable by convention once built. */
public final class AvatarModel {
    public String name = "";
    public List<Node> nodes = new ArrayList<>();
    /** Node index per {@link HumanBone} ordinal, or -1. */
    public int[] human = new int[HumanBone.ALL.length];
    public List<Part> parts = new ArrayList<>();
    public List<Mat> materials = new ArrayList<>();
    public List<Tex> textures = new ArrayList<>();
    /** Small menu pictures. */
    public List<Tex> icons = new ArrayList<>();
    public List<Clip> clips = new ArrayList<>();
    public List<Control> controls = new ArrayList<>();
    public List<MenuItem> menu = new ArrayList<>();
    /** Clips that always play, applied before the controls. */
    public int[] baseClips = new int[0];
    public List<Spring> springs = new ArrayList<>();
    public List<Constraint> constraints = new ArrayList<>();
    /** Groups of parts that cover the body; one part of each group is always kept visible. */
    public List<int[]> covers = new ArrayList<>();
    public final Mouth mouth = new Mouth();
    /** Standing height of the default look. */
    public float height = 1.8f;
    /** Eye level as set by the avatar's author. */
    public float eye = 1.6f;

    public AvatarModel() {
        Arrays.fill(human, -1);
    }

    public static final class Node {
        public String name = "";
        /** Always smaller than the node's own index, or -1. */
        public int parent = -1;
        public float px, py, pz, qx, qy, qz, qw = 1, sx = 1, sy = 1, sz = 1;
        public boolean active = true;
    }

    public static final class Part {
        public String name = "";
        public int node;
        public boolean enabled = true;
        /** Bind-space vertices. */
        public float[] position, normal, uv;
        public int[][] triangles;
        /** Material per slot, or -1. */
        public int[] materials;
        /** Node per palette entry. */
        public int[] bones;
        /** Column-major 4x4 inverse bind matrix per palette entry. */
        public float[] inverseBind;
        public int[] boneIndex;
        public float[] boneWeight;
        public List<Shape> shapes = new ArrayList<>();

        public int vertexCount() {
            return position.length / 3;
        }

        public int shape(String n) {
            for (int i = 0; i < shapes.size(); i++) if (shapes.get(i).name.equals(n)) return i;
            return -1;
        }
    }

    /** How the avatar's author wants the mouth to follow speech. */
    public static final class Mouth {
        public int part = -1;
        /** Shape per VRChat viseme (see LipSync), or -1. */
        public int[] visemes = new int[15];
        /** Shape that simply opens the mouth, or -1. */
        public int open = -1;
        /** Jaw bone, or -1, and its rotation when open. */
        public int jaw = -1;
        public float qx, qy, qz, qw = 1;

        Mouth() {
            Arrays.fill(visemes, -1);
        }

        public boolean speaks() {
            for (int v : visemes) if (v >= 0) return true;
            return false;
        }
    }

    public static final class Shape {
        public String name = "";
        /** Default weight, 0..1. */
        public float weight;
        public int[] index;
        public float[] delta;
    }

    public enum Mode { OPAQUE, CUTOUT, TRANSPARENT }

    public static final class Mat {
        public String name = "";
        public Mode mode = Mode.OPAQUE;
        public boolean adjust = true;
        public int main = -1;
        /** Grey picture of the surface relief, made from the normal map; 128 is flat. */
        public int relief = -1;
        /** Smoothness and metalness of materials that have no matcaps, 0..1. */
        public float gloss, metal;
        public float[] props = new float[MatProp.COUNT];
        public final Layer[] matcaps = {new Layer(), new Layer(), new Layer(), new Layer()};
        public final Layer[] emissions = {new Layer(), new Layer(), new Layer(), new Layer()};
    }

    public static final class Layer {
        public boolean enabled, invert, baseAsMap;
        public int mask = -1, map = -1;
        public float replace, multiply, add;
        /** Average colour of the matcap picture. */
        public float r = 1, g = 1, b = 1;
    }

    /** PNG bytes. */
    public record Tex(String name, int width, int height, byte[] png) {
    }

    public enum Target { ACTIVE, ENABLED, SHAPE, MATERIAL, SLOT, EULER, QUATERNION, POSITION, SCALE, CONSTRAINT, MUSCLE, ROOT_Q,
        /** Raises the whole body; 1 is one hip height. */
        HEIGHT }

    /** One animated value. {@code index} is a node, part, constraint or muscle; {@code sub} an axis, shape, property, slot or source. */
    public record Curve(Target target, int index, int sub, float[] times, float[] values) {
        public float at(float t) {
            int n = times.length;
            if (n == 1 || t <= times[0]) return values[0];
            if (t >= times[n - 1]) return values[n - 1];
            int i = Arrays.binarySearch(times, t);
            if (i >= 0) return values[i];
            i = -i - 2;
            if (target == Target.SLOT || target == Target.ACTIVE || target == Target.ENABLED) return values[i];
            float d = times[i + 1] - times[i];
            return d <= 0 ? values[i] : values[i] + (values[i + 1] - values[i]) * (t - times[i]) / d;
        }
    }

    public static final class Clip {
        public String name = "";
        public float length;
        public boolean loop;
        public List<Curve> curves = new ArrayList<>();
    }

    /** The avatar's own menu tree. Without a control it is a submenu; {@code set} picks one value, otherwise the whole control is offered. */
    public record MenuItem(String label, int icon, String control, boolean set, float value, List<MenuItem> items) {
    }

    public enum Kind { TOGGLE, CHOICE, SLIDER, POSE, GESTURE, ACTION }

    public enum Category { CLOTHES, ACCESSORIES, BODY, COLORS, ANIMATIONS }

    /** {@code icon} indexes {@link AvatarModel#icons}, or -1. */
    public record Option(String label, float value, int[] clips, int icon) {
        public Option(String label, float value, int[] clips) {
            this(label, value, clips, -1);
        }
    }

    public static final class Control {
        /** Stable key for saved settings and sync. */
        public String id = "";
        public String label = "";
        public Kind kind = Kind.TOGGLE;
        public Category category = Category.ACCESSORIES;
        public float def;
        public int icon = -1;
        /** SLIDER: exactly one option whose clips are sampled at value * length. Otherwise one per selectable value. */
        public List<Option> options = new ArrayList<>();
    }

    public static final class Spring {
        /** Chain from root to tip. */
        public int[] chain;
        public float pull, spring, gravity, immobile, maxAngle;
    }

    /** The node follows the source with the highest weight. */
    public static final class Constraint {
        public int node;
        public boolean position = true, rotation = true;
        public float weight = 1;
        public int[] sources;
        public float[] weights;
        /** px py pz qx qy qz qw per source. */
        public float[] offsets;
    }
}
