package dev.vrcavatars.core.convert;

import dev.vrcavatars.core.anim.Look;
import dev.vrcavatars.core.anim.Muscles;
import dev.vrcavatars.core.anim.Rig;
import dev.vrcavatars.core.fbx.FbxReader;
import dev.vrcavatars.core.fbx.FbxScene;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Category;
import dev.vrcavatars.core.model.AvatarModel.Clip;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Curve;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.AvatarModel.Option;
import dev.vrcavatars.core.model.AvatarModel.Target;
import dev.vrcavatars.core.model.HumanBone;
import dev.vrcavatars.core.model.MatProp;
import dev.vrcavatars.core.unity.UnityIds;
import dev.vrcavatars.core.unity.UnityObject;
import dev.vrcavatars.core.unity.UnityPackage;
import dev.vrcavatars.core.unity.UnityYaml;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static dev.vrcavatars.core.unity.UnityYaml.guid;
import static dev.vrcavatars.core.unity.UnityYaml.id;
import static dev.vrcavatars.core.unity.UnityYaml.list;
import static dev.vrcavatars.core.unity.UnityYaml.map;
import static dev.vrcavatars.core.unity.UnityYaml.num;
import static dev.vrcavatars.core.unity.UnityYaml.path;
import static dev.vrcavatars.core.unity.UnityYaml.str;

/** Builds an {@link AvatarModel} from a Unity package. */
public final class AvatarConverter {
    public interface Progress {
        void at(String stepKey, float done);
    }

    /** An avatar found in a package. */
    public record Candidate(String prefabGuid, long descriptorId, String name) {
    }

    private final UnityPackage pkg;
    private final Progress progress;
    private final int textureSize;
    private final Map<String, FbxScene> scenes = new HashMap<>();

    private AvatarConverter(UnityPackage pkg, Progress progress, int textureSize) {
        this.pkg = pkg;
        this.progress = progress;
        this.textureSize = textureSize;
    }

    /** Prefabs first; scenes are only searched when there is no prefab with an avatar. */
    public static List<Candidate> candidates(UnityPackage pkg) throws IOException {
        List<Candidate> out = new ArrayList<>();
        for (String ext : new String[]{"prefab", "unity"}) {
            for (Map.Entry<String, UnityPackage.Entry> e : pkg.entries().entrySet()) {
                if (!e.getValue().extension().equals(ext)) continue;
                List<UnityObject> docs = UnityYaml.parse(pkg.read(e.getKey()));
                for (UnityObject o : docs) if (SceneTree.isDescriptor(o) && !o.stripped()) {
                    String n = e.getValue().baseName();
                    for (UnityObject g : docs) if (g.classId() == 1 && g.fileId() == id(o.data().get("m_GameObject")) && !str(g.data(), "m_Name").isEmpty()) n = str(g.data(), "m_Name");
                    out.add(new Candidate(e.getKey(), o.fileId(), n));
                }
            }
            if (!out.isEmpty()) break;
        }
        return out;
    }

    public static List<AvatarModel> convert(UnityPackage pkg, Progress progress) throws IOException {
        List<Candidate> c = candidates(pkg);
        if (c.isEmpty()) throw new UnsupportedAvatarException("vrcavatars.error.no_avatar", String.valueOf(pkg.file().getFileName()));
        List<AvatarModel> out = new ArrayList<>();
        for (Candidate k : c) out.add(convert(pkg, k, progress, 1024));
        return out;
    }

    public static AvatarModel convert(UnityPackage pkg, Candidate c, Progress progress, int textureSize) throws IOException {
        return new AvatarConverter(pkg, progress, textureSize).run(c);
    }

    // ------------------------------------------------------------------------------------------------------------

    private final AvatarModel out = new AvatarModel();
    private final Map<SceneTree.Go, Integer> nodeOf = new IdentityHashMap<>(), partOf = new IdentityHashMap<>();
    private final Map<String, Integer> nodeByPath = new HashMap<>(), partByPath = new HashMap<>(), constraintByPath = new HashMap<>();
    private final Map<String, Integer> materialOf = new HashMap<>(), clipOf = new HashMap<>();
    private MaterialReader materials;

    private FbxScene scene(String guid) throws IOException {
        if (scenes.containsKey(guid)) return scenes.get(guid);
        UnityPackage.Entry e = pkg.entries().get(guid);
        FbxScene s = null;
        if (e != null && e.extension().equals("fbx") && !ContentFilter.object(e.path())) s = FbxReader.read(pkg.read(guid));
        scenes.put(guid, s);
        return s;
    }

    private AvatarModel run(Candidate c) throws IOException {
        progress.at("vrcavatars.step.reading", 0.05f);
        List<UnityObject> docs = UnityYaml.parse(pkg.read(c.prefabGuid));
        UnityObject desc = docs.stream().filter(o -> o.fileId() == c.descriptorId).findFirst().orElseThrow(() -> new IOException("avatar vanished"));
        SceneTree tree = SceneTree.load(pkg, this::scene, docs, desc);
        materials = new MaterialReader(pkg);
        out.name = tree.root.name.isEmpty() ? c.name : tree.root.name;
        tree.root.pos.zero();
        tree.root.rot.identity();
        ids = tree.byId;
        nodes(tree.root, -1);
        String base = human(tree);
        progress.at("vrcavatars.step.models", 0.2f);
        parts();
        if (out.parts.isEmpty()) throw new UnsupportedAvatarException("vrcavatars.error.no_mesh", out.name);
        mouth(tree);
        constraints();
        springs();
        progress.at("vrcavatars.step.menus", 0.45f);
        menus(tree, base);
        covers();
        out.menu = prune(out.menu);
        progress.at("vrcavatars.step.textures", 0.6f);
        textures();
        measure();
        out.eye = num(tree.descriptor, 0, "ViewPosition", "y");
        int head = out.human[HumanBone.HEAD.ordinal()];
        Rig rest = new Rig(out);
        // the stored view point can be missing or wild; the head bone is a safe stand-in
        if (!(out.eye > rest.global[head].m31() * 0.85f && out.eye < out.height * 1.1f)) out.eye = rest.global[head].m31() * 1.06f;
        progress.at("vrcavatars.step.done", 1f);
        return out;
    }

    // ---- skeleton ----

    private void nodes(SceneTree.Go g, int parent) {
        if (ContentFilter.object(g.name) || (g.renderer != null && blockedMesh(g.renderer))) return;
        AvatarModel.Node n = new AvatarModel.Node();
        n.name = g.name;
        n.parent = parent;
        n.active = g.active || parent < 0;
        n.px = g.pos.x; n.py = g.pos.y; n.pz = g.pos.z;
        n.qx = g.rot.x; n.qy = g.rot.y; n.qz = g.rot.z; n.qw = g.rot.w;
        n.sx = g.scale.x; n.sy = g.scale.y; n.sz = g.scale.z;
        int i = out.nodes.size();
        out.nodes.add(n);
        nodeOf.put(g, i);
        nodeByPath.putIfAbsent(g.path(), i);
        for (SceneTree.Go k : g.children) nodes(k, i);
    }

    private boolean blockedMesh(SceneTree.Renderer r) {
        UnityPackage.Entry e = pkg.entries().get(r.meshGuid);
        return e != null && ContentFilter.object(e.path());
    }

