package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.AvatarModel.Layer;
import dev.vrcavatars.core.model.AvatarModel.Mat;
import dev.vrcavatars.core.model.MatProp;

/** Flattens a material and its current values into a base picture and a glow picture. Formulas follow AvatarCam's shader. */
public final class LookBaker {
    /** ARGB picture. */
    public record Picture(int width, int height, int[] argb) {
    }

    public interface Pictures {
        Picture get(int texture);
    }

    /**
     * {@code glow} is null when nothing glows. {@code shine} holds the strength and colour of view-dependent reflections (halved, so that
     * it can go up to 2), or null when the surface is dull.
     */
    public record Result(Picture base, Picture glow, Picture shine, boolean alpha) {
    }

    /** Brightness of a generic chrome picture for a view-space normal; the shader avatar_shine uses the same formula. */
    public static float chrome(float x, float y) {
        float c = y > 0.04f ? 0.34f + 0.38f * Math.min(1, y) : 0.08f + 0.16f * Math.min(1, -y);
        c *= 1 - 0.6f * (float) Math.exp(-Math.abs(y - 0.04f) * 16);
        float l = (float) Math.sqrt(x * x + y * y);
        float h = l > 1e-4f ? (float) Math.pow(Math.max(0, Math.min(1, (-0.6f * x + 0.8f * y))), 12) : 0;
        return Math.max(0, c + h * 0.85f - 0.42f) * 1.3f;
    }

    private static final float[] LINEAR = new float[256];
    private static final byte[] SRGB = new byte[4097];

