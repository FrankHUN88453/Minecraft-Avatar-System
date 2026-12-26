package dev.vrcavatars.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.anim.HumanPose;
import dev.vrcavatars.core.anim.Look;
import dev.vrcavatars.core.anim.LookBaker;
import dev.vrcavatars.core.anim.Rig;
import dev.vrcavatars.core.anim.SpringSim;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.HumanBone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** One avatar being shown: skeleton state, vertices and textures. Used from the render thread only. */
public final class AvatarInstance {
    private static final Pattern BLINK = Pattern.compile("^(vrc\\.)?blink([ _.-]?(l|r|left|right|both))?$|^eye ?blink ?(left|right)?$|^eyes?[ _]?closed?[ _]?(l|r|left|right)?$|^まばたき$", Pattern.CASE_INSENSITIVE);

    public final AvatarModel model;
    public final Rig rig;
    public final SpringSim springs;
    private Look look;
    private Map<String, Float> values = Map.of();
    private final Shared shared;

    private final int parts;
    private final int[] firstVertex;
    private final int[][] firstIndex;
    private final float[][] base, pos, nrm;
    private final float[][] baseWeights;
    private final int[] blinkShape;
    private AvatarMesh mesh;
    private int light = -1, overlay = -1;
    /** First index and count of the triangles belonging to the left arm, to the right arm, and to everything but the head. */
    private int[][][] armRange;

    private final Slot[][] slots;

    private static final class Slot {
        long wanted, shown = -1;
        AvatarTexture baseTex, glowTex, shineTex;
        boolean busy;
        AvatarModel.Mode mode = AvatarModel.Mode.OPAQUE;
    }

    /** Decoded source pictures, shared by everyone wearing the same avatar and released when nobody does. */
    static final class Shared {
        /** Soft: a decoded avatar takes well over a hundred megabytes, which Java may take back when it needs them. */
        private final Map<Integer, java.lang.ref.SoftReference<LookBaker.Picture>> pictures = new ConcurrentHashMap<>();
        private final AvatarModel model;

        Shared(AvatarModel m) {
            model = m;
        }

        LookBaker.Picture get(int i) {
            var known = pictures.get(i);
            LookBaker.Picture p = known == null ? null : known.get();
            if (p == null) {
                p = decode(model.textures.get(i));
                pictures.put(i, new java.lang.ref.SoftReference<>(p));
            }
            return p;
        }

        private static LookBaker.Picture decode(AvatarModel.Tex t) {
            try {
                BufferedImage b = ImageIO.read(new ByteArrayInputStream(t.png()));
                if (b == null || b.getWidth() != t.width() || b.getHeight() != t.height()) throw new IOException("bad picture");
                int w = b.getWidth(), h = b.getHeight();
                int[] p = new int[w * h];
                if (b.getRaster().getNumBands() == 1) {
                    int[] g = b.getRaster().getSamples(0, 0, w, h, 0, (int[]) null);
                    for (int n = 0; n < g.length; n++) p[n] = 0xff000000 | g[n] * 0x010101;
                } else b.getRGB(0, 0, w, h, p, 0, w);
                return new LookBaker.Picture(w, h, p);
            } catch (IOException | RuntimeException e) {
                return new LookBaker.Picture(1, 1, new int[]{-1});
            }
        }
    }