    private String human(SceneTree tree) throws IOException {
        List<String> tries = new ArrayList<>();
        if (tree.animator != null) tries.add(guid(tree.animator.get("m_Avatar")));
        for (SceneTree.Go g : nodeOf.keySet()) if (g.renderer != null) tries.add(g.renderer.meshGuid);
        for (String t : tries) {
            Map<String, Object> meta = UnityYaml.parseMeta(pkg.readMeta(t));
            List<Object> human = list(path(meta, "ModelImporter", "humanDescription", "human"));
            if (human.isEmpty()) continue;
            Map<String, Integer> byName = new HashMap<>();
            for (int i = out.nodes.size() - 1; i >= 0; i--) byName.put(out.nodes.get(i).name, i);
            // an object that really is a bone of some mesh wins over a namesake
            for (SceneTree.Go g : nodeOf.keySet()) if (g.renderer != null) for (SceneTree.Go b : g.renderer.bones) if (b != null && nodeOf.containsKey(b)) byName.put(b.name, nodeOf.get(b));
            for (Object h : human) {
                HumanBone b = HumanBone.of(str(h, "humanName"));
                Integer n = byName.get(str(h, "boneName"));
                if (b != null && n != null) out.human[b.ordinal()] = n;
            }
            if (out.human[HumanBone.HIPS.ordinal()] >= 0 && out.human[HumanBone.HEAD.ordinal()] >= 0) return t;
            Arrays.fill(out.human, -1);
        }
        throw new UnsupportedAvatarException("vrcavatars.error.not_humanoid", out.name);
    }

    // ---- meshes ----

    private FbxScene.Mesh findMesh(SceneTree.Go g) throws IOException {
        SceneTree.Renderer r = g.renderer;
        if (r.mesh != null) return r.mesh;
        FbxScene s = scene(r.meshGuid);
        if (s == null) return null;
        for (FbxScene.Mesh m : s.meshes) if (UnityIds.of("Mesh", m.name) == r.meshId) return m;
        for (FbxScene.Mesh m : s.meshes) if (m.name.equals(g.name)) return m;
        return s.meshes.size() == 1 ? s.meshes.get(0) : null;
    }

    private void parts() throws IOException {
        List<SceneTree.Go> order = new ArrayList<>(nodeOf.keySet());
        order.sort((a, b) -> nodeOf.get(a) - nodeOf.get(b));
        Map<String, Integer> byName = new HashMap<>();
        for (int i = out.nodes.size() - 1; i >= 0; i--) if (order.get(i).renderer == null) byName.put(out.nodes.get(i).name, i);
        for (SceneTree.Go g : order) {
            if (g.renderer == null) continue;
            FbxScene.Mesh m = findMesh(g);
            if (m == null || m.vertexCount() == 0) continue;
            SceneTree.Renderer r = g.renderer;
            AvatarModel.Part p = new AvatarModel.Part();
            p.name = g.name;
            for (int k = 2; out.parts.stream().anyMatch(o -> o.name.equals(p.name)); k++) p.name = g.name + " " + k;
            p.node = nodeOf.get(g);
            p.enabled = r.enabled;
            p.position = m.position.clone();
            p.normal = m.normal.clone();
            p.uv = m.uv.clone();
            for (int i = 1; i < p.uv.length; i += 2) p.uv[i] = 1 - p.uv[i];
            p.triangles = m.triangles;
            int n = m.vertexCount();
            Matrix4d bake = null;
            if (m.boneNames.isEmpty() || !r.skinned) {
                p.bones = new int[]{p.node};
                p.inverseBind = new Matrix4f().get(new float[16]);
                p.boneIndex = new int[n * 4];
                p.boneWeight = new float[n * 4];
                for (int i = 0; i < n; i++) p.boneWeight[i * 4] = 1;
            } else {
                bake = m.node.global;
                bakeVertices(p.position, p.normal, bake);
                // keep only bones that move at least one vertex
                boolean[] used = new boolean[m.boneNames.size()];
                for (int i = 0; i < m.boneIndex.length; i++) if (m.boneWeight[i] > 0) used[m.boneIndex[i]] = true;
                int count = 0;
                for (boolean u : used) if (u) count++;
                // Unity lists the bones of a mesh by reference, in the model's own order; names play no part
                boolean full = r.bones.size() == used.length, trimmed = !full && r.bones.size() == count;
                int[] remap = new int[used.length];
                List<Integer> bones = new ArrayList<>();
                List<Float> inv = new ArrayList<>();
                for (int b = 0; b < used.length; b++) if (used[b]) {
                    SceneTree.Go go = full ? r.bones.get(b) : trimmed ? r.bones.get(bones.size()) : null;
                    Integer node = go != null ? nodeOf.get(go) : full || trimmed ? null : byName.get(m.boneNames.get(b));
                    remap[b] = bones.size();
                    bones.add(node == null ? p.node : node);
                    float[] f = new Matrix4d(m.boneBind.get(b)).invert().get(new float[16]);
                    for (float x : f) inv.add(x);
                }
                p.bones = bones.stream().mapToInt(i -> i).toArray();
                p.inverseBind = new float[inv.size()];
                for (int i = 0; i < p.inverseBind.length; i++) p.inverseBind[i] = inv.get(i);
                p.boneWeight = m.boneWeight.clone();
                p.boneIndex = new int[m.boneIndex.length];
                for (int i = 0; i < p.boneIndex.length; i++) p.boneIndex[i] = m.boneWeight[i] > 0 ? remap[m.boneIndex[i]] : 0;
            }
            shapes(p, m, r, bake);
            p.materials = new int[p.triangles.length];
            for (int s = 0; s < p.materials.length; s++) p.materials[s] = s < r.materials.size() ? material(r.materials.get(s), m, s) : material(null, m, s);
            partOf.put(g, out.parts.size());
            partByPath.put(g.path(), out.parts.size());
            out.parts.add(p);
        }
    }

