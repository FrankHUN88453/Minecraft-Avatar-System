package dev.vrcavatars.core.convert;

import dev.vrcavatars.core.fbx.FbxScene;
import dev.vrcavatars.core.unity.UnityIds;
import dev.vrcavatars.core.unity.UnityObject;
import dev.vrcavatars.core.unity.UnityPackage;
import dev.vrcavatars.core.unity.UnityYaml;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.vrcavatars.core.unity.UnityYaml.guid;
import static dev.vrcavatars.core.unity.UnityYaml.id;
import static dev.vrcavatars.core.unity.UnityYaml.list;
import static dev.vrcavatars.core.unity.UnityYaml.map;
import static dev.vrcavatars.core.unity.UnityYaml.num;
import static dev.vrcavatars.core.unity.UnityYaml.path;
import static dev.vrcavatars.core.unity.UnityYaml.str;

/** The object hierarchy of a prefab, converted to right-handed coordinates, with nested prefabs and models expanded. */
final class SceneTree {
    interface Models {
        /** Parsed model for a guid, or null. */
        FbxScene get(String guid) throws IOException;
    }

    static final class Go {
        String name = "";
        boolean active = true;
        Go parent;
        final List<Go> children = new ArrayList<>();
        final Vector3f pos = new Vector3f(), scale = new Vector3f(1);
        final Quaternionf rot = new Quaternionf();
        Renderer renderer;
        final List<Map<String, Object>> scripts = new ArrayList<>();
        final List<Map<String, Object>> constraints = new ArrayList<>();

        String path() {
            if (parent == null) return "";
            String p = parent.path();
            return p.isEmpty() ? name : p + "/" + name;
        }

        void add(Go c) {
            c.parent = this;
            children.add(c);
        }
    }

    static final class Renderer {
        boolean skinned, enabled = true;
        String meshGuid = "";
        long meshId;
        FbxScene.Mesh mesh;
        final List<Object> materials = new ArrayList<>();
        final List<Go> bones = new ArrayList<>();
        final List<Float> weights = new ArrayList<>();
    }

    private final UnityPackage pkg;
    private final Models models;
    /** Objects and transforms of the main file by file id. */
    final Map<Long, Go> byId = new HashMap<>();
    Go root;
    Map<String, Object> descriptor;
    Map<String, Object> animator;

    private SceneTree(UnityPackage pkg, Models models) {
        this.pkg = pkg;
        this.models = models;
    }

    static boolean isDescriptor(UnityObject o) {
        return o.classId() == 114 && o.data().containsKey("ViewPosition") && (o.data().containsKey("expressionsMenu") || o.data().containsKey("VisemeBlendShapes"));
    }

    static SceneTree load(UnityPackage pkg, Models models, List<UnityObject> docs, UnityObject descriptor) throws IOException {
        SceneTree t = new SceneTree(pkg, models);
        t.build(docs, 0);
        t.descriptor = descriptor.data();
        t.root = t.byId.get(id(descriptor.data().get("m_GameObject")));
        if (t.root == null) throw new UnsupportedAvatarException("vrcavatars.error.no_avatar", "descriptor has no object");
        t.root.parent = null;
        for (UnityObject o : docs) if (o.classId() == 95 && t.byId.get(id(o.data().get("m_GameObject"))) == t.root) t.animator = o.data();
        return t;
    }

    private static void vec(Object o, Vector3f v, float def, boolean mirror) {
        v.set(num(o, def, "x") * (mirror ? -1 : 1), num(o, def, "y"), num(o, def, "z"));
    }

