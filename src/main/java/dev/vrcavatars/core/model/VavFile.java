package dev.vrcavatars.core.model;

import dev.vrcavatars.core.model.AvatarModel.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The converted avatar as bytes: disk cache and network format. Files arrive from other players, so the reader trusts nothing:
 * every count is checked against the bytes that are left before anything is allocated, and every index against its target.
 */
public final class VavFile {
    private static final int MAGIC = 0x56415600 | 8;
    /** Limit for decoded data that did not come from this computer. */
    public static final long MAX_DECODED = 96L << 20;

    public static byte[] write(AvatarModel m) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        Out o = new Out(new DataOutputStream(raw));
        o.str(m.name);
        o.f(m.height);
        o.f(m.eye);
        o.d.writeInt(m.nodes.size());
        for (Node n : m.nodes) {
            o.str(n.name);
            o.d.writeInt(n.parent);
            for (float f : new float[]{n.px, n.py, n.pz, n.qx, n.qy, n.qz, n.qw, n.sx, n.sy, n.sz}) o.f(f);
            o.d.writeBoolean(n.active);
        }
        o.ints(m.human);
        for (List<Tex> list : List.of(m.textures, m.icons)) {
        o.d.writeInt(list.size());
        for (Tex t : list) {
            o.str(t.name());
            o.d.writeInt(t.width());
            o.d.writeInt(t.height());
            o.d.writeInt(t.png().length);
            o.d.write(t.png());
        }
        }
        o.d.writeInt(m.materials.size());
        for (Mat a : m.materials) {
            o.str(a.name);
            o.d.writeByte(a.mode.ordinal());
            o.d.writeBoolean(a.adjust);
            o.d.writeInt(a.main);
            o.d.writeInt(a.relief);
            o.f(a.gloss);
            o.f(a.metal);
            o.floats(a.props);
            for (Layer[] g : new Layer[][]{a.matcaps, a.emissions}) for (Layer l : g) {
                o.d.writeByte((l.enabled ? 1 : 0) | (l.invert ? 2 : 0) | (l.baseAsMap ? 4 : 0));
                o.d.writeInt(l.mask);
                o.d.writeInt(l.map);
                for (float f : new float[]{l.replace, l.multiply, l.add, l.r, l.g, l.b}) o.f(f);
            }
        }
        o.d.writeInt(m.parts.size());
        for (Part p : m.parts) {
            o.str(p.name);
            o.d.writeInt(p.node);
            o.d.writeBoolean(p.enabled);
            o.floats(p.position);
            o.d.writeInt(p.normal.length);
            for (float f : p.normal) o.d.writeByte(Math.round(Math.max(-1, Math.min(1, f)) * 127));
            o.floats(p.uv);
            o.d.writeInt(p.triangles.length);
            for (int[] t : p.triangles) o.ints(t);
            o.ints(p.materials);
            o.ints(p.bones);
            o.floats(p.inverseBind);
            o.d.writeInt(p.boneIndex.length);
            for (int i : p.boneIndex) o.d.writeShort(i);
            for (int v = 0; v < p.boneWeight.length; v++) o.d.writeShort(Math.round(p.boneWeight[v] * 65535));
            o.d.writeInt(p.shapes.size());
            for (Shape s : p.shapes) {
                o.str(s.name);
                o.f(s.weight);
                o.ints(s.index);
                o.floats(s.delta);
            }
        }
        o.d.writeInt(m.constraints.size());
        for (Constraint c : m.constraints) {
            o.d.writeInt(c.node);
            o.d.writeByte((c.position ? 1 : 0) | (c.rotation ? 2 : 0));
            o.f(c.weight);
            o.ints(c.sources);
            o.floats(c.weights);
            o.floats(c.offsets);
        }
        o.d.writeInt(m.springs.size());
        for (Spring s : m.springs) {
            o.ints(s.chain);
            for (float f : new float[]{s.pull, s.spring, s.gravity, s.immobile, s.maxAngle}) o.f(f);
        }
        o.d.writeInt(m.clips.size());
        for (Clip c : m.clips) {
            o.str(c.name);
            o.f(c.length);
            o.d.writeBoolean(c.loop);
            o.d.writeInt(c.curves.size());
            for (Curve k : c.curves) {
                o.d.writeByte(k.target().ordinal());
                o.d.writeInt(k.index());
                o.d.writeInt(k.sub());
                o.floats(k.times());
                o.floats(k.values());
            }
        }
        o.d.writeInt(m.controls.size());
        for (Control c : m.controls) {
            o.str(c.id);
            o.str(c.label);
            o.d.writeByte(c.kind.ordinal());
            o.d.writeByte(c.category.ordinal());
            o.f(c.def);
            o.d.writeInt(c.icon);
            o.d.writeInt(c.options.size());
            for (Option p : c.options) {
                o.str(p.label());
                o.f(p.value());
                o.ints(p.clips());
                o.d.writeInt(p.icon());
            }
        }
        o.menu(m.menu);
        o.ints(m.baseClips);
        o.d.writeInt(m.covers.size());
        for (int[] c : m.covers) o.ints(c);
        Mouth q = m.mouth;
        o.d.writeInt(q.part);
        o.ints(q.visemes);
        o.d.writeInt(q.open);
        o.d.writeInt(q.jaw);
        for (float f : new float[]{q.qx, q.qy, q.qz, q.qw}) o.f(f);