    private static final java.util.regex.Pattern VISEME = java.util.regex.Pattern.compile("^(?:vrc\\.)?v_(sil|pp|ff|th|dd|kk|ch|ss|nn|rr|aa|e|ih|oh|ou)$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final List<String> VISEMES = List.of("sil", "pp", "ff", "th", "dd", "kk", "ch", "ss", "nn", "rr", "aa", "e", "ih", "oh", "ou");

    /** Mouth shapes as set in the avatar descriptor; the usual names only help where nothing is set. */
    private void mouth(SceneTree tree) {
        AvatarModel.Mouth m = out.mouth;
        Map<String, Object> d = tree.descriptor;
        SceneTree.Go g = ids.get(id(d.get("VisemeSkinnedMesh")));
        Integer part = g == null ? null : partOf.get(g);
        if (part != null) {
            AvatarModel.Part p = out.parts.get(part);
            List<Object> names = list(d.get("VisemeBlendShapes"));
            for (int i = 0; i < Math.min(names.size(), m.visemes.length); i++) m.visemes[i] = p.shape(String.valueOf(names.get(i)));
            m.open = p.shape(str(d, "MouthOpenBlendShapeName"));
            // "jaw flap": the author does not want visemes
            if (str(d, "lipSync").equals("2") && m.open >= 0) Arrays.fill(m.visemes, -1);
            if (m.open >= 0 || m.speaks()) m.part = part;
        }
        for (int i = 0; i < out.parts.size() && m.part < 0; i++) {
            AvatarModel.Part p = out.parts.get(i);
            for (int s = 0; s < p.shapes.size(); s++) {
                java.util.regex.Matcher v = VISEME.matcher(p.shapes.get(s).name);
                if (!v.matches()) continue;
                m.visemes[VISEMES.indexOf(v.group(1).toLowerCase(java.util.Locale.ROOT))] = s;
                m.part = i;
            }
        }
        SceneTree.Go jaw = ids.get(id(d.get("lipSyncJawBone")));
        Integer node = jaw == null ? null : nodeOf.get(jaw);
        m.jaw = node != null ? node : out.human[HumanBone.JAW.ordinal()];
        Object q = d.get("lipSyncJawOpen");
        m.qx = num(q, 0, "x"); m.qy = -num(q, 0, "y"); m.qz = -num(q, 0, "z"); m.qw = num(q, 1, "w");
    }

    private static void bakeVertices(float[] pos, float[] nrm, Matrix4d m) {
        Vector3d v = new Vector3d();
        Matrix4d nm = new Matrix4d(m).invert().transpose();
        for (int i = 0; i < pos.length; i += 3) {
            m.transformPosition(v.set(pos[i], pos[i + 1], pos[i + 2]));
            pos[i] = (float) v.x; pos[i + 1] = (float) v.y; pos[i + 2] = (float) v.z;
            nm.transformDirection(v.set(nrm[i], nrm[i + 1], nrm[i + 2]));
            if (v.lengthSquared() > 0) v.normalize();
            nrm[i] = (float) v.x; nrm[i + 1] = (float) v.y; nrm[i + 2] = (float) v.z;
        }
    }

    private static void shapes(AvatarModel.Part p, FbxScene.Mesh m, SceneTree.Renderer r, Matrix4d bake) {
        Vector3d v = new Vector3d();
        for (int s = 0; s < m.shapes.size(); s++) {
            FbxScene.Shape f = m.shapes.get(s);
            float w = s < r.weights.size() ? r.weights.get(s) / 100f : 0;
            boolean cover = ContentFilter.cover(f.name);
            if (cover) w = 1;
            float[] d = f.delta.clone();
            if (bake != null) for (int i = 0; i < d.length; i += 3) {
                bake.transformDirection(v.set(d[i], d[i + 1], d[i + 2]));
                d[i] = (float) v.x; d[i + 1] = (float) v.y; d[i + 2] = (float) v.z;
            }
            if (cover || ContentFilter.shape(f.name)) {
                // fixed: merge into the base vertices and do not offer it
                if (w != 0) for (int i = 0; i < f.index.length; i++) for (int k = 0; k < 3; k++) p.position[f.index[i] * 3 + k] += d[i * 3 + k] * w;
                continue;
            }
            int keep = 0;
            int[] idx = new int[f.index.length];
            float[] dd = new float[d.length];
            for (int i = 0; i < f.index.length; i++) {
                if (Math.abs(d[i * 3]) + Math.abs(d[i * 3 + 1]) + Math.abs(d[i * 3 + 2]) < 3e-5f) continue;
                idx[keep] = f.index[i];
                System.arraycopy(d, i * 3, dd, keep * 3, 3);
                keep++;
            }
            AvatarModel.Shape o = new AvatarModel.Shape();
            o.name = f.name;
            o.weight = w;
            o.index = Arrays.copyOf(idx, keep);
            o.delta = Arrays.copyOf(dd, keep * 3);
            if (keep > 0 && p.shape(o.name) < 0) p.shapes.add(o);
        }
    }

    // ---- materials and textures ----

    private int material(Object ref, FbxScene.Mesh mesh, int slot) throws IOException {
        String g = guid(ref);
        UnityPackage.Entry e = pkg.entries().get(g);
        if (e != null && e.extension().equals("mat")) return material(g);
        // embedded in the model: identify it by Unity's id, else by slot
        FbxScene s = scene(g.isEmpty() ? "" : g);
        String name = null;
        if (s != null) for (String n : s.materials.keySet()) if (UnityIds.of("Material", n) == id(ref)) name = n;
        if (name == null && slot < mesh.node.materials.size()) name = mesh.node.materials.get(slot);
        if (name == null) name = "default";
        for (Map.Entry<String, UnityPackage.Entry> k : pkg.entries().entrySet())
            if (k.getValue().extension().equals("mat") && k.getValue().baseName().equals(name)) return material(k.getKey());
        String key = "fbx:" + g + ":" + name;
        if (materialOf.containsKey(key)) return materialOf.get(key);
        FbxScene.Material f = s == null ? null : s.materials.get(name);
        AvatarModel.Mat m = f == null ? MaterialReader.plain(name, 0.8f, 0.8f, 0.8f) : MaterialReader.plain(name, Math.max(0.03f, f.diffuse[0]), Math.max(0.03f, f.diffuse[1]), Math.max(0.03f, f.diffuse[2]));
        String pic = f == null ? null : f.texture;
        if (pic != null) pic = pic.substring(Math.max(pic.lastIndexOf('/'), pic.lastIndexOf('\\')) + 1);
        for (String want : new String[]{pic, name + "_Base_color.png", name + "_BaseColor.png", name + ".png"}) {
            if (want == null || m.main >= 0) continue;
            for (Map.Entry<String, UnityPackage.Entry> k : pkg.entries().entrySet())
                if (k.getValue().fileName().equalsIgnoreCase(want)) { m.main = materials.color(k.getKey()); break; }
        }
        if (m.main >= 0) for (int i = 0; i < 3; i++) m.props[MatProp.R + i] = 1;
        materialOf.put(key, out.materials.size());
        out.materials.add(m);
        return out.materials.size() - 1;
    }

    private int material(String g) throws IOException {
        Integer i = materialOf.get(g);
        if (i != null) return i;
        AvatarModel.Mat m = materials.read(g);
        if (m == null) return -1;
        materialOf.put(g, out.materials.size());
        out.materials.add(m);
        return out.materials.size() - 1;
    }

    private void textures() throws IOException {
        // colour pictures first, masks after them
        int colors = materials.colorTex.size();
        AvatarModel.Tex[] tex = new AvatarModel.Tex[colors + materials.maskTex.size()];
        for (AvatarModel.Mat m : out.materials) if (m.relief >= 0) m.relief += colors;
        for (AvatarModel.Mat m : out.materials) for (int k = 0; k < 4; k++) {
            if (m.matcaps[k].mask >= 0) m.matcaps[k].mask += colors;
            if (m.emissions[k].mask >= 0) m.emissions[k].mask += colors;
        }
        Set<String> all = new HashSet<>(materials.colorTex.keySet());
        all.addAll(materials.maskTex.keySet());
        all.addAll(materials.averages.keySet());
        all.addAll(iconOf.keySet());
        AvatarModel.Tex[] icons = new AvatarModel.Tex[iconOf.size()];
        java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
        // pictures are large; a few at a time keeps memory use bounded
        int threads = (int) Math.max(1, Math.min(4, Math.min(Runtime.getRuntime().availableProcessors() - 1, Runtime.getRuntime().maxMemory() >> 29)));
        java.util.concurrent.Semaphore room = new java.util.concurrent.Semaphore(threads);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "avatar-textures");
            t.setDaemon(true);
            return t;
        });
        List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
        try {
        pkg.forEach(all, (g, data) -> {
            room.acquireUninterruptibly();
            jobs.add(pool.submit(() -> {
            try {
            UnityPackage.Entry e = pkg.entries().get(g);
            BufferedImage im;
            try {
                im = TextureTool.decode(data, e.extension());
            } catch (IOException x) {
                im = null;
            }
            int[] size = new int[2];
            if (materials.colorTex.containsKey(g)) {
                int[] px = im == null ? new int[]{-1} : TextureTool.shrink(im, textureSize, size);
                if (im == null) size[0] = size[1] = 1;
                tex[materials.colorTex.get(g)] = new AvatarModel.Tex(e.baseName(), size[0], size[1], TextureTool.png(px, size[0], size[1], false));
            }
            if (materials.maskTex.containsKey(g)) {
                boolean relief = materials.reliefs.contains(g);
                int[] px = im == null ? new int[]{relief ? 0xff808080 : -1} : TextureTool.shrink(im, relief ? textureSize : textureSize / 2, size);
                if (im == null) size[0] = size[1] = 1;
                else if (relief) TextureTool.relief(px);
                tex[colors + materials.maskTex.get(g)] = new AvatarModel.Tex(e.baseName(), size[0], size[1], TextureTool.png(px, size[0], size[1], true));
            }
            if (iconOf.containsKey(g)) {
                int[] px = im == null ? new int[]{0} : TextureTool.shrink(im, 64, size);
                if (im == null) size[0] = size[1] = 1;
                icons[iconOf.get(g)] = new AvatarModel.Tex(e.baseName(), size[0], size[1], TextureTool.png(px, size[0], size[1], false));
            }
            if (im != null && materials.averages.containsKey(g)) {
                double r = 0, gr = 0, b = 0;
                int[] px = TextureTool.shrink(im, 32, size);
                for (int p : px) {
                    r += Math.pow((p >> 16 & 255) / 255.0, 2.2);
                    gr += Math.pow((p >> 8 & 255) / 255.0, 2.2);
                    b += Math.pow((p & 255) / 255.0, 2.2);
                }
                for (AvatarModel.Layer l : materials.averages.get(g)) {
                    l.r = (float) (r / px.length);
                    l.g = (float) (gr / px.length);
                    l.b = (float) (b / px.length);
                }
            }
            progress.at("vrcavatars.step.textures", 0.6f + 0.38f * done.incrementAndGet() / all.size());
            } finally {
                room.release();
            }
            return null;
            }));
        });
        for (java.util.concurrent.Future<?> f : jobs) f.get();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw new IOException("Texture conversion failed", e);
        } finally {
            pool.shutdownNow();
        }
        out.textures.addAll(Arrays.asList(tex));
        out.icons.addAll(Arrays.asList(icons));
    }

    // ---- moving parts ----

    private void constraints() {
        for (Map.Entry<SceneTree.Go, Integer> e : ordered()) for (Map<String, Object> d : e.getKey().constraints) {
            List<Object> src = list(d.get("m_Sources")), to = list(d.get("m_TranslationOffsets")), ro = list(d.get("m_RotationOffsets"));
            if (src.isEmpty()) continue;
            AvatarModel.Constraint c = new AvatarModel.Constraint();
            c.node = e.getValue();
            boolean parent = d.containsKey("m_TranslationOffsets");
            c.position = parent || d.containsKey("m_TranslationOffset");
            c.rotation = parent || d.containsKey("m_RotationOffset");
            c.weight = str(d, "m_Enabled").equals("0") || str(d, "m_IsContraintActive").equals("0") ? 0 : num(d, 1, "m_Weight");
            c.sources = new int[src.size()];
            c.weights = new float[src.size()];
            c.offsets = new float[src.size() * 7];
            for (int i = 0; i < c.sources.length; i++) {
                c.sources[i] = sourceNode(path(src.get(i), "sourceTransform"));
                c.weights[i] = num(src.get(i), 0, "weight");
                Object t = parent ? (i < to.size() ? to.get(i) : null) : d.get("m_TranslationOffset"), r = parent ? (i < ro.size() ? ro.get(i) : null) : d.get("m_RotationOffset");
                c.offsets[i * 7] = -num(t, 0, "x");
                c.offsets[i * 7 + 1] = num(t, 0, "y");
                c.offsets[i * 7 + 2] = num(t, 0, "z");
                Quaternionf q = new Quaternionf().rotationYXZ((float) Math.toRadians(-num(r, 0, "y")), (float) Math.toRadians(num(r, 0, "x")), (float) Math.toRadians(-num(r, 0, "z")));
                c.offsets[i * 7 + 3] = q.x; c.offsets[i * 7 + 4] = q.y; c.offsets[i * 7 + 5] = q.z; c.offsets[i * 7 + 6] = q.w;
            }
            if (parent) constraintByPath.put(e.getKey().path(), out.constraints.size());
            out.constraints.add(c);
        }
    }

    private Map<Long, SceneTree.Go> ids = Map.of();

    private int sourceNode(Object ref) {
        SceneTree.Go g = ids.get(id(ref));
        return g == null ? -1 : nodeOf.getOrDefault(g, -1);
    }

    private List<Map.Entry<SceneTree.Go, Integer>> ordered() {
        List<Map.Entry<SceneTree.Go, Integer>> l = new ArrayList<>(nodeOf.entrySet());
        l.sort(Map.Entry.comparingByValue());
        return l;
    }

    private void springs() {
        Set<Integer> taken = new HashSet<>();
        for (Map.Entry<SceneTree.Go, Integer> e : ordered()) for (Map<String, Object> d : e.getKey().scripts) {
            boolean phys = d.containsKey("pull") && d.containsKey("rootTransform"), dyn = d.containsKey("m_Damping") && d.containsKey("m_Elasticity");
            if ((!phys && !dyn) || str(d, "m_Enabled").equals("0")) continue;
            int root = sourceNode(d.get(phys ? "rootTransform" : "m_Root"));
            if (root < 0) root = e.getValue();
            Set<Integer> ignore = new HashSet<>();
            for (Object i : list(d.get(phys ? "ignoreTransforms" : "m_Exclusions"))) ignore.add(sourceNode(i));
            AvatarModel.Spring proto = new AvatarModel.Spring();
            proto.pull = phys ? num(d, 0.2f, "pull") + 0.7f * num(d, 0, "stiffness") : num(d, 0.1f, "m_Elasticity") + num(d, 0.1f, "m_Stiffness");
            proto.spring = phys ? num(d, 0.2f, "spring") : 1 - num(d, 0.1f, "m_Damping");
            proto.gravity = phys ? num(d, 0, "gravity") : 0;
            proto.immobile = phys ? num(d, 0, "immobile") : num(d, 0, "m_Inert");
            proto.maxAngle = phys && num(d, 0, "limitType") != 0 ? Math.max(num(d, 45, "maxAngleX"), num(d, 0, "maxAngleZ")) : 180;
            chain(root, new ArrayList<>(), ignore, proto, taken);
        }
    }

    /** Splits a bone tree into single chains; branching bones themselves stay rigid. */
    private void chain(int node, List<Integer> cur, Set<Integer> ignore, AvatarModel.Spring proto, Set<Integer> taken) {
        if (ignore.contains(node) || Arrays.stream(out.human).anyMatch(h -> h == node) || !taken.add(node)) {
            finish(cur, proto);
            return;
        }
        List<Integer> kids = new ArrayList<>();
        for (int i = node + 1; i < out.nodes.size(); i++) if (out.nodes.get(i).parent == node && !ignore.contains(i)) kids.add(i);
        if (kids.size() > 1) {
            finish(cur, proto);
            for (int k : kids) chain(k, new ArrayList<>(), ignore, proto, taken);
            return;
        }
        cur.add(node);
        if (kids.isEmpty()) finish(cur, proto);
        else chain(kids.get(0), cur, ignore, proto, taken);
    }

    private void finish(List<Integer> c, AvatarModel.Spring p) {
        if (c.size() < 2) return;
        AvatarModel.Spring s = new AvatarModel.Spring();
        s.chain = c.stream().mapToInt(i -> i).toArray();
        s.pull = p.pull; s.spring = p.spring; s.gravity = p.gravity; s.immobile = p.immobile; s.maxAngle = p.maxAngle;
        out.springs.add(s);
    }

    // ---- menus and animations ----

    private record Entry(List<String> path, String label, int type, String param, float value, String icon) {
    }

    private void menus(SceneTree tree, String base) throws IOException {
        List<Entry> entries = new ArrayList<>();
        walkMenu(guid(tree.descriptor.get("expressionsMenu")), new ArrayList<>(), entries, new HashSet<>(), out.menu);
        Map<String, Float> saved = new HashMap<>();
        for (UnityObject o : UnityYaml.parse(read(guid(tree.descriptor.get("expressionParameters")))))
            for (Object p : list(o.data().get("parameters"))) saved.put(str(p, "name"), num(p, 0, "defaultValue"));

        String fx = "", gesture = "";
        List<AnimatorReader> body = new ArrayList<>();
        for (Object l : list(tree.descriptor.get("baseAnimationLayers"))) {
            String g = guid(path(l, "animatorController"));
            if (num(l, 0, "type") == 5) fx = g;
            if (num(l, 0, "type") == 3) gesture = g;
            // the action layer (emotes) speaks before the base layer (poses)
            if ((num(l, 0, "type") == 4 || num(l, 0, "type") == 0) && read(g) != null) body.add(num(l, 0, "type") == 4 ? 0 : body.size(), new AnimatorReader(UnityYaml.parse(read(g))));
        }
        List<AnimatorReader> readers = new ArrayList<>();
        for (String g : new String[]{fx, gesture}) if (read(g) != null) readers.add(new AnimatorReader(UnityYaml.parse(read(g))));
        if (readers.isEmpty() && tree.animator != null && read(guid(tree.animator.get("m_Controller"))) != null)
            readers.add(new AnimatorReader(UnityYaml.parse(read(guid(tree.animator.get("m_Controller"))))));

        Map<String, List<Entry>> toggles = new LinkedHashMap<>(), sliders = new LinkedHashMap<>();
        for (Entry e : entries) (e.type == 200 ? sliders : toggles).computeIfAbsent(e.param, k -> new ArrayList<>()).add(e);
        Set<String> driven = new HashSet<>(toggles.keySet());
        driven.addAll(sliders.keySet());
        Set<Integer> baseClips = new TreeSet<>();
        for (AnimatorReader a : readers) for (AnimatorReader.Layer y : a.layers) {
            if (y.params.stream().anyMatch(driven::contains) || y.params.stream().anyMatch(p -> p.startsWith("Gesture"))) continue;
            int c = motion(a, a.settle(y, saved), null, saved);
            if (c >= 0) baseClips.add(c);
        }
        out.baseClips = baseClips.stream().mapToInt(i -> i).toArray();

        toggles.forEach((param, es) -> toggle(readers, saved, param, es));
        sliders.forEach((param, es) -> slider(readers, saved, param, es.get(0)));
        emotes(body, saved, entries);
        gestures(readers, saved);
    }

    /** Drops menu entries that ended up without an effect, and submenus left empty. */
    private List<AvatarModel.MenuItem> prune(List<AvatarModel.MenuItem> l) {
        List<AvatarModel.MenuItem> r = new ArrayList<>();
        for (AvatarModel.MenuItem i : l) {
            if (i.control().isEmpty()) {
                List<AvatarModel.MenuItem> k = prune(i.items());
                if (!k.isEmpty()) r.add(new AvatarModel.MenuItem(i.label(), i.icon(), "", false, 0, k));
                continue;
            }
            for (Control c : out.controls) if (c.id.equals(i.control())) {
                boolean whole = !i.set() || c.kind == Kind.TOGGLE;
                if (whole || c.options.stream().anyMatch(o -> Math.abs(o.value() - i.value()) < 0.01f)) r.add(new AvatarModel.MenuItem(i.label(), i.icon(), c.id, !whole, whole ? 0 : i.value(), prune(i.items())));
            }
        }
        return r;
    }

    private byte[] read(String guid) {
        try {
            return guid.isEmpty() || !pkg.entries().containsKey(guid) ? null : pkg.read(guid);
        } catch (IOException e) {
            return null;
        }
    }

    private void walkMenu(String g, List<String> path, List<Entry> out, Set<String> seen, List<AvatarModel.MenuItem> tree) {
        if (path.size() > 12 || !seen.add(g)) return;
        for (UnityObject o : UnityYaml.parse(read(g))) for (Object c : list(o.data().get("controls"))) {
            String label = str(c, "name").replaceAll("<[^>]*>", "").trim(), param = str(c, "parameter", "name");
            int type = (int) num(c, 0, "type");
            List<Object> subs = list(map(c).get("subParameters"));
            String all = label + " " + param + (subs.isEmpty() ? "" : " " + str(subs.get(0), "name"));
            if (ContentFilter.menu(all)) continue;
            if (type == 103) {
                List<String> p = new ArrayList<>(path);
                p.add(label);
                AvatarModel.MenuItem sub = new AvatarModel.MenuItem(label, icon(guid(map(c).get("icon"))), "", false, 0, new ArrayList<>());
                tree.add(sub);
                walkMenu(guid(map(c).get("subMenu")), p, out, seen, sub.items());
            } else if (type == 101 || type == 102) {
                if (!param.isEmpty()) tree.add(new AvatarModel.MenuItem(label, icon(guid(map(c).get("icon"))), param, true, num(c, 1, "value"), new ArrayList<>()));
                if (!param.isEmpty()) out.add(new Entry(List.copyOf(path), label, 102, param, num(c, 1, "value"), guid(map(c).get("icon"))));
            } else if (type >= 200) {
                // a radial may also switch something on while it is open (GoGo Loco's dances and its height slider)
                if (!param.isEmpty() && !subs.isEmpty()) {
                    int pic = icon(guid(map(c).get("icon")));
                    out.add(new Entry(List.copyOf(path), label, 103, param, num(c, 1, "value"), guid(map(c).get("icon"))));
                    tree.add(new AvatarModel.MenuItem(label, pic, param, true, num(c, 1, "value"), List.of(new AvatarModel.MenuItem(label, pic, str(subs.get(0), "name"), false, 0, List.of()))));
                    continue;
                }
                String[] axis = {" X", " Y", " -X", " -Y"};
                for (int i = 0; i < subs.size() && i < 4; i++) {
                    String n = str(subs.get(i), "name");
                    if (!n.isEmpty()) tree.add(new AvatarModel.MenuItem(subs.size() == 1 ? label : label + axis[i], icon(guid(map(c).get("icon"))), n, false, 0, new ArrayList<>()));
                    if (!n.isEmpty()) out.add(new Entry(List.copyOf(path), subs.size() == 1 ? label : label + axis[i], 200, n, 0, guid(map(c).get("icon"))));
                }
            }
        }
        seen.remove(g);
    }

    private void toggle(List<AnimatorReader> readers, Map<String, Float> saved, String param, List<Entry> es) {
        Control c = new Control();
        c.id = param;
        c.def = saved.getOrDefault(param, 0f);
        Map<Float, String> labels = new LinkedHashMap<>();
        for (Entry e : es) labels.putIfAbsent(e.value, e.label);
        boolean single = labels.size() == 1;
        c.kind = single ? Kind.TOGGLE : Kind.CHOICE;
        c.label = single || es.get(0).path.isEmpty() ? es.get(0).label : single(es) ? param : es.get(0).path.get(es.get(0).path.size() - 1);
        if (!single) c.label = spaced(param);
        Map<Float, String> all = new LinkedHashMap<>();
        if (!labels.containsKey(0f)) all.put(0f, "");
        all.putAll(labels);
        Set<Long> settled = new HashSet<>();
        AnimatorReader extra = null;
        AnimatorReader.Layer extraLayer = null;
        for (Map.Entry<Float, String> v : all.entrySet()) {
            Map<String, Float> set = new HashMap<>(saved);
            set.put(param, v.getKey());
            Set<Integer> clips = new TreeSet<>();
            for (AnimatorReader a : readers) for (AnimatorReader.Layer y : a.layers) {
                if (!y.params.contains(param)) continue;
                long s = a.settle(y, set);
                settled.add(s);
                int k = motion(a, s, null, set);
                if (k >= 0) clips.add(k);
                if (single && y.states.size() > 6) {
                    extra = a;
                    extraLayer = y;
                }
            }
            int pic = -1;
            for (Entry e : es) if (e.value == v.getKey()) pic = icon(e.icon);
            c.options.add(new Option(v.getValue(), v.getKey(), clips.stream().mapToInt(i -> i).toArray(), pic));
        }
        c.icon = icon(es.get(0).icon);
        // object systems (e.g. weapons) have many more states than the menu can reach: offer them too
        if (extra != null) {
            Option off = c.options.get(0), on = c.options.get(1);
            // the menu value alone does not reach a visible state (it waits for a hand gesture)
            boolean stuck = Arrays.equals(off.clips(), on.clips());
            if (stuck) c.options.remove(1);
            // the first reachable state takes the place of the menu's own value
            float next = stuck ? on.value() : 100;
            for (long s : extraLayer.states) {
                String name = extra.stateName(s);
                if (settled.contains(s) || name.matches("(?i).*(off|sync|drop|world|network|remote|local).*| *") || name.matches(".* \\d")) continue;
                int k = motion(extra, s, null, saved);
                if (k < 0) continue;
                boolean moves = out.clips.get(k).curves.stream().anyMatch(q -> q.target() == Target.CONSTRAINT || q.target() == Target.EULER);
                if (!moves) continue;
                Set<Integer> clips = new TreeSet<>();
                if (!stuck) for (int i : on.clips()) clips.add(i);
                clips.add(k);
                if (extra.passing(s)) {
                    Control act = new Control();
                    act.kind = Kind.ACTION;
                    act.category = Category.ANIMATIONS;
                    act.id = "action:" + name;
                    act.label = spaced(name.replace(" test", ""));
                    act.options.add(new Option("", 1, new int[]{k}));
                    if (out.controls.stream().noneMatch(q -> q.id.equals(act.id))) out.controls.add(act);
                } else {
                    c.options.add(new Option(spaced(name), next, clips.stream().mapToInt(i -> i).toArray()));
                    next = Math.max(100, next + 1);
                }
            }
            if (c.options.size() > 2) {
                c.kind = Kind.CHOICE;
                Option o = c.options.get(1);
                if (!stuck)
                c.options.set(1, new Option(o.label().isEmpty() ? c.label : o.label(), o.value(), o.clips(), o.icon()));
            }
        }
        int[] first = c.options.get(0).clips();
        boolean changes = c.options.stream().anyMatch(o -> !Arrays.equals(o.clips(), first));
        if (!changes || c.options.stream().noneMatch(o -> visible(o.clips()))) return;
        c.category = category(es.get(0), c);
        out.controls.add(c);
    }

    private final Map<String, Integer> iconOf = new HashMap<>();

    private int icon(String guid) {
        return materials.isPicture(guid) ? iconOf.computeIfAbsent(guid, k -> iconOf.size()) : -1;
    }

    private static boolean single(List<Entry> es) {
        return es.stream().map(Entry::path).distinct().count() > 1;
    }

    /** Whether the clips touch anything that is actually drawn (particles, sounds and contacts are not). */
    private boolean visible(int[] clips) {
        for (int k : clips) for (Curve q : out.clips.get(k).curves) {
            if (q.target() != Target.ACTIVE) return true;
            for (AvatarModel.Part p : out.parts) for (int n = p.node; n >= 0; n = out.nodes.get(n).parent) if (n == q.index()) return true;
        }
        return false;
    }

    private boolean empty(int[] clips) {
        for (int k : clips) if (!out.clips.get(k).curves.isEmpty()) return false;
        return true;
    }

    private void slider(List<AnimatorReader> readers, Map<String, Float> saved, String param, Entry e) {
        Set<Integer> clips = new TreeSet<>();
        for (AnimatorReader a : readers) for (AnimatorReader.Layer y : a.layers) if (y.params.contains(param)) {
            int k = motion(a, a.settle(y, saved), param, saved);
            if (k >= 0) clips.add(k);
        }
        Control c = new Control();
        c.id = param;
        c.label = e.label.replaceAll("\\s+", " ");
        c.kind = Kind.SLIDER;
        c.icon = icon(e.icon);
        c.def = saved.getOrDefault(param, 0f);
        c.options.add(new Option("", 0, clips.stream().mapToInt(i -> i).toArray()));
        if (clips.isEmpty() || empty(c.options.get(0).clips())) return;
        c.category = category(e, c);
        out.controls.add(c);
    }

    private Category category(Entry e, Control c) {
        String p = String.join(" ", e.path).toLowerCase();
        boolean material = false, visible = false, bones = false;
        for (Option o : c.options) for (int k : o.clips()) for (Curve q : out.clips.get(k).curves) {
            material |= q.target() == Target.MATERIAL;
            visible |= q.target() == Target.ACTIVE || q.target() == Target.ENABLED;
            bones |= q.target() == Target.EULER || q.target() == Target.QUATERNION;
        }
        if (c.kind == Kind.SLIDER && material) return Category.COLORS;
        if (p.matches(".*(cloth|outfit|wear|dress).*")) return Category.CLOTHES;
        if (p.matches(".*(acc|prop|weapon|jewel|tag|item).*")) return Category.ACCESSORIES;
        if (p.matches(".*(colou?r|hue|material).*")) return Category.COLORS;
        if (bones && !visible) return Category.ANIMATIONS;
        if (p.matches(".*(body|hair|face|tail|horn|ear).*")) return Category.BODY;
        return visible ? Category.ACCESSORIES : Category.BODY;
    }

    private static final String[] GESTURES = {"", "Fist", "Open", "Point", "Peace", "RockNRoll", "Gun", "Thumbs up"};

    private void gestures(List<AnimatorReader> readers, Map<String, Float> saved) {
        for (String side : new String[]{"GestureLeft", "GestureRight"}) {
            Control c = new Control();
            c.id = side;
            c.label = side;
            c.kind = Kind.GESTURE;
            c.category = Category.ANIMATIONS;
            for (int v = 0; v <= 7; v++) {
                Map<String, Float> set = new HashMap<>(saved);
                set.put(side, (float) v);
                set.put(side + "Weight", 1f);
                Set<Integer> clips = new TreeSet<>();
                for (AnimatorReader a : readers) for (AnimatorReader.Layer y : a.layers) {
                    if (!y.params.contains(side) || y.states.size() > 24) continue;
                    int k = motion(a, a.settle(y, set), null, set);
                    if (k >= 0) clips.add(k);
                }
                if (v == 0 || !clips.isEmpty()) c.options.add(new Option(GESTURES[v], v, clips.stream().mapToInt(i -> i).toArray()));
            }
            if (c.options.size() > 1) out.controls.add(c);
        }
    }

    /** Switches of GoGo Loco that change how the avatar moves instead of playing something. */
    private static final Set<String> MOVEMENT = Set.of("Go/Stationary", "Go/Locomotion", "Go/JumpAndFall");

    /**
     * Full-body emotes and poses, found the way VRChat finds them: set the parameter as the menu does and see which clip the
     * avatar's body controllers end up playing.
     */
    private void emotes(List<AnimatorReader> body, Map<String, Float> saved, List<Entry> entries) throws IOException {
        Map<String, Float> world = new HashMap<>(saved);
        for (String on : new String[]{"IsLocal", "Grounded", "Upright", "AvatarVersion"}) world.put(on, 1f);
        world.put("TrackingType", 3f);
        Map<String, List<Entry>> byParam = new LinkedHashMap<>();
        for (Entry e : entries) if (e.type != 200 && out.controls.stream().noneMatch(c -> c.id.equals(e.param))) byParam.computeIfAbsent(e.param, k -> new ArrayList<>()).add(e);
        for (Map.Entry<String, List<Entry>> p : byParam.entrySet()) {
            String param = p.getKey();
            Control c = new Control();
            c.id = param;
            c.category = Category.ANIMATIONS;
            c.def = saved.getOrDefault(param, 0f);
            c.icon = icon(p.getValue().get(0).icon);
            if (MOVEMENT.contains(param)) {
                c.label = spaced(param.substring(3));
                c.options.add(new Option("", 0, new int[0]));
                c.options.add(new Option(c.label, 1, new int[0]));
                out.controls.add(c);
                continue;
            }
            c.kind = Kind.POSE;
            c.label = param.equals("VRCEmote") ? "GoGo Loco" : spaced(param);
            c.options.add(new Option("", c.def, new int[0]));
            for (Entry e : p.getValue()) {
                if (c.options.stream().anyMatch(o -> Math.abs(o.value() - e.value) < 0.01f)) continue;
                boolean plain = param.equals("VRCEmote") && (e.value >= 200 && e.value <= 202 || e.value == 255);
                int k = plain ? -1 : emote(body, world, param, c.def, e.value);
                if (k >= 0) c.options.add(new Option(e.label.isEmpty() ? clipName(out.clips.get(k).name) : e.label, e.value, new int[]{k}, icon(e.icon)));
                // 200 and 255 mean "just the slider" and "stop"; 201 and 202 nudge the height
                else if (plain) c.options.add(new Option(e.label, e.value, new int[0], icon(e.icon)));
            }
            if (c.options.stream().anyMatch(o -> o.clips().length > 0)) out.controls.add(c);
        }
        for (Entry e : entries) if (e.type == 200) height(body, saved, e.param, e.icon);
        Set<String> radials = new TreeSet<>();
        collectSliders(out.menu, radials);
        for (String s : radials) height(body, saved, s, "");
    }

    private static void collectSliders(List<AvatarModel.MenuItem> l, Set<String> to) {
        for (AvatarModel.MenuItem i : l) {
            if (!i.control().isEmpty() && !i.set()) to.add(i.control());
            collectSliders(i.items(), to);
        }
    }

    private boolean humanoid(int clip) {
        return clip >= 0 && out.clips.get(clip).curves.stream().filter(c -> c.target() == Target.MUSCLE).count() > 20;
    }

    private int emote(List<AnimatorReader> body, Map<String, Float> world, String param, float idle, float value) {
        Map<String, Float> set = new HashMap<>(world);
        set.put(param, value);
        for (AnimatorReader a : body) for (AnimatorReader.Layer y : a.layers) {
            if (!y.params.contains(param)) continue;
            set.put(param, idle);
            long rest = a.settle(y, set);
            set.put(param, value);
            long s = a.settle(y, set);
            int k = s == rest ? -1 : motion(a, s, null, set);
            if (humanoid(k)) return k;
        }
        for (AnimatorReader a : body) for (AnimatorReader.Layer y : a.layers) for (long s : a.tiedTo(y, param, value)) {
            int k = motion(a, s, null, set);
            if (humanoid(k)) return k;
        }
        return -1;
    }

    /** A slider that moves the whole body up and down (a blend of clips that only contain the root height). */
    private void height(List<AnimatorReader> body, Map<String, Float> saved, String param, String icon) throws IOException {
        if (out.controls.stream().anyMatch(c -> c.id.equals(param))) return;
        for (AnimatorReader a : body) for (AnimatorReader.Layer y : a.layers) for (long s : y.states) {
            AnimatorReader.Motion m = a.motion(s);
            UnityPackage.Entry e = pkg.entries().get(m.clip());
            if (!m.timeParam().equals(param) || e == null || !e.extension().equals("asset")) continue;
            float[] keys = heights(m.clip());
            if (keys == null) continue;
            int n = keys.length / 2;
            float def = saved.getOrDefault(param, 0f);
            float[] t = new float[n], v = new float[n];
            for (int i = 0; i < n; i++) { t[i] = keys[i * 2]; v[i] = keys[i * 2 + 1]; }
            float zero = new Curve(Target.HEIGHT, 0, 0, t, v.clone()).at(def);
            for (int i = 0; i < n; i++) v[i] = v[i] < zero ? (v[i] - zero) / zero : v[i] - zero;
            Clip clip = new Clip();
            clip.name = e.baseName();
            clip.length = 1;
            clip.curves.add(new Curve(Target.HEIGHT, 0, 0, t, v));
            Control c = new Control();
            c.id = param;
            c.label = "vrcavatars.control.height";
            c.kind = Kind.SLIDER;
            c.category = Category.ANIMATIONS;
            c.def = def;
            c.icon = icon(icon);
            c.options.add(new Option("", 0, new int[]{out.clips.size()}));
            out.clips.add(clip);
            out.controls.add(c);
            return;
        }
    }

    /** Threshold and root height pairs of a blend tree asset, or null. */
    private float[] heights(String guid) throws IOException {
        Map<Long, Map<String, Object>> trees = new HashMap<>();
        Map<String, Object> main = null;
        for (UnityObject o : UnityYaml.parse(pkg.read(guid))) if (o.classId() == 206) {
            trees.put(o.fileId(), o.data());
            if (o.fileId() == 20600000L) main = o.data();
        }
        List<Object> kids = main == null ? List.of() : list(main.get("m_Childs"));
        if (kids.size() < 2) return null;
        float[] r = new float[kids.size() * 2];
        for (int i = 0; i < kids.size(); i++) {
            Object m = path(kids.get(i), "m_Motion");
            for (int d = 0; d < 8 && guid(m).isEmpty(); d++) {
                List<Object> k = list(trees.getOrDefault(id(m), Map.of()).get("m_Childs"));
                if (k.isEmpty()) return null;
                m = path(k.get(0), "m_Motion");
            }
            Float y = null;
            for (ClipText.Raw c : ClipText.parse(read(guid(m))).curves) if (c.attribute.equals("RootT.y") && c.n > 0) y = c.values[0];
            if (y == null) return null;
            r[i * 2] = num(kids.get(i), 0, "m_Threshold");
            r[i * 2 + 1] = y;
            if (i > 0 && r[i * 2] <= r[i * 2 - 2]) return null;
        }
        return r;
    }

    private static String clipName(String n) {
        return spaced(n.replaceAll("(?i)\\(?by_?\\s?\\w+\\)?|_by_\\w+", "").replaceAll("^[SCP] ", "").replaceAll("[_\\s]+", " ").replace("(pack)", "").trim());
    }

    private static String spaced(String s) {
        s = s.replace('_', ' ').replace("-stationaty", "").replace("-stationary", "").replaceAll("(?<=[a-z])(?=[A-Z])", " ").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private int motion(AnimatorReader a, long state, String sliderParam, Map<String, Float> values) {
        if (state == 0) return -1;
        AnimatorReader.Motion m = a.motion(state);
        try {
            if (!m.clip().isEmpty()) return clip(m.clip());
            if (m.children().isEmpty()) return -1;
            if (m.blendParam().equals(sliderParam)) return blend(m);
            float v = values.getOrDefault(m.blendParam(), 0f);
            AnimatorReader.Child best = m.children().get(0);
            for (AnimatorReader.Child c : m.children()) if (Math.abs(c.threshold() - v) < Math.abs(best.threshold() - v)) best = c;
            return clip(best.clip());
        } catch (IOException e) {
            return -1;
        }
    }

    /** Joins the first frames of a one-dimensional blend into one clip of length 1. */
    private int blend(AnimatorReader.Motion m) throws IOException {
        String key = "blend:" + m.blendParam() + m.children();
        if (clipOf.containsKey(key)) return clipOf.get(key);
        Map<String, List<float[]>> keys = new LinkedHashMap<>();
        Map<String, Curve> proto = new HashMap<>();
        for (AnimatorReader.Child c : m.children()) {
            int k = clip(c.clip());
            if (k < 0) continue;
            for (Curve q : out.clips.get(k).curves) {
                String id = q.target() + ":" + q.index() + ":" + q.sub();
                proto.putIfAbsent(id, q);
                keys.computeIfAbsent(id, x -> new ArrayList<>()).add(new float[]{Math.min(1, Math.max(0, c.threshold())), q.values()[0]});
            }
        }
        Clip r = new Clip();
        r.name = m.blendParam();
        r.length = 1;
        keys.forEach((id, l) -> {
            float[] t = new float[l.size()], v = new float[l.size()];
            for (int i = 0; i < t.length; i++) { t[i] = l.get(i)[0]; v[i] = l.get(i)[1]; }
            r.curves.add(new Curve(proto.get(id).target(), proto.get(id).index(), proto.get(id).sub(), t, v));
        });
        clipOf.put(key, out.clips.size());
        out.clips.add(r);
        return out.clips.size() - 1;
    }

    private static final Set<String> VECTORS = Set.of("m_PositionCurves", "m_ScaleCurves", "m_EulerCurves", "m_RotationCurves");

    private int clip(String g) throws IOException {
        Integer known = clipOf.get(g);
        if (known != null) return known;
        UnityPackage.Entry e = pkg.entries().get(g);
        if (e == null || !e.extension().equals("anim") || ContentFilter.clip(e.path())) return -1;
        ClipText t = ClipText.parse(pkg.read(g));
        Clip c = new Clip();
        c.name = e.baseName();
        c.length = t.length;
        c.loop = t.loop;
        for (ClipText.Raw r : t.curves) {
            Integer node = nodeByPath.get(r.path), part = partByPath.get(r.path);
            String a = r.attribute;
            if (r.section.equals("m_PPtrCurves")) {
                int slot = SceneTree.arrayIndex(a);
                if (part == null || slot < 0 || slot >= out.parts.get(part).materials.length || !a.startsWith("m_Materials") || r.refs == null) continue;
                float[] times = new float[r.n], v = new float[r.n];
                int n = 0;
                for (int i = 0; i < r.n; i++) {
                    UnityPackage.Entry me = pkg.entries().get(r.refs[i]);
                    int m = me != null && me.extension().equals("mat") ? material(r.refs[i]) : -1;
                    if (m < 0) continue;
                    times[n] = r.times[i];
                    v[n++] = m;
                }
                if (n > 0) c.curves.add(new Curve(Target.SLOT, part, slot, Arrays.copyOf(times, n), Arrays.copyOf(v, n)));
            } else if (VECTORS.contains(r.section)) {
                if (node == null) continue;
                Target k = switch (r.section) {
                    case "m_PositionCurves" -> Target.POSITION;
                    case "m_ScaleCurves" -> Target.SCALE;
                    case "m_EulerCurves" -> Target.EULER;
                    default -> Target.QUATERNION;
                };
                for (int s = 0; s < (k == Target.QUATERNION ? 4 : 3); s++) {
                    boolean flip = k == Target.POSITION ? s == 0 : k != Target.SCALE && (s == 1 || s == 2);
                    scalar(c, k, node, s, r, s, flip ? -1 : 1, k == Target.EULER ? 0.05f : 1e-4f);
                }
            } else if (r.classId == 95) {
                int m = Muscles.id(a);
                if (m >= 0) scalar(c, Target.MUSCLE, m, 0, r, 0, 1, 0.004f);
                else if (a.startsWith("RootQ.")) scalar(c, Target.ROOT_Q, 0, "xyzw".indexOf(a.charAt(6)), r, 0, 1, 0.002f);
            } else if (a.equals("m_IsActive")) {
                if (node != null) scalar(c, Target.ACTIVE, node, 0, r, 0, 1, 0);
            } else if (a.equals("m_Enabled") && (r.classId == 137 || r.classId == 23)) {
                if (part != null) scalar(c, Target.ENABLED, part, 0, r, 0, 1, 0);
            } else if (a.startsWith("blendShape.")) {
                int s = part == null ? -1 : out.parts.get(part).shape(a.substring(11));
                if (s >= 0) scalar(c, Target.SHAPE, part, s, r, 0, 0.01f, 0.002f);
            } else if (a.startsWith("material.")) {
                int p = part == null ? -1 : MatProp.id(a.substring(9));
                if (p < 0) continue;
                boolean used = false;
                for (int m : out.parts.get(part).materials) used |= m >= 0 && MaterialReader.uses(out.materials.get(m), p);
                if (used) scalar(c, Target.MATERIAL, part, p, r, 0, 1, 0.002f);
            } else if (a.startsWith("m_Sources.") && a.endsWith(".weight")) {
                Integer k = constraintByPath.get(r.path);
                int s = SceneTree.arrayIndex(a);
                if (k != null && s >= 0 && s < out.constraints.get(k).sources.length) scalar(c, Target.CONSTRAINT, k, s, r, 0, 1, 0.001f);
            }
        }
        clipOf.put(g, out.clips.size());
        out.clips.add(c);
        return out.clips.size() - 1;
    }

    private static void scalar(Clip c, Target t, int index, int sub, ClipText.Raw r, int comp, float mul, float eps) {
        float[] v = new float[r.n];
        for (int i = 0; i < r.n; i++) v[i] = r.values[i * 4 + comp] * mul;
        int[] keep = ClipText.simplify(r.times, v, r.n, eps);
        // a constant needs one key
        if (keep.length == 2 && Math.abs(v[keep[0]] - v[keep[1]]) < 1e-6f) keep = new int[]{keep[0]};
        float[] tt = new float[keep.length], vv = new float[keep.length];
        for (int i = 0; i < keep.length; i++) { tt[i] = r.times[keep[i]]; vv[i] = v[keep[i]]; }
        if (tt.length > 0) c.curves.add(new Curve(t, index, sub, tt, vv));
    }

    // ---- finishing touches ----

    private void covers() {
        cover(ContentFilter::lowerGarment);
        // only avatars that bring underwear for the chest need one kept there
        if (out.parts.stream().anyMatch(p -> ContentFilter.bra(p.name))) cover(ContentFilter::upperGarment);
    }

    private void cover(java.util.function.Predicate<String> kind) {
        List<Integer> g = new ArrayList<>();
        for (int i = 0; i < out.parts.size(); i++) if (kind.test(out.parts.get(i).name)) g.add(i);
        Look def = Look.of(out, Map.of());
        g.sort((a, b) -> Boolean.compare(def.visible(out, b), def.visible(out, a)));
        if (g.isEmpty()) return;
        // drop choices that would leave nothing on
        if (def.visible(out, g.get(0))) for (Control c : out.controls) if (c.kind == Kind.CHOICE) c.options.removeIf(o -> {
            if (Math.abs(o.value() - c.def) < 0.01f) return false;
            Look l = Look.of(out, Map.of(c.id, o.value()));
            return g.stream().noneMatch(i -> l.visible(out, i));
        });
        out.covers.add(g.stream().mapToInt(i -> i).toArray());
    }

    private void measure() {
        Rig rig = new Rig(out);
        Look look = Look.of(out, Map.of());
        rig.pose(new dev.vrcavatars.core.anim.HumanPose(), look, 0, null, 0);
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < out.parts.size(); i++) if (look.visible(out, i)) {
            AvatarModel.Part p = out.parts.get(i);
            float[] v = new float[p.position.length], n = new float[p.position.length];
            rig.skin(p, Rig.morph(p, look.shapes[i]), v, n);
            for (int k = 1; k < v.length; k += 3) { lo = Math.min(lo, v[k]); hi = Math.max(hi, v[k]); }
        }
        out.height = Math.max(0.1f, Math.min(20, hi - lo));
    }
}