    /** Builds one file. Returns its root. */
    private Go build(List<UnityObject> docs, int depth) throws IOException {
        if (depth > 6) throw new IOException("Prefabs nested too deep");
        Map<Long, Go> gos = byId;
        for (UnityObject o : docs) if (o.classId() == 1 && !o.stripped()) {
            Go g = new Go();
            g.name = str(o.data(), "m_Name");
            g.active = !str(o.data(), "m_IsActive").equals("0");
            gos.put(o.fileId(), g);
        }
        Map<Long, Go> instances = new HashMap<>();
        for (UnityObject o : docs) if (o.classId() == 1001) {
            Go r = instance(o.data(), depth, o.fileId(), docs, gos);
            if (r != null) instances.put(o.fileId(), r);
        }
        for (UnityObject o : docs) if ((o.classId() == 4 || o.classId() == 224) && !o.stripped()) {
            Go g = gos.get(id(o.data().get("m_GameObject")));
            if (g == null) continue;
            gos.put(o.fileId(), g);
            vec(o.data().get("m_LocalPosition"), g.pos, 0, true);
            vec(o.data().get("m_LocalScale"), g.scale, 1, false);
            Object q = o.data().get("m_LocalRotation");
            g.rot.set(num(q, 0, "x"), -num(q, 0, "y"), -num(q, 0, "z"), num(q, 1, "w")).normalize();
        }
        for (UnityObject o : docs) if ((o.classId() == 4 || o.classId() == 224) && !o.stripped()) {
            Go g = gos.get(o.fileId()), p = gos.get(id(o.data().get("m_Father")));
            if (g != null && p != null && g.parent == null && !below(p, g)) p.add(g);
        }
        for (UnityObject o : docs) if (instances.containsKey(o.fileId())) {
            Go p = gos.get(id(path(o.data(), "m_Modification", "m_TransformParent"))), r = instances.get(o.fileId());
            if (p != null && r.parent == null && !below(p, r)) p.add(r);
        }
        for (UnityObject o : docs) {
            Go g = gos.get(id(o.data().get("m_GameObject")));
            if (g == null || o.stripped()) continue;
            switch (o.classId()) {
                case 137, 23 -> {
                    renderer(g, o, docs, gos);
                    gos.put(o.fileId(), g);
                }
                case 114 -> g.scripts.add(o.data());
                case 1773428102, 1818360608, 1818360609 -> g.constraints.add(o.data());
                default -> { }
            }
        }
        for (UnityObject o : docs) if (o.classId() == 1 && !o.stripped() && gos.get(o.fileId()).parent == null) return gos.get(o.fileId());
        return instances.isEmpty() ? null : instances.values().iterator().next();
    }

    private static boolean below(Go node, Go top) {
        for (Go g = node; g != null; g = g.parent) if (g == top) return true;
        return false;
    }

    private static void renderer(Go g, UnityObject o, List<UnityObject> docs, Map<Long, Go> gos) {
        Renderer r = new Renderer();
        r.skinned = o.classId() == 137;
        r.enabled = !str(o.data(), "m_Enabled").equals("0");
        Object mesh = o.data().get("m_Mesh");
        if (!r.skinned) for (UnityObject f : docs) if (f.classId() == 33 && gos.get(id(f.data().get("m_GameObject"))) == g) mesh = f.data().get("m_Mesh");
        r.meshGuid = guid(mesh);
        r.meshId = id(mesh);
        r.materials.addAll(list(o.data().get("m_Materials")));
        for (Object b : list(o.data().get("m_Bones"))) r.bones.add(gos.get(id(b)));
        for (Object w : list(o.data().get("m_BlendShapeWeights"))) r.weights.add(w instanceof String s && !s.isEmpty() ? Float.parseFloat(s) : 0f);
        g.renderer = r;
    }

