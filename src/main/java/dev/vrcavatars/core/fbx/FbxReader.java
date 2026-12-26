package dev.vrcavatars.core.fbx;

import org.joml.Matrix4d;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Binary FBX reader for meshes, skins and blendshapes. */
public final class FbxReader {
    private static final byte[] MAGIC = "Kaydara FBX Binary  \0".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_ARRAY = 64_000_000;

    private static final class El {
        String name;
        List<Object> props = new ArrayList<>();
        List<El> kids = new ArrayList<>();

        El kid(String n) {
            for (El e : kids) if (e.name.equals(n)) return e;
            return null;
        }

        Object prop(int i) {
            return i < props.size() ? props.get(i) : null;
        }

        String str(int i) {
            return prop(i) instanceof String s ? s : "";
        }

        long id() {
            return prop(0) instanceof Number n ? n.longValue() : 0;
        }

        double[] doubles(String n) {
            El e = kid(n);
            Object o = e == null ? null : e.prop(0);
            if (o instanceof double[] d) return d;
            if (o instanceof float[] f) {
                double[] d = new double[f.length];
                for (int i = 0; i < f.length; i++) d[i] = f[i];
                return d;
            }
            return new double[0];
        }

        int[] ints(String n) {
            El e = kid(n);
            return e != null && e.prop(0) instanceof int[] a ? a : new int[0];
        }

        String label() {
            String s = str(1);
            int z = s.indexOf('\0');
            return z < 0 ? s : s.substring(0, z);
        }
    }

    private final ByteBuffer b;
    private final boolean wide;
    private final Map<Long, El> objects = new HashMap<>();
    private final Map<Long, List<Long>> children = new HashMap<>();

    private FbxReader(ByteBuffer b, boolean wide) {
        this.b = b;
        this.wide = wide;
    }