    static {
        for (int i = 0; i < 256; i++) {
            double c = i / 255.0;
            LINEAR[i] = (float) (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        for (int i = 0; i <= 4096; i++) {
            double c = i / 4096.0;
            SRGB[i] = (byte) Math.round(255 * (c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055));
        }
    }

    public static Result bake(Mat m, float[] override, Pictures pics, int max) {
        float[] p = m.props.clone();
        if (override != null) for (int i = 0; i < p.length; i++) if (!Float.isNaN(override[i])) p[i] = override[i];
        Picture main = m.main >= 0 ? pics.get(m.main) : null;
        int w = main == null ? 1 : main.width, h = main == null ? 1 : main.height;
        Picture relief = m.relief >= 0 ? pics.get(m.relief) : null;
        Picture[] mm = new Picture[4], em = new Picture[4], ek = new Picture[4];
        float[][] mc = new float[4][], me = new float[4][], ec = new float[4][];
        for (int k = 0; k < 4; k++) {
            Layer l = m.matcaps[k];
            int at = MatProp.MATCAP + k * MatProp.MC_STRIDE;
            if (l.enabled) {
                float s = p[at + MatProp.MC_INTENSITY], r = p[at + 3], g = p[at + 4], b = p[at + 5], hue = p[at + MatProp.MC_HUE];
                float es = p[at + MatProp.MC_EMISSION];
                float[] c, e;
                if (l.map >= 0) {
                    c = new float[]{r * l.r * s, g * l.g * s, b * l.b * s};
                    e = c.clone();
                } else {
                    // the matcap picture belongs to the shader and is not in the package: dark chrome for colour, soft tint for glow
                    c = new float[]{r * s * 0.18f, g * s * 0.18f, b * s * 0.18f};
                    float hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
                    e = new float[]{r, g, b};
                    if (hi - lo < 0.05f * hi) {
                        // a neutral layer only gets a tint when it is meant to shine or its hue is being changed
                        boolean turned = hue - Math.floor(hue) > 0.001f && hue - Math.floor(hue) < 0.999f;
                        float tint = turned ? 1 : Math.min(1, Math.max(0, (es - 0.3f) / 0.4f));
                        e[0] = hi * (1 - 0.85f * tint);
                        e[1] = hi * (1 - 0.3f * tint);
                    }
                    for (int i = 0; i < 3; i++) e[i] *= 0.5f * Math.max(s, 0.3f);
                }
                hue(c, hue);
                hue(e, hue);
                mc[k] = c;
                if (es > 0.001f) me[k] = new float[]{e[0] * es, e[1] * es, e[2] * es};
                mm[k] = l.mask >= 0 ? pics.get(l.mask) : null;
            }
            l = m.emissions[k];
            at = MatProp.EMISSION + k * MatProp.EM_STRIDE;
            float es = p[at + MatProp.EM_STRENGTH];
            if (l.enabled && es > 0.02f) {
                ec[k] = new float[]{p[at + 2] * es, p[at + 3] * es, p[at + 4] * es};
                hue(ec[k], p[at + MatProp.EM_HUE]);
                em[k] = l.map >= 0 ? pics.get(l.map) : null;
                ek[k] = l.mask >= 0 ? pics.get(l.mask) : null;
                if (ec[k][0] + ec[k][1] + ec[k][2] < 0.01f) ec[k] = null;
            }
        }
        for (Picture[] a : new Picture[][]{mm, em, ek, {relief}}) for (Picture x : a) if (x != null) {
            w = Math.max(w, x.width);
            h = Math.max(h, x.height);
        }
        while (Math.max(w, h) > max) {
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        int[] base = new int[w * h], glow = new int[w * h], shine = new int[w * h];
        boolean shines = false, alpha = false, polished = false;
        float hueShift = p[MatProp.HUE], sat = Math.max(0, 1 + p[MatProp.SAT]), bright = Math.max(0, 1 + p[MatProp.BRIGHT]);
        float[] c = new float[3], lit = new float[3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int px = main == null ? -1 : at(main, x, y, w, h);
            float a = (px >>> 24) / 255f * p[MatProp.A];
            float tr = LINEAR[px >> 16 & 255], tg = LINEAR[px >> 8 & 255], tb = LINEAR[px & 255];
            c[0] = tr * p[MatProp.R];
            c[1] = tg * p[MatProp.G];
            c[2] = tb * p[MatProp.B];
            if (m.adjust) {
                hue(c, hueShift);
                if (sat != 1) {
                    float l = c[0] * 0.2126f + c[1] * 0.7152f + c[2] * 0.0722f;
                    for (int i = 0; i < 3; i++) c[i] = Math.min(1, Math.max(0, l + (c[i] - l) * sat));
                }
                for (int i = 0; i < 3; i++) c[i] *= bright;
            }
            // surface detail that lighting would otherwise bring out
            float bump = relief == null ? 0 : ((at(relief, x, y, w, h) & 255) - 128) / 128f;
            if (bump != 0) for (int i = 0; i < 3; i++) c[i] *= Math.max(0.2f, 1 + 0.8f * bump);
            lit[0] = c[0];
            lit[1] = c[1];
            lit[2] = c[2];
            float metal = Math.max(0.12f, 1 + 2.2f * bump) * (0.7f + 0.6f * (tr * 0.2126f + tg * 0.7152f + tb * 0.0722f));
            float gr = 0, gg = 0, gb = 0, sr = 0, sg = 0, sb = 0;
            if (m.gloss > 0.3f) {
                float q = m.gloss * m.gloss * (0.12f + 0.88f * m.metal);
                sr = q * (1 + (c[0] - 1) * m.metal);
                sg = q * (1 + (c[1] - 1) * m.metal);
                sb = q * (1 + (c[2] - 1) * m.metal);
            }
            for (int k = 0; k < 4; k++) {
                if (mc[k] != null) {
                    Layer l = m.matcaps[k];
                    float q = mm[k] == null ? 1 : (at(mm[k], x, y, w, h) >> 16 & 255) / 255f;
                    if (l.invert) q = 1 - q;
                    float rep = Math.min(1, l.replace) * q, mul = Math.min(1, l.multiply) * q, add = l.add * q;
                    for (int i = 0; i < 3; i++) {
                        float v = l.map >= 0 ? mc[k][i] : mc[k][i] * metal;
                        c[i] += (v - c[i]) * rep;
                        c[i] *= 1 + (v - 1) * mul;
                        c[i] += v * add;
                        // the same layers once more, as they look where the reflection is brightest
                        // a half-covered mask is cloth with a hint of gloss, not half a metal
                        v *= 1 + (l.map >= 0 ? 1 : 2) * q * q * q;
                        lit[i] += (v - lit[i]) * rep;
                        lit[i] *= 1 + (v - 1) * mul;
                        lit[i] += v * add;
                    }
                    if (me[k] != null && l.mask < 0) q *= Math.min(1, 0.35f * metal);
                    if (me[k] != null) { gr += me[k][0] * q; gg += me[k][1] * q; gb += me[k][2] * q; }
                }
                if (ec[k] != null) {
                    float q = ek[k] == null ? 1 : (at(ek[k], x, y, w, h) >> 16 & 255) / 255f;
                    float r = ec[k][0] * q, g = ec[k][1] * q, b = ec[k][2] * q;
                    if (em[k] != null) {
                        int e = at(em[k], x, y, w, h);
                        r *= LINEAR[e >> 16 & 255]; g *= LINEAR[e >> 8 & 255]; b *= LINEAR[e & 255];
                    }
                    if (m.emissions[k].baseAsMap) { r *= c[0]; g *= c[1]; b *= c[2]; }
                    gr += r; gg += g; gb += b;
                }
            }
            int al = Math.round(Math.min(1, Math.max(0, a)) * 255);
            if (al < 250) alpha = true;
            base[y * w + x] = al << 24 | pack(c[0], c[1], c[2]);
            sr += Math.max(0, lit[0] - c[0]);
            sg += Math.max(0, lit[1] - c[1]);
            sb += Math.max(0, lit[2] - c[2]);
            shine[y * w + x] = 0xff000000 | pack(sr / 2, sg / 2, sb / 2);
            polished |= Math.max(sr, Math.max(sg, sb)) > 0.05f;
            float hi = Math.max(gr, Math.max(gg, gb));
            if (hi > 0.004f) {
                // keep the hue of over-bright glow; its strength goes into alpha
                float s = 1 / hi, v = (float) Math.sqrt(Math.min(1, hi));
                glow[y * w + x] = Math.round(v * 255) << 24 | pack(gr * s, gg * s, gb * s);
                shines |= v > 0.1f;
            }
        }
        return new Result(new Picture(w, h, base), shines ? new Picture(w, h, glow) : null, polished ? new Picture(w, h, shine) : null, alpha);
    }

    private static int at(Picture p, int x, int y, int w, int h) {
        return p.argb[(p.height == h ? y : y * p.height / h) * p.width + (p.width == w ? x : x * p.width / w)];
    }

    private static int pack(float r, float g, float b) {
        return (srgb(r) & 255) << 16 | (srgb(g) & 255) << 8 | (srgb(b) & 255);
    }

    private static byte srgb(float v) {
        return SRGB[v >= 1 ? 4096 : v <= 0 ? 0 : (int) (v * 4096 + 0.5f)];
    }

    /** Rotates the hue of a colour, keeping saturation and value. */
    static void hue(float[] c, float shift) {
        shift -= Math.floor(shift);
        if (shift < 1e-4f || shift > 0.9999f) return;
        float hi = Math.max(c[0], Math.max(c[1], c[2])), lo = Math.min(c[0], Math.min(c[1], c[2])), d = hi - lo;
        if (d < 1e-6f) return;
        float h = hi == c[0] ? (c[1] - c[2]) / d : hi == c[1] ? 2 + (c[2] - c[0]) / d : 4 + (c[0] - c[1]) / d;
        h = h / 6 + shift + 1;
        h = (h - (float) Math.floor(h)) * 6;
        int i = (int) h;
        float f = h - i, down = hi - d * f, up = lo + d * f;
        switch (i % 6) {
            case 0 -> { c[0] = hi; c[1] = up; c[2] = lo; }
            case 1 -> { c[0] = down; c[1] = hi; c[2] = lo; }
            case 2 -> { c[0] = lo; c[1] = hi; c[2] = up; }
            case 3 -> { c[0] = lo; c[1] = down; c[2] = hi; }
            case 4 -> { c[0] = up; c[1] = lo; c[2] = hi; }
            default -> { c[0] = hi; c[1] = lo; c[2] = down; }
        }
    }

    private LookBaker() {
    }
}