    private Go instance(Map<String, Object> d, int depth, long self, List<UnityObject> docs, Map<Long, Go> outer) throws IOException {
        String src = guid(d.get("m_SourcePrefab"));
        UnityPackage.Entry e = pkg.entries().get(src);
        if (e == null || ContentFilter.object(e.path())) return null;
        Map<Long, Go> inner = new HashMap<>();
        Go root;
        if (e.extension().equals("prefab")) {
            SceneTree sub = new SceneTree(pkg, models);
            root = sub.build(UnityYaml.parse(pkg.read(src)), depth + 1);
            inner.putAll(sub.byId);
        } else {
            FbxScene s = models.get(src);
            if (s == null) return null;
            root = model(s, src, e.baseName(), inner);
        }
        if (root == null) return null;
        for (Object mo : list(path(d, "m_Modification", "m_Modifications"))) {
            Map<String, Object> m = map(mo);
            long target = id(m.get("target"));
            String p = str(m, "propertyPath"), v = str(m, "value");
            Go g = inner.get(target);
            if (g == null && (p.startsWith("m_Materials") || p.startsWith("m_BlendShape")) && root.renderer != null) g = root;
            if (g == null) continue;
            float f = num(m, 0, "value");
            switch (p) {
                case "m_Name" -> g.name = v;
                case "m_IsActive" -> g.active = !v.equals("0");
                case "m_LocalPosition.x" -> g.pos.x = -f;
                case "m_LocalPosition.y" -> g.pos.y = f;
                case "m_LocalPosition.z" -> g.pos.z = f;
                case "m_LocalScale.x" -> g.scale.x = f;
                case "m_LocalScale.y" -> g.scale.y = f;
                case "m_LocalScale.z" -> g.scale.z = f;
                case "m_LocalRotation.x" -> g.rot.x = f;
                case "m_LocalRotation.y" -> g.rot.y = -f;
                case "m_LocalRotation.z" -> g.rot.z = -f;
                case "m_LocalRotation.w" -> g.rot.w = f;
                default -> {
                    int slot = arrayIndex(p);
                    if (slot < 0 || g.renderer == null) break;
                    if (p.startsWith("m_Materials.")) {
                        while (g.renderer.materials.size() <= slot) g.renderer.materials.add(Map.of());
                        g.renderer.materials.set(slot, m.get("objectReference"));
                    } else if (p.startsWith("m_BlendShapeWeights.")) {
                        while (g.renderer.weights.size() <= slot) g.renderer.weights.add(0f);
                        g.renderer.weights.set(slot, f);
                    }
                }
            }
        }
        inner.values().forEach(g -> { if (g.rot.lengthSquared() > 0) g.rot.normalize(); });
        // stripped stand-ins let the outer file refer to objects of the instance
        for (UnityObject o : docs) if (o.stripped() && id(o.data().get("m_PrefabInstance")) == self) {
            Go g = inner.get(id(o.data().get("m_CorrespondingSourceObject")));
            if (g != null) outer.put(o.fileId(), g);
        }
        return root;
    }

    static int arrayIndex(String p) {
        int a = p.indexOf(".Array.data[");
        int b = p.indexOf(']', Math.max(a, 0));
        if (a < 0 || b < 0) return -1;
        try {
            int i = Integer.parseInt(p.substring(a + 12, b));
            return i >= 0 && i < 4096 ? i : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Instantiates a model the way Unity does: a single top node is merged into the root object. */
    private static Go model(FbxScene s, String guid, String name, Map<Long, Go> ids) {
        List<FbxScene.Node> top = new ArrayList<>();
        for (FbxScene.Node n : s.nodes) if (n.parent == null) top.add(n);
        boolean merge = top.size() == 1;
        Go root = new Go();
        root.name = name;
        ids.put(UnityIds.of("GameObject", "//RootNode/root"), root);
        ids.put(UnityIds.ROOT_TRANSFORM, root);
        Map<FbxScene.Node, Go> made = new HashMap<>();
        for (FbxScene.Node n : s.nodes) {
            Go g = merge && n.parent == null ? root : new Go();
            made.put(n, g);
            if (g != root) {
                g.name = n.name;
                (n.parent == null ? root : made.get(n.parent)).add(g);
                String p = "//RootNode/root/" + g.path();
                ids.put(UnityIds.of("GameObject", p), g);
                ids.put(UnityIds.of("Transform", p), g);
            }
            Matrix4d m = n.local;
            g.pos.set(m.m30(), m.m31(), m.m32());
            m.getNormalizedRotation(g.rot);
            org.joml.Vector3d sc = m.getScale(new org.joml.Vector3d());
            g.scale.set(sc.x, sc.y, sc.z);
        }
        for (FbxScene.Node n : s.nodes) if (n.mesh != null) {
            Renderer r = new Renderer();
            r.skinned = !n.mesh.boneNames.isEmpty();
            r.mesh = n.mesh;
            r.meshGuid = guid;
            for (String m : n.materials) r.materials.add(Map.of("guid", guid, "fileID", Long.toString(UnityIds.of("Material", m))));
            for (long b : n.mesh.boneIds) {
                Go bone = null;
                for (FbxScene.Node k : s.nodes) if (k.id == b) bone = made.get(k);
                r.bones.add(bone);
            }
            made.get(n).renderer = r;
        }
        return root;
    }
}