    public static FbxScene read(byte[] data) throws IOException {
        if (data.length < 27 || !Arrays.equals(data, 0, MAGIC.length, MAGIC, 0, MAGIC.length)) throw new IOException("Not a binary FBX file");
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int version = b.getInt(23);
        b.position(27);
        try {
            return new FbxReader(b, version >= 7500).scene();
        } catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException | DataFormatException | NegativeArraySizeException e) {
            throw new IOException("Damaged FBX file", e);
        }
    }

    private long num() {
        return wide ? b.getLong() : b.getInt() & 0xffffffffL;
    }

    private El element(int depth) throws IOException, DataFormatException {
        if (depth > 40) throw new IOException("FBX nesting too deep");
        long end = num();
        long count = num();
        num();
        int nl = b.get() & 0xff;
        byte[] n = new byte[nl];
        b.get(n);
        if (end == 0) return null;
        if (end < b.position() || end > b.capacity()) throw new IOException("Damaged FBX file");
        El e = new El();
        e.name = new String(n, StandardCharsets.UTF_8);
        for (long i = 0; i < count; i++) e.props.add(property());
        while (b.position() < end) {
            El k = element(depth + 1);
            if (k == null) break;
            e.kids.add(k);
        }
        b.position((int) end);
        return e;
    }

    private Object property() throws IOException, DataFormatException {
        char t = (char) b.get();
        switch (t) {
            case 'Y': return (int) b.getShort();
            case 'C': return (int) b.get();
            case 'B': return (int) b.get();
            case 'I': return b.getInt();
            case 'F': return b.getFloat();
            case 'D': return b.getDouble();
            case 'L': return b.getLong();
            case 'S': case 'R': {
                int len = b.getInt();
                if (len < 0 || len > b.remaining()) throw new IOException("Damaged FBX file");
                byte[] s = new byte[len];
                b.get(s);
                return t == 'S' ? new String(s, StandardCharsets.UTF_8) : s;
            }
            case 'f': case 'd': case 'l': case 'i': case 'b': case 'c': return array(t);
            default: throw new IOException("Unknown FBX property " + (int) t);
        }
    }

    private Object array(char t) throws IOException, DataFormatException {
        int n = b.getInt();
        int enc = b.getInt();
        int len = b.getInt();
        int size = t == 'd' || t == 'l' ? 8 : t == 'f' || t == 'i' ? 4 : 1;
        if (n < 0 || n > MAX_ARRAY || len < 0 || len > b.remaining()) throw new IOException("Damaged FBX file");
        // deflate cannot expand more than ~1032:1, so a bigger claim is a lie
        if (enc == 1 && (long) n * size > (long) len * 1040 + 1024) throw new IOException("Damaged FBX file");
        if (enc != 1 && (long) n * size > len) throw new IOException("Damaged FBX file");
        ByteBuffer d;
        if (enc == 1) {
            byte[] out = new byte[Math.multiplyExact(n, size)];
            Inflater inf = new Inflater();
            try {
                inf.setInput(b.array(), b.position(), len);
                int at = 0;
                while (at < out.length) {
                    int r = inf.inflate(out, at, out.length - at);
                    if (r <= 0) throw new IOException("Damaged FBX file");
                    at += r;
                }
            } finally {
                inf.end();
            }
            d = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
        } else d = b.slice(b.position(), len).order(ByteOrder.LITTLE_ENDIAN);
        b.position(b.position() + len);
        switch (t) {
            case 'd': { double[] a = new double[n]; d.asDoubleBuffer().get(a); return a; }
            case 'f': { float[] a = new float[n]; d.asFloatBuffer().get(a); return a; }
            case 'l': { long[] a = new long[n]; d.asLongBuffer().get(a); return a; }
            case 'i': { int[] a = new int[n]; d.asIntBuffer().get(a); return a; }
            default: { byte[] a = new byte[n]; d.get(a); return a; }
        }
    }

    private static double[] prop70(El e, String name, double... def) {
        El p = e == null ? null : e.kid("Properties70");
        if (p != null) for (El k : p.kids) {
            if (!k.str(0).equals(name)) continue;
            double[] r = def.clone();
            for (int i = 0; i < r.length; i++) if (k.prop(4 + i) instanceof Number v) r[i] = v.doubleValue();
            return r;
        }
        return def;
    }

    private static Matrix4d euler(double[] deg) {
        return new Matrix4d().rotateZ(Math.toRadians(deg[2])).rotateY(Math.toRadians(deg[1])).rotateX(Math.toRadians(deg[0]));
    }

    private Matrix4d local(El m, double unit) {
        double[] z = {0, 0, 0};
        double[] t = prop70(m, "Lcl Translation", z), ro = prop70(m, "RotationOffset", z), rp = prop70(m, "RotationPivot", z);
        double[] so = prop70(m, "ScalingOffset", z), sp = prop70(m, "ScalingPivot", z), s = prop70(m, "Lcl Scaling", 1, 1, 1);
        return new Matrix4d()
                .translate((t[0] + ro[0] + rp[0]) * unit, (t[1] + ro[1] + rp[1]) * unit, (t[2] + ro[2] + rp[2]) * unit)
                .mul(euler(prop70(m, "PreRotation", z))).mul(euler(prop70(m, "Lcl Rotation", z)))
                .mul(euler(prop70(m, "PostRotation", z)).invert())
                .translate((so[0] + sp[0] - rp[0]) * unit, (so[1] + sp[1] - rp[1]) * unit, (so[2] + sp[2] - rp[2]) * unit)
                .scale(s[0], s[1], s[2])
                .translate(-sp[0] * unit, -sp[1] * unit, -sp[2] * unit);
    }

    private List<El> kids(long id, String type, String sub) {
        List<El> l = new ArrayList<>();
        for (long c : children.getOrDefault(id, List.of())) {
            El e = objects.get(c);
            if (e != null && e.name.equals(type) && (sub == null || e.str(2).equals(sub))) l.add(e);
        }
        return l;
    }

    private FbxScene scene() throws IOException, DataFormatException {
        El objs = null, conns = null, settings = null;
        while (b.hasRemaining()) {
            El e = element(0);
            if (e == null) break;
            switch (e.name) {
                case "Objects" -> objs = e;
                case "Connections" -> conns = e;
                case "GlobalSettings" -> settings = e;
                default -> { }
            }
        }
        if (objs == null || conns == null) throw new IOException("Damaged FBX file");
        for (El e : objs.kids) objects.put(e.id(), e);
        for (El c : conns.kids) {
            if (c.prop(1) instanceof Number a && c.prop(2) instanceof Number p) children.computeIfAbsent(p.longValue(), k -> new ArrayList<>()).add(a.longValue());
        }
        double unit = prop70(settings, "UnitScaleFactor", 1)[0] * 0.01;
        Matrix4d axis = new Matrix4d();
        if ((int) prop70(settings, "UpAxis", 1)[0] == 2) axis.rotateX(-Math.PI / 2);

        FbxScene out = new FbxScene();
        for (El m : objs.kids) if (m.name.equals("Material")) {
            FbxScene.Material mat = new FbxScene.Material();
            double[] d = prop70(m, "DiffuseColor", 1, 1, 1);
            for (int i = 0; i < 3; i++) mat.diffuse[i] = (float) d[i];
            for (El t : kids(m.id(), "Texture", null)) {
                El f = t.kid("RelativeFilename");
                if (mat.texture == null && f != null) mat.texture = f.str(0);
            }
            out.materials.put(m.label(), mat);
        }
        walk(out, 0, null, axis, unit, 0);
        return out;
    }

    private void walk(FbxScene out, long id, FbxScene.Node parent, Matrix4d base, double unit, int depth) throws IOException {
        if (depth > 256 || out.nodes.size() > 50_000) throw new IOException("Damaged FBX file");
        for (El m : kids(id, "Model", null)) {
            FbxScene.Node n = new FbxScene.Node();
            n.name = m.label();
            n.id = m.id();
            n.parent = parent;
            n.local = local(m, unit);
            if (parent == null) n.local.mulLocal(base);
            n.global = parent == null ? new Matrix4d(n.local) : new Matrix4d(parent.global).mul(n.local);
            for (El mat : kids(m.id(), "Material", null)) n.materials.add(mat.label());
            out.nodes.add(n);
            for (El g : kids(m.id(), "Geometry", "Mesh")) {
                n.mesh = mesh(g, m, unit, base);
                n.mesh.name = n.name;
                n.mesh.node = n;
                out.meshes.add(n.mesh);
                break;
            }
            walk(out, m.id(), n, base, unit, depth + 1);
        }
    }

    private record Key(int cp, float u, float v, float nx, float ny, float nz) {
    }

    private static final class Layer {
        final double[] data;
        final int[] index;
        final String map;
        final int width;

        Layer(El g, String layer, String values, String idx, int width) {
            El e = g.kid(layer);
            this.width = width;
            data = e == null ? new double[0] : e.doubles(values);
            index = e == null ? new int[0] : e.ints(idx);
            El m = e == null ? null : e.kid("MappingInformationType");
            map = m == null ? "" : m.str(0);
        }

        float get(int corner, int cp, int poly, int k) {
            int i = switch (map) {
                case "ByVertice", "ByVertex" -> cp;
                case "ByPolygon" -> poly;
                case "AllSame" -> 0;
                default -> corner;
            };
            if (index.length > 0) i = i < index.length ? index[i] : -1;
            int at = i * width + k;
            return i < 0 || at >= data.length ? 0 : (float) data[at];
        }
    }

    private FbxScene.Mesh mesh(El g, El model, double unit, Matrix4d base) throws IOException {
        double[] cps = g.doubles("Vertices");
        int[] poly = g.ints("PolygonVertexIndex");
        int cpCount = cps.length / 3;
        Layer nor = new Layer(g, "LayerElementNormal", "Normals", "NormalsIndex", 3);
        Layer uvs = new Layer(g, "LayerElementUV", "UV", "UVIndex", 2);
        El lm = g.kid("LayerElementMaterial");
        int[] mats = lm == null ? new int[0] : lm.ints("Materials");
        boolean perPoly = lm != null && lm.kid("MappingInformationType") != null && lm.kid("MappingInformationType").str(0).equals("ByPolygon");

        double[] z = {0, 0, 0};
        double[] gt = prop70(model, "GeometricTranslation", z), gs = prop70(model, "GeometricScaling", 1, 1, 1);
        Matrix4d geo = new Matrix4d().translate(gt[0] * unit, gt[1] * unit, gt[2] * unit).mul(euler(prop70(model, "GeometricRotation", z))).scale(gs[0], gs[1], gs[2]);
        org.joml.Vector3d tmp = new org.joml.Vector3d();

        Map<Key, Integer> seen = new HashMap<>();
        List<Key> verts = new ArrayList<>();
        List<IntList> tris = new ArrayList<>();
        int start = 0, pi = 0;
        IntList face = new IntList();
        for (int i = 0; i < poly.length; i++) {
            int cp = poly[i] < 0 ? ~poly[i] : poly[i];
            if (cp >= cpCount) throw new IOException("Damaged FBX file");
            Key k = new Key(cp, uvs.get(i, cp, pi, 0), uvs.get(i, cp, pi, 1), nor.get(i, cp, pi, 0), nor.get(i, cp, pi, 1), nor.get(i, cp, pi, 2));
            Integer v = seen.get(k);
            if (v == null) {
                v = verts.size();
                seen.put(k, v);
                verts.add(k);
            }
            face.add(v);
            if (poly[i] < 0) {
                int slot = mats.length == 0 ? 0 : Math.max(0, perPoly ? (pi < mats.length ? mats[pi] : 0) : mats[0]);
                if (slot > 1024) throw new IOException("Damaged FBX file");
                while (tris.size() <= slot) tris.add(new IntList());
                for (int k2 = 1; k2 + 1 < face.size; k2++) {
                    tris.get(slot).add(face.a[0]);
                    tris.get(slot).add(face.a[k2]);
                    tris.get(slot).add(face.a[k2 + 1]);
                }
                face.size = 0;
                pi++;
            }
        }

        FbxScene.Mesh m = new FbxScene.Mesh();
        int n = verts.size();
        m.position = new float[n * 3];
        m.normal = new float[n * 3];
        m.uv = new float[n * 2];
        int[] head = new int[cpCount], next = new int[n];
        Arrays.fill(head, -1);
        for (int i = 0; i < n; i++) {
            Key k = verts.get(i);
            tmp.set(cps[k.cp * 3] * unit, cps[k.cp * 3 + 1] * unit, cps[k.cp * 3 + 2] * unit);
            geo.transformPosition(tmp);
            put(m.position, i, tmp);
            tmp.set(k.nx, k.ny, k.nz);
            geo.transformDirection(tmp);
            put(m.normal, i, tmp);
            m.uv[i * 2] = k.u;
            m.uv[i * 2 + 1] = k.v;
            next[i] = head[k.cp];
            head[k.cp] = i;
        }
        m.triangles = new int[tris.size()][];
        for (int i = 0; i < m.triangles.length; i++) m.triangles[i] = tris.get(i).toArray();

        for (El d : kids(g.id(), "Deformer", null)) {
            if (d.str(2).equals("Skin")) skin(m, d, cpCount, head, next, unit, base);
            else if (d.str(2).equals("BlendShape")) for (El ch : kids(d.id(), "Deformer", "BlendShapeChannel")) {
                List<El> targets = kids(ch.id(), "Geometry", "Shape");
                if (targets.isEmpty()) continue;
                El s = targets.get(targets.size() - 1);
                int[] idx = s.ints("Indexes");
                double[] dv = s.doubles("Vertices");
                IntList oi = new IntList();
                FloatList od = new FloatList();
                for (int i = 0; i < idx.length && i * 3 + 2 < dv.length; i++) {
                    if (idx[i] < 0 || idx[i] >= cpCount) throw new IOException("Damaged FBX file");
                    tmp.set(dv[i * 3] * unit, dv[i * 3 + 1] * unit, dv[i * 3 + 2] * unit);
                    if (tmp.lengthSquared() == 0) continue;
                    geo.transformDirection(tmp);
                    for (int v = head[idx[i]]; v >= 0; v = next[v]) {
                        oi.add(v);
                        od.add((float) tmp.x);
                        od.add((float) tmp.y);
                        od.add((float) tmp.z);
                    }
                }
                FbxScene.Shape sh = new FbxScene.Shape();
                sh.name = ch.label();
                sh.index = oi.toArray();
                sh.delta = od.toArray();
                m.shapes.add(sh);
            }
        }
        return m;
    }

    private void skin(FbxScene.Mesh m, El skin, int cpCount, int[] head, int[] next, double unit, Matrix4d base) throws IOException {
        int[] ci = new int[cpCount * 4];
        float[] cw = new float[cpCount * 4];
        for (El c : kids(skin.id(), "Deformer", "Cluster")) {
            List<El> bone = kids(c.id(), "Model", null);
            double[] link = c.doubles("TransformLink");
            if (bone.isEmpty() || link.length != 16) continue;
            int bi = m.boneNames.size();
            m.boneNames.add(bone.get(0).label());
            m.boneIds.add(bone.get(0).id());
            Matrix4d bind = new Matrix4d().set(link);
            bind.m30(bind.m30() * unit).m31(bind.m31() * unit).m32(bind.m32() * unit);
            m.boneBind.add(bind.mulLocal(base));
            int[] idx = c.ints("Indexes");
            double[] w = c.doubles("Weights");
            for (int i = 0; i < idx.length && i < w.length; i++) {
                if (idx[i] < 0 || idx[i] >= cpCount) throw new IOException("Damaged FBX file");
                int lo = idx[i] * 4;
                for (int k = lo + 1; k < idx[i] * 4 + 4; k++) if (cw[k] < cw[lo]) lo = k;
                if (w[i] > cw[lo]) {
                    cw[lo] = (float) w[i];
                    ci[lo] = bi;
                }
            }
        }
        if (m.boneNames.isEmpty()) return;
        int n = m.vertexCount();
        m.boneIndex = new int[n * 4];
        m.boneWeight = new float[n * 4];
        for (int cp = 0; cp < cpCount; cp++) {
            float sum = cw[cp * 4] + cw[cp * 4 + 1] + cw[cp * 4 + 2] + cw[cp * 4 + 3];
            for (int v = head[cp]; v >= 0; v = next[v]) {
                if (sum <= 0) {
                    m.boneWeight[v * 4] = 1;
                    continue;
                }
                for (int k = 0; k < 4; k++) {
                    m.boneIndex[v * 4 + k] = ci[cp * 4 + k];
                    m.boneWeight[v * 4 + k] = cw[cp * 4 + k] / sum;
                }
            }
        }
    }

    private static void put(float[] a, int i, org.joml.Vector3d v) {
        a[i * 3] = (float) v.x;
        a[i * 3 + 1] = (float) v.y;
        a[i * 3 + 2] = (float) v.z;
    }

    private static final class IntList {
        int[] a = new int[16];
        int size;

        void add(int v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            a[size++] = v;
        }

        int[] toArray() {
            return Arrays.copyOf(a, size);
        }
    }

    private static final class FloatList {
        float[] a = new float[16];
        int size;

        void add(float v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            a[size++] = v;
        }

        float[] toArray() {
            return Arrays.copyOf(a, size);
        }
    }
}
