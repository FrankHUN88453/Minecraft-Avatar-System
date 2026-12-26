package dev.vrcavatars.core;

import dev.vrcavatars.core.anim.*;
import dev.vrcavatars.core.model.AvatarModel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

/** Tiny software renderer so conversions can be looked at without the game. */
final class Preview {
    static final Map<AvatarModel, Map<Integer, LookBaker.Picture>> CACHE = new WeakHashMap<>();

    static LookBaker.Picture tex(AvatarModel m, int i) {
        return CACHE.computeIfAbsent(m, k -> new HashMap<>()).computeIfAbsent(i, k -> {
            try {
                BufferedImage b = ImageIO.read(new ByteArrayInputStream(m.textures.get(k).png()));
                int w = b.getWidth(), h = b.getHeight();
                int[] p = new int[w * h];
                if (b.getRaster().getNumBands() == 1) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) p[y * w + x] = 0xff000000 | b.getRaster().getSample(x, y, 0) * 0x010101;
                else b.getRGB(0, 0, w, h, p, 0, w);
                return new LookBaker.Picture(w, h, p);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        });
    }

    static BufferedImage render(AvatarModel m, Map<String, Float> values, HumanPose pose, float time, AvatarModel.Clip action, float yaw, int W, int H) {
        Look look = Look.of(m, values);
        Rig rig = new Rig(m);
        rig.pose(pose, look, time, action, time);
        BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        float[] zb = new float[W * H];
        Arrays.fill(zb, -1e9f);
        for (int i = 0; i < W * H; i++) im.setRGB(i % W, i / W, 0x59626e);
        float s = H / 2.3f, cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        for (int pi = 0; pi < m.parts.size(); pi++) {
            if (!look.visible(m, pi)) continue;
            AvatarModel.Part p = m.parts.get(pi);
            float[] v = new float[p.position.length], n = new float[v.length];
            rig.skin(p, Rig.morph(p, look.shapes[pi]), v, n);
            for (int sl = 0; sl < p.triangles.length; sl++) {
                int mi = look.slots[pi][sl];
                if (mi < 0) continue;
                LookBaker.Result r = LookBaker.bake(m.materials.get(mi), look.props[pi], t -> tex(m, t), 512);
                int[] t = p.triangles[sl];
                for (int i = 0; i < t.length; i += 3) tri(im, zb, W, H, s, cy, sy, v, n, p.uv, t[i], t[i + 1], t[i + 2], r, m.materials.get(mi).mode);
            }
        }
        return im;
    }

    private static void tri(BufferedImage im, float[] zb, int W, int H, float s, float cy, float sy, float[] v, float[] n, float[] uv, int a, int b, int c, LookBaker.Result r, AvatarModel.Mode mode) {
        float[] X = new float[3], Y = new float[3], Z = new float[3];
        int[] id = {a, b, c};
        for (int k = 0; k < 3; k++) {
            float x = v[id[k] * 3], z = v[id[k] * 3 + 2];
            X[k] = W / 2f + (x * cy + z * sy) * s;
            Y[k] = H * 0.93f - v[id[k] * 3 + 1] * s;
            Z[k] = -x * sy + z * cy;
        }
        float ar = (X[1] - X[0]) * (Y[2] - Y[0]) - (X[2] - X[0]) * (Y[1] - Y[0]);
        if (Math.abs(ar) < 1e-6f || Float.isNaN(ar)) return;
        int x0 = (int) Math.max(0, Math.min(X[0], Math.min(X[1], X[2]))), x1 = (int) Math.min(W - 1, Math.max(X[0], Math.max(X[1], X[2])) + 1);
        int y0 = (int) Math.max(0, Math.min(Y[0], Math.min(Y[1], Y[2]))), y1 = (int) Math.min(H - 1, Math.max(Y[0], Math.max(Y[1], Y[2])) + 1);
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            float w1 = ((x - X[0]) * (Y[2] - Y[0]) - (X[2] - X[0]) * (y - Y[0])) / ar, w2 = ((X[1] - X[0]) * (y - Y[0]) - (x - X[0]) * (Y[1] - Y[0])) / ar, w0 = 1 - w1 - w2;
            if (w0 < 0 || w1 < 0 || w2 < 0) continue;
            float z = w0 * Z[0] + w1 * Z[1] + w2 * Z[2];
            if (z <= zb[y * W + x]) continue;
            float u = w0 * uv[a * 2] + w1 * uv[b * 2] + w2 * uv[c * 2], q = w0 * uv[a * 2 + 1] + w1 * uv[b * 2 + 1] + w2 * uv[c * 2 + 1];
            int px = at(r.base(), u, q);
            if (mode != AvatarModel.Mode.OPAQUE && (px >>> 24) < 100) continue;
            float nx = w0 * n[a * 3] + w1 * n[b * 3] + w2 * n[c * 3], ny = w0 * n[a * 3 + 1] + w1 * n[b * 3 + 1] + w2 * n[c * 3 + 1], nz = w0 * n[a * 3 + 2] + w1 * n[b * 3 + 2] + w2 * n[c * 3 + 2];
            float l = 0.55f + 0.45f * Math.max(0, 0.3f * (nx * cy + nz * sy) + 0.5f * ny + 0.8f * (-nx * sy + nz * cy));
            float R = (px >> 16 & 255) * l, G = (px >> 8 & 255) * l, B = (px & 255) * l;
            if (r.shine() != null) {
                int q2 = at(r.shine(), u, q);
                float ch = LookBaker.chrome(nx * cy + nz * sy, ny) * 2;
                for (int k = 0; k < 3; k++) {
                    float v0 = (q2 >> (16 - 8 * k) & 255) / 255f, add = v0 * v0 * ch * 255;
                    if (k == 0) R += add; else if (k == 1) G += add; else B += add;
                }
            }
            if (r.glow() != null) {
                int g = at(r.glow(), u, q);
                float ga = (g >>> 24) / 255f;
                R += (g >> 16 & 255) * ga; G += (g >> 8 & 255) * ga; B += (g & 255) * ga;
            }
            zb[y * W + x] = z;
            im.setRGB(x, y, (int) Math.min(255, R) << 16 | (int) Math.min(255, G) << 8 | (int) Math.min(255, B));
        }
    }

    private static int at(LookBaker.Picture p, float u, float v) {
        int x = Math.floorMod((int) Math.floor(u * p.width()), p.width()), y = Math.floorMod((int) Math.floor(v * p.height()), p.height());
        return p.argb()[y * p.width() + x];
    }

    static BufferedImage row(List<BufferedImage> l) {
        int w = l.stream().mapToInt(BufferedImage::getWidth).sum(), h = l.get(0).getHeight(), x = 0;
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (BufferedImage b : l) { o.getGraphics().drawImage(b, x, 0, null); x += b.getWidth(); }
        return o;
    }
}