    /** Own threads, so that preparing textures never starves the loading of the world. */
    private static final java.util.concurrent.ExecutorService BAKERS = java.util.concurrent.Executors.newFixedThreadPool(Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 4)), r -> {
        Thread t = new Thread(r, "avatar-textures");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static net.minecraft.client.renderer.ShaderInstance shine;

    public static void shaders(net.minecraftforge.client.event.RegisterShadersEvent e) {
        try {
            e.registerShader(new net.minecraft.client.renderer.ShaderInstance(e.getResourceProvider(), new net.minecraft.resources.ResourceLocation(VrcAvatars.ID, "avatar_shine"),
                    com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY), s -> shine = s);
        } catch (IOException x) {
            throw new UncheckedIOException(x);
        }
    }

    private static final Map<AvatarModel, Shared> SHARED = new java.util.WeakHashMap<>();

    public AvatarInstance(AvatarModel m) {
        model = m;
        shared = SHARED.computeIfAbsent(m, Shared::new);
        rig = new Rig(m);
        springs = new SpringSim(rig);
        parts = m.parts.size();
        base = new float[parts][];
        pos = new float[parts][];
        nrm = new float[parts][];
        baseWeights = new float[parts][];
        blinkShape = new int[parts];
        firstVertex = new int[parts];
        firstIndex = new int[parts][];
        slots = new Slot[parts][];
        int v = 0;
        for (int i = 0; i < parts; i++) {
            AvatarModel.Part p = m.parts.get(i);
            firstVertex[i] = v;
            v += p.vertexCount();
            slots[i] = new Slot[p.materials.length];
            Arrays.setAll(slots[i], k -> new Slot());
            blinkShape[i] = -1;
            for (int s = 0; s < p.shapes.size() && blinkShape[i] < 0; s++) if (BLINK.matcher(p.shapes.get(s).name).find()) blinkShape[i] = s;
        }
        look = Look.of(m, values);
    }

    private final float[] mouth = new float[dev.vrcavatars.core.voice.LipSync.COUNT];
    private float mouthOpen;

    /** Moves the mouth towards the given shapes; null closes it. Call before the skeleton is posed. */
    public void speak(float[] to, float dt) {
        float open = 0;
        for (int s = 0; s < mouth.length; s++) {
            float want = to == null ? 0 : to[s];
            // opens quickly, closes a little slower
            mouth[s] += (want - mouth[s]) * Math.min(1, dt * (want > mouth[s] ? 28 : 16));
            if (mouth[s] < 0.01f && want == 0) mouth[s] = 0;
            open += mouth[s];
        }
        mouthOpen = Math.min(1, open);
        rig.jaw = model.mouth.part < 0 ? mouthOpen : 0;
    }

    public float mouthOpen() {
        return mouthOpen;
    }

    public Look look() {
        return look;
    }

    public void setValues(Map<String, Float> v) {
        if (v.equals(values)) return;
        values = Map.copyOf(v);
        look = Look.of(model, values);
    }

    private void build() {
        List<int[]> all = new ArrayList<>();
        int total = 0, vertices = 0;
        for (int i = 0; i < parts; i++) {
            AvatarModel.Part p = model.parts.get(i);
            firstIndex[i] = new int[p.triangles.length];
            for (int s = 0; s < p.triangles.length; s++) {
                int[] t = p.triangles[s].clone();
                for (int k = 0; k < t.length; k++) t[k] += firstVertex[i];
                firstIndex[i][s] = total;
                total += t.length;
                all.add(t);
            }
            vertices += p.vertexCount();
        }
        // the arms again, on their own, for the first person view
        boolean[][] arm = {below(HumanBone.LEFT_UPPER_ARM), below(HumanBone.RIGHT_UPPER_ARM), below(HumanBone.HEAD)};
        armRange = new int[3][parts][];
        for (int side = 0; side < 3; side++) for (int i = 0; i < parts; i++) {
            AvatarModel.Part p = model.parts.get(i);
            armRange[side][i] = new int[p.triangles.length * 2];
            for (int s = 0; s < p.triangles.length; s++) {
                int[] t = p.triangles[s], o = new int[t.length];
                int n = 0;
                for (int k = 0; k < t.length; k += 3) if (side == 2 ? !(on(p, t[k], arm[side]) || on(p, t[k + 1], arm[side]) || on(p, t[k + 2], arm[side])) : on(p, t[k], arm[side]) && on(p, t[k + 1], arm[side]) && on(p, t[k + 2], arm[side]))
                    for (int q = 0; q < 3; q++) o[n++] = t[k + q] + firstVertex[i];
                armRange[side][i][s * 2] = total;
                armRange[side][i][s * 2 + 1] = n;
                total += n;
                all.add(Arrays.copyOf(o, n));
            }
        }
        int[] idx = new int[total];
        int at = 0;
        for (int[] a : all) {
            System.arraycopy(a, 0, idx, at, a.length);
            at += a.length;
        }
        mesh = new AvatarMesh(vertices, idx);
        ByteBuffer d = mesh.data;
        for (int i = 0; i < parts; i++) {
            AvatarModel.Part p = model.parts.get(i);
            for (int k = 0; k < p.vertexCount(); k++) {
                int o = (firstVertex[i] + k) * AvatarMesh.STRIDE;
                d.putInt(o + 12, -1);
                d.putFloat(o + 16, p.uv[k * 2]);
                d.putFloat(o + 20, p.uv[k * 2 + 1]);
                d.putInt(o + 24, OverlayTexture.NO_OVERLAY);
                d.putInt(o + 28, 0);
                d.putInt(o + 32, 0);
            }
        }
    }

    private boolean[] below(HumanBone b) {
        boolean[] r = new boolean[model.nodes.size()];
        int top = model.human[b.ordinal()];
        if (top >= 0) for (int i = top; i < r.length; i++) r[i] = i == top || (model.nodes.get(i).parent >= 0 && r[model.nodes.get(i).parent]);
        return r;
    }

    private Look measured;
    private float thick;

    /** Distance from a limb's bone within which nearly everything visible lies. */
    float thickness(HumanBone from, HumanBone to) {
        if (measured == look) return thick;
        measured = look;
        int a = model.human[from.ordinal()], b = model.human[to.ordinal()];
        if (a < 0 || b < 0) return thick = 0.05f;
        boolean[] limb = below(from), end = below(to);
        Rig still = new Rig(model);
        still.pose(new HumanPose(), look, 0, null, 0);
        Vector3f s = still.global[a].getTranslation(new Vector3f()), d = still.global[b].getTranslation(new Vector3f()).sub(s);
        float length = d.length();
        d.div(length);
        List<Float> far = new ArrayList<>();
        for (int i = 0; i < parts; i++) if (look.visible(model, i)) {
            AvatarModel.Part p = model.parts.get(i);
            float[] v = Rig.morph(p, look.shapes[i]), n = new float[v.length], out = new float[v.length];
            still.skin(p, v, out, n);
            for (int k = 0; k < p.vertexCount(); k++) if (on(p, k, limb) && !on(p, k, end)) {
                Vector3f q = new Vector3f(out[k * 3], out[k * 3 + 1], out[k * 3 + 2]).sub(s);
                float along = q.dot(d);
                if (along > 0 && along < length) far.add(q.sub(new Vector3f(d).mul(along)).length());
            }
        }
        far.sort(null);
        // loose tips of fur may stick through
        return thick = far.isEmpty() ? 0.05f : far.get((int) (far.size() * 0.93f));
    }

    private static boolean on(AvatarModel.Part p, int v, boolean[] nodes) {
        float w = 0;
        for (int k = v * 4; k < v * 4 + 4; k++) if (nodes[p.bones[p.boneIndex[k]]]) w += p.boneWeight[k];
        return w > 0.5f;
    }

    /** Computes and uploads this frame's vertices. The rig must already be posed. */
    public void update(float blink, int packedLight, int packedOverlay) {
        update(blink, packedLight, packedOverlay, UP);
    }

    private static final Vector3f UP = new Vector3f(0, 1, 0);

    /**
     * {@code up} is the sky's direction in avatar space. Minecraft lights entities almost evenly; surfaces facing down are toned down a
     * little here, the way they would be outdoors.
     */
    public void update(float blink, int packedLight, int packedOverlay, Vector3f up) {
        if (mesh == null) build();
        boolean relight = packedLight != light || packedOverlay != overlay;
        light = packedLight;
        overlay = packedOverlay;
        ByteBuffer d = mesh.data;
        IntStream.range(0, parts).parallel().forEach(i -> {
            AvatarModel.Part p = model.parts.get(i);
            if (relight) for (int k = 0, o = firstVertex[i] * AvatarMesh.STRIDE + 24; k < p.vertexCount(); k++, o += AvatarMesh.STRIDE) {
                d.putInt(o, packedOverlay);
                d.putInt(o + 4, packedLight);
            }
            if (!look.visible(model, i)) return;
            float[] w = look.shapes[i];
            if (i == model.mouth.part && mouthOpen > 0) {
                w = w.clone();
                if (model.mouth.speaks()) {
                    for (int s = 0; s < mouth.length; s++) if (model.mouth.visemes[s] >= 0) w[model.mouth.visemes[s]] = Math.max(w[model.mouth.visemes[s]], mouth[s]);
                } else if (model.mouth.open >= 0) w[model.mouth.open] = Math.max(w[model.mouth.open], mouthOpen);
            }
            if (blinkShape[i] >= 0 && blink > w[blinkShape[i]]) {
                w = w.clone();
                w[blinkShape[i]] = blink;
            }
            if (base[i] == null || !Arrays.equals(w, baseWeights[i])) {
                base[i] = Rig.morph(p, w);
                baseWeights[i] = w.clone();
                if (pos[i] == null) {
                    pos[i] = new float[base[i].length];
                    nrm[i] = new float[base[i].length];
                }
            }
            rig.skin(p, base[i], pos[i], nrm[i]);
            float[] a = pos[i], n = nrm[i];
            float ux = up.x, uy = up.y, uz = up.z;
            for (int k = 0, o = firstVertex[i] * AvatarMesh.STRIDE; k < a.length; k += 3, o += AvatarMesh.STRIDE) {
                d.putFloat(o, a[k]);
                d.putFloat(o + 4, a[k + 1]);
                d.putFloat(o + 8, a[k + 2]);
                float h = (n[k] * ux + n[k + 1] * uy + n[k + 2] * uz) * 0.5f + 0.5f;
                int c = (int) (255 * (0.6f + 0.34f * h * h * (3 - 2 * h)));
                // the shadow side is slightly cooler
                d.putInt(o + 12, 0xff000000 | Math.min(255, c + 5) << 16 | c << 8 | c);
                d.putInt(o + 32, ((int) (n[k] * 127) & 255) | ((int) (n[k + 1] * 127) & 255) << 8 | ((int) (n[k + 2] * 127) & 255) << 16);
            }
        });
        mesh.upload();
        bake();
    }

    /** Requests new textures where the look changed; the old ones stay visible until the new ones are ready. */
    private void bake() {
        for (int i = 0; i < parts; i++) for (int s = 0; s < slots[i].length; s++) {
            int m = look.slots[i][s];
            if (m < 0 || !look.visible(model, i)) continue;
            Slot t = slots[i][s];
            t.wanted = m * 1_000_003L + (look.props[i] == null ? 0 : Arrays.hashCode(look.props[i]));
            if (t.wanted == t.shown || t.busy) continue;
            t.busy = true;
            long key = t.wanted;
            AvatarModel.Mat mat = model.materials.get(m);
            float[] props = look.props[i] == null ? null : look.props[i].clone();
            CompletableFuture.supplyAsync(() -> LookBaker.bake(mat, props, shared::get, 1024), BAKERS).whenCompleteAsync((r, e) -> {
                t.busy = false;
                if (closed) return;
                t.shown = key;
                if (e != null) {
                    VrcAvatars.LOG.warn("Could not prepare material {}", mat.name, e);
                    return;
                }
                if (t.baseTex != null) t.baseTex.close();
                if (t.glowTex != null) t.glowTex.close();
                if (t.shineTex != null) t.shineTex.close();
                t.baseTex = new AvatarTexture(r.base());
                t.glowTex = r.glow() == null ? null : new AvatarTexture(premultiply(r.glow()));
                t.shineTex = r.shine() == null ? null : new AvatarTexture(r.shine());
                t.mode = mat.mode;
            }, Minecraft.getInstance());
        }
    }

    private static LookBaker.Picture premultiply(LookBaker.Picture p) {
        int[] c = new int[p.argb().length];
        for (int i = 0; i < c.length; i++) {
            int v = p.argb()[i], a = v >>> 24;
            c[i] = 0xff000000 | (v >> 16 & 255) * a / 255 << 16 | (v >> 8 & 255) * a / 255 << 8 | (v & 255) * a / 255;
        }
        return new LookBaker.Picture(p.width(), p.height(), c);
    }

    /** Starts preparing the textures without drawing anything. */
    public void prepare() {
        bake();
    }

    /** Whether every visible texture has arrived. */
    public boolean ready() {
        for (int i = 0; i < parts; i++) if (look.visible(model, i)) for (int s = 0; s < slots[i].length; s++) if (look.slots[i][s] >= 0 && slots[i][s].shown == -1) return false;
        return true;
    }

    /** Draws everything ({@code arm} &lt; 0), only the left (0) or right (1) arm, or all but the head (2). {@code pose} takes avatar space to view space. */
    public void draw(Matrix4f pose, int arm) {
        if (mesh == null) return;
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose);
        // vanilla lights are given in view space, our normals are in avatar space
        Vector3f[] lights = RenderSystem.shaderLightDirections.clone();
        org.joml.Matrix3f inv = new org.joml.Matrix3f(pose).invert();
        RenderSystem.setShaderLights(inv.transform(new Vector3f(lights[0])).normalize(), inv.transform(new Vector3f(lights[1])).normalize());
        int[] textures = new int[3];
        for (int i = 0; i < 3; i++) textures[i] = RenderSystem.getShaderTexture(i);
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        mc.gameRenderer.overlayTexture().setupOverlayColor();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        mesh.bind();
        try {
            RenderSystem.disableBlend();
            pass(view, arm, false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            pass(view, arm, true);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
            RenderSystem.depthMask(false);
            RenderSystem.depthFunc(515);
            if (shine != null) for (int i = 0; i < parts; i++) if (look.visible(model, i)) for (int s = 0; s < slots[i].length; s++) {
                if (look.slots[i][s] < 0 || slots[i][s].shineTex == null) continue;
                RenderSystem.setShaderTexture(0, slots[i][s].shineTex.id);
                range(shine, view, arm, i, s);
            }
            for (int i = 0; i < parts; i++) if (look.visible(model, i)) for (int s = 0; s < slots[i].length; s++) {
                if (look.slots[i][s] < 0 || slots[i][s].glowTex == null) continue;
                RenderSystem.setShaderTexture(0, slots[i][s].glowTex.id);
                range(GameRenderer.getRendertypeEyesShader(), view, arm, i, s);
            }
        } finally {
            AvatarMesh.unbind();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            mc.gameRenderer.overlayTexture().teardownOverlayColor();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
            for (int i = 0; i < 3; i++) RenderSystem.setShaderTexture(i, textures[i]);
            RenderSystem.setShaderLights(lights[0], lights[1]);
        }
    }

    private void pass(Matrix4f view, int arm, boolean transparent) {
        for (int i = 0; i < parts; i++) if (look.visible(model, i)) for (int s = 0; s < slots[i].length; s++) {
            Slot t = slots[i][s];
            if (look.slots[i][s] < 0 || t.baseTex == null || (t.mode == AvatarModel.Mode.TRANSPARENT) != transparent) continue;
            RenderSystem.setShaderTexture(0, t.baseTex.id);
            range(transparent ? GameRenderer.getRendertypeEntityTranslucentShader() : t.mode == AvatarModel.Mode.CUTOUT ? GameRenderer.getRendertypeEntityCutoutNoCullShader()
                    : GameRenderer.getRendertypeEntitySolidShader(), view, arm, i, s);
        }
    }

    private void range(net.minecraft.client.renderer.ShaderInstance shader, Matrix4f view, int arm, int part, int slot) {
        if (arm < 0) AvatarMesh.draw(shader, view, firstIndex[part][slot], model.parts.get(part).triangles[slot].length);
        else AvatarMesh.draw(shader, view, armRange[arm][part][slot * 2], armRange[arm][part][slot * 2 + 1]);
    }

    private boolean closed;

    public void close() {
        if (closed) return;
        closed = true;
        RenderSystem.recordRenderCall(() -> {
            if (mesh != null) mesh.close();
            for (Slot[] a : slots) for (Slot s : a) {
                if (s.baseTex != null) s.baseTex.close();
                if (s.glowTex != null) s.glowTex.close();
                if (s.shineTex != null) s.shineTex.close();
            }
        });
    }
}