        ByteArrayOutputStream file = new ByteArrayOutputStream();
        DataOutputStream h = new DataOutputStream(file);
        h.writeInt(MAGIC);
        h.writeInt(raw.size());
        Deflater def = new Deflater(6);
        try (DeflaterOutputStream z = new DeflaterOutputStream(file, def)) {
            raw.writeTo(z);
        } finally {
            def.end();
        }
        return file.toByteArray();
    }

    public static AvatarModel read(byte[] data, long maxDecoded) throws IOException {
        if (data.length < 8) throw new IOException("Damaged avatar file");
        ByteBuffer h = ByteBuffer.wrap(data);
        if (h.getInt() != MAGIC) throw new IOException("Not an avatar file of this version");
        int size = h.getInt();
        if (size < 0 || size > maxDecoded || size > data.length * 1040L) throw new IOException("Avatar file too large");
        byte[] raw;
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(data, 8, data.length - 8))) {
            raw = in.readNBytes(size);
            if (raw.length != size || in.read() != -1) throw new IOException("Damaged avatar file");
        }
        try {
            return new In(ByteBuffer.wrap(raw)).model();
        } catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("Damaged avatar file", e);
        }
    }

    public static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Out(DataOutputStream d) {
        void f(float v) throws IOException {
            d.writeFloat(v);
        }

        void str(String s) throws IOException {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            if (b.length > 1000) b = new String(b, 0, 990, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8);
            d.writeShort(b.length);
            d.write(b);
        }

        void menu(List<MenuItem> l) throws IOException {
            d.writeInt(l.size());
            for (MenuItem i : l) {
                str(i.label());
                d.writeInt(i.icon());
                str(i.control());
                d.writeBoolean(i.set());
                f(i.value());
                menu(i.items());
            }
        }

        void ints(int[] a) throws IOException {
            d.writeInt(a.length);
            for (int i : a) d.writeInt(i);
        }

        void floats(float[] a) throws IOException {
            d.writeInt(a.length);
            for (float f : a) d.writeFloat(f);
        }
    }

    private static final class In {
        private final ByteBuffer b;

        In(ByteBuffer b) {
            this.b = b;
        }

        static void check(boolean ok) throws IOException {
            if (!ok) throw new IOException("Damaged avatar file");
        }

        /** Reads a count whose elements take at least {@code each} bytes. */
        int count(int each, int max) throws IOException {
            int n = b.getInt();
            check(n >= 0 && n <= max && (long) n * each <= b.remaining());
            return n;
        }

        int index(int size, boolean optional) throws IOException {
            int i = b.getInt();
            check(i < size && i >= (optional ? -1 : 0));
            return i;
        }

        float f() throws IOException {
            float v = b.getFloat();
            check(Float.isFinite(v) && Math.abs(v) < 1e9f);
            return v;
        }

        String str() throws IOException {
            int n = b.getShort() & 0xffff;
            check(n <= 1000 && n <= b.remaining());
            byte[] s = new byte[n];
            b.get(s);
            return new String(s, StandardCharsets.UTF_8);
        }

        int[] ints(int limit, int lowest) throws IOException {
            int[] a = new int[count(4, Integer.MAX_VALUE)];
            for (int i = 0; i < a.length; i++) {
                a[i] = b.getInt();
                check(a[i] >= lowest && a[i] < limit);
            }
            return a;
        }

        float[] floats() throws IOException {
            float[] a = new float[count(4, Integer.MAX_VALUE)];
            for (int i = 0; i < a.length; i++) a[i] = f();
            return a;
        }

        static <E> E pick(E[] all, int i) throws IOException {
            check(i >= 0 && i < all.length);
            return all[i];
        }

        AvatarModel model() throws IOException {
            AvatarModel m = new AvatarModel();
            m.name = str();
            m.height = f();
            m.eye = f();
            check(m.height > 0.01f && m.height < 100 && m.eye > 0.005f && m.eye < 100);
            int nodes = count(47, 20_000);
            for (int i = 0; i < nodes; i++) {
                Node n = new Node();
                n.name = str();
                n.parent = b.getInt();
                check(n.parent < i && n.parent >= -1);
                n.px = f(); n.py = f(); n.pz = f();
                n.qx = f(); n.qy = f(); n.qz = f(); n.qw = f();
                n.sx = f(); n.sy = f(); n.sz = f();
                n.active = b.get() != 0;
                m.nodes.add(n);
            }
            m.human = ints(nodes, -1);
            check(m.human.length == HumanBone.ALL.length && m.human[0] >= 0);
            int textures = 0;
            long pixels = 0;
            for (List<Tex> list : List.of(m.textures, m.icons)) {
            int amount = count(14, 1024);
            if (list == m.textures) textures = amount;
            for (int i = 0; i < amount; i++) {
                String name = str();
                int w = b.getInt(), h = b.getInt();
                check(w > 0 && h > 0 && w <= 2048 && h <= 2048);
                pixels += (long) w * h;
                check(pixels <= 128L << 20);
                byte[] png = new byte[count(1, Integer.MAX_VALUE)];
                b.get(png);
                check(pngSize(png, w, h));
                list.add(new Tex(name, w, h, png));
            }
            }
            int materials = count(100, 1024);
            for (int i = 0; i < materials; i++) {
                Mat a = new Mat();
                a.name = str();
                a.mode = pick(Mode.values(), b.get());
                a.adjust = b.get() != 0;
                a.main = index(textures, true);
                a.relief = index(textures, true);
                a.gloss = f();
                a.metal = f();
                a.props = floats();
                check(a.props.length == MatProp.COUNT);
                for (int g = 0; g < 2; g++) for (Layer l : g == 0 ? a.matcaps : a.emissions) {
                    int f = b.get();
                    l.enabled = (f & 1) != 0;
                    l.invert = (f & 2) != 0;
                    l.baseAsMap = (f & 4) != 0;
                    l.mask = index(textures, true);
                    l.map = index(Math.max(1, textures), true);
                    l.replace = f(); l.multiply = f(); l.add = f();
                    l.r = f(); l.g = f(); l.b = f();
                }
                m.materials.add(a);
            }
            int parts = count(40, 512);
            long vertices = 0;
            for (int i = 0; i < parts; i++) {
                Part p = part(nodes, materials);
                vertices += p.vertexCount();
                check(vertices <= 1_500_000);
                m.parts.add(p);
            }
            int constraints = count(20, 1024);
            for (int i = 0; i < constraints; i++) {
                Constraint c = new Constraint();
                c.node = index(nodes, false);
                int f = b.get();
                c.position = (f & 1) != 0;
                c.rotation = (f & 2) != 0;
                c.weight = f();
                c.sources = ints(nodes, -1);
                c.weights = floats();
                c.offsets = floats();
                check(c.weights.length == c.sources.length && c.offsets.length == c.sources.length * 7);
                m.constraints.add(c);
            }
            int springs = count(24, 2048);
            for (int i = 0; i < springs; i++) {
                Spring s = new Spring();
                s.chain = ints(nodes, 0);
                check(s.chain.length >= 2);
                for (int k = 1; k < s.chain.length; k++) check(m.nodes.get(s.chain[k]).parent == s.chain[k - 1]);
                s.pull = f(); s.spring = f(); s.gravity = f(); s.immobile = f(); s.maxAngle = f();
                m.springs.add(s);
            }
            int clips = count(11, 4096);
            for (int i = 0; i < clips; i++) {
                Clip c = new Clip();
                c.name = str();
                c.length = f();
                check(c.length >= 0);
                c.loop = b.get() != 0;
                int curves = count(17, 20_000);
                for (int k = 0; k < curves; k++) c.curves.add(curve(m));
                m.clips.add(c);
            }
            int controls = count(14, 2048);
            for (int i = 0; i < controls; i++) {
                Control c = new Control();
                c.id = str();
                c.label = str();
                c.kind = pick(Kind.values(), b.get());
                c.category = pick(Category.values(), b.get());
                c.def = f();
                c.icon = index(m.icons.size(), true);
                int options = count(10, 512);
                check(options > 0);
                for (int k = 0; k < options; k++) c.options.add(new Option(str(), f(), ints(clips, 0), index(m.icons.size(), true)));
                m.controls.add(c);
            }
            m.menu = menu(m, 0);
            m.baseClips = ints(clips, 0);
            int covers = count(4, 16);
            for (int i = 0; i < covers; i++) {
                int[] c = ints(parts, 0);
                check(c.length > 0);
                m.covers.add(c);
            }
            Mouth q = m.mouth;
            q.part = index(parts, true);
            int shapes = q.part < 0 ? 0 : m.parts.get(q.part).shapes.size();
            q.visemes = ints(shapes, -1);
            check(q.visemes.length == dev.vrcavatars.core.voice.LipSync.COUNT);
            q.open = index(shapes, true);
            q.jaw = index(nodes, true);
            q.qx = f(); q.qy = f(); q.qz = f(); q.qw = f();
            check(!b.hasRemaining());
            return m;
        }

        private List<MenuItem> menu(AvatarModel m, int depth) throws IOException {
            check(depth < 16);
            int n = count(17, 512);
            List<MenuItem> l = new ArrayList<>();
            for (int i = 0; i < n; i++) l.add(new MenuItem(str(), index(m.icons.size(), true), str(), b.get() != 0, f(), menu(m, depth + 1)));
            return l;
        }

        private Part part(int nodes, int materials) throws IOException {
            Part p = new Part();
            p.name = str();
            p.node = index(nodes, false);
            p.enabled = b.get() != 0;
            p.position = floats();
            check(p.position.length % 3 == 0 && p.position.length > 0);
            int n = p.position.length / 3;
            p.normal = new float[count(1, Integer.MAX_VALUE)];
            check(p.normal.length == n * 3);
            for (int i = 0; i < p.normal.length; i++) p.normal[i] = b.get() / 127f;
            p.uv = floats();
            check(p.uv.length == n * 2);
            p.triangles = new int[count(4, 1024)][];
            for (int i = 0; i < p.triangles.length; i++) {
                p.triangles[i] = ints(n, 0);
                check(p.triangles[i].length % 3 == 0);
            }
            p.materials = ints(materials, -1);
            check(p.materials.length == p.triangles.length);
            p.bones = ints(nodes, 0);
            p.inverseBind = floats();
            check(p.bones.length > 0 && p.inverseBind.length == p.bones.length * 16);
            p.boneIndex = new int[count(4, Integer.MAX_VALUE)];
            check(p.boneIndex.length == n * 4);
            for (int i = 0; i < p.boneIndex.length; i++) {
                p.boneIndex[i] = b.getShort() & 0xffff;
                check(p.boneIndex[i] < p.bones.length);
            }
            p.boneWeight = new float[p.boneIndex.length];
            for (int i = 0; i < p.boneWeight.length; i++) p.boneWeight[i] = (b.getShort() & 0xffff) / 65535f;
            int shapes = count(14, 4096);
            for (int i = 0; i < shapes; i++) {
                Shape s = new Shape();
                s.name = str();
                s.weight = f();
                s.index = ints(n, 0);
                s.delta = floats();
                check(s.delta.length == s.index.length * 3);
                p.shapes.add(s);
            }
            return p;
        }

        private Curve curve(AvatarModel m) throws IOException {
            Target t = pick(Target.values(), b.get());
            int i = b.getInt(), s = b.getInt();
            int limit = switch (t) {
                case ACTIVE, EULER, QUATERNION, POSITION, SCALE -> m.nodes.size();
                case ENABLED, SHAPE, MATERIAL, SLOT -> m.parts.size();
                case CONSTRAINT -> m.constraints.size();
                case MUSCLE -> dev.vrcavatars.core.anim.Muscles.ALL.size();
                case ROOT_Q, HEIGHT -> 1;
            };
            check(i >= 0 && i < limit);
            int subs = switch (t) {
                case EULER, POSITION, SCALE -> 3;
                case QUATERNION, ROOT_Q -> 4;
                case SHAPE -> m.parts.get(i).shapes.size();
                case MATERIAL -> MatProp.COUNT;
                case SLOT -> m.parts.get(i).materials.length;
                case CONSTRAINT -> m.constraints.get(i).sources.length;
                default -> 1;
            };
            check(s >= 0 && s < subs);
            float[] times = floats(), values = floats();
            check(times.length > 0 && times.length == values.length);
            for (int k = 1; k < times.length; k++) check(times[k] >= times[k - 1]);
            if (t == Target.SLOT) for (float v : values) check(v >= 0 && Math.round(v) < m.materials.size());
            return new Curve(t, i, s, times, values);
        }

        /** The header inside the picture must agree, so a small entry cannot hide a huge picture. */
        private static boolean pngSize(byte[] p, int w, int h) {
            if (p.length < 33) return false;
            ByteBuffer q = ByteBuffer.wrap(p);
            return q.getLong() == 0x89504E470D0A1A0AL && q.getInt(12) == 0x49484452 && q.getInt(16) == w && q.getInt(20) == h;
        }
    }

    private VavFile() {
    }
}
