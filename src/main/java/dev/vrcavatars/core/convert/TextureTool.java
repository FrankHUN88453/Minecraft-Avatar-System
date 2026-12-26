package dev.vrcavatars.core.convert;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/** Decodes, shrinks and re-encodes package textures. */
final class TextureTool {
    static BufferedImage decode(byte[] data, String ext) throws IOException {
        if (ext.equals("tga")) return tga(data);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) return null;
            ImageReader r = it.next();
            try {
                r.setInput(in, true, true);
                long w = r.getWidth(0), h = r.getHeight(0);
                if (w > 16384 || h > 16384) return null;
                ImageReadParam p = r.getDefaultReadParam();
                if (Math.max(w, h) > 4096) p.setSourceSubsampling(2, 2, 0, 0);
                return r.read(0, p);
            } catch (RuntimeException e) {
                throw new IOException("Unreadable picture", e);
            } finally {
                r.dispose();
            }
        }
    }

    private static BufferedImage tga(byte[] d) throws IOException {
        if (d.length < 18) return null;
        int type = d[2] & 255, w = (d[12] & 255) | (d[13] & 255) << 8, h = (d[14] & 255) | (d[15] & 255) << 8, bpp = (d[16] & 255) / 8;
        boolean rle = type == 10 || type == 11, top = (d[17] & 0x20) != 0;
        if ((type != 2 && type != 3 && !rle) || (bpp != 1 && bpp != 3 && bpp != 4) || w == 0 || h == 0 || w > 8192 || h > 8192) return null;
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int at = 18 + (d[0] & 255), n = 0, run = 0, px = 0;
        boolean packed = false;
        try {
            while (n < w * h) {
                if (rle && run == 0) {
                    int c = d[at++] & 255;
                    packed = c >= 128;
                    run = (c & 127) + 1;
                    if (packed) { px = pixel(d, at, bpp); at += bpp; }
                }
                if (!rle || !packed) { px = pixel(d, at, bpp); at += bpp; }
                if (rle) run--;
                int y = n / w;
                im.setRGB(n % w, top ? y : h - 1 - y, px);
                n++;
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            throw new IOException("Truncated TGA", e);
        }
        return im;
    }

    private static int pixel(byte[] d, int at, int bpp) {
        int b = d[at] & 255;
        if (bpp == 1) return 0xff000000 | b * 0x010101;
        return (bpp == 4 ? (d[at + 3] & 255) << 24 : 0xff000000) | (d[at + 2] & 255) << 16 | (d[at + 1] & 255) << 8 | b;
    }

    /** Box filter to at most {@code max} pixels per side. Colour is weighted by alpha so transparent borders do not bleed. */
    static int[] shrink(BufferedImage im, int max, int[] size) {
        int w = im.getWidth(), h = im.getHeight();
        int nw = w, nh = h;
        while (Math.max(nw, nh) > max) {
            nw = Math.max(1, nw / 2);
            nh = Math.max(1, nh / 2);
        }
        size[0] = nw;
        size[1] = nh;
        int[] out = new int[nw * nh];
        int[] rows = null;
        for (int y = 0; y < nh; y++) {
            int y0 = (int) ((long) y * h / nh), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / nh));
            rows = im.getRGB(0, y0, w, y1 - y0, rows != null && rows.length >= w * (y1 - y0) ? rows : null, 0, w);
            for (int x = 0; x < nw; x++) {
                int x0 = (int) ((long) x * w / nw), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / nw));
                long a = 0, r = 0, g = 0, b = 0, r2 = 0, g2 = 0, b2 = 0;
                int n = 0;
                for (int j = 0; j < y1 - y0; j++) for (int i = x0; i < x1; i++) {
                    int p = rows[j * w + i], pa = p >>> 24, pr = p >> 16 & 255, pg = p >> 8 & 255, pb = p & 255;
                    a += pa;
                    r += pr * pa; g += pg * pa; b += pb * pa;
                    r2 += pr; g2 += pg; b2 += pb;
                    n++;
                }
                if (a > 0) { r /= a; g /= a; b /= a; } else { r = r2 / n; g = g2 / n; b = b2 / n; }
                out[y * nw + x] = (int) (a / n) << 24 | (int) r << 16 | (int) g << 8 | (int) b;
            }
        }
        return out;
    }

    /** Turns a tangent-space normal map into light and dark as if lit from above. */
    static void relief(int[] px) {
        for (int i = 0; i < px.length; i++) {
            float x = (px[i] >> 16 & 255) / 127.5f - 1, y = (px[i] >> 8 & 255) / 127.5f - 1;
            int v = Math.round(Math.min(1, Math.max(0, 0.5f + 0.5f * (0.75f * y - 0.45f * x))) * 255);
            px[i] = 0xff000000 | v * 0x010101;
        }
    }

    static byte[] png(int[] argb, int w, int h, boolean gray) throws IOException {
        boolean alpha = false;
        if (!gray) for (int p : argb) if (p >>> 24 != 255) { alpha = true; break; }
        BufferedImage o = new BufferedImage(w, h, gray ? BufferedImage.TYPE_BYTE_GRAY : alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        if (gray) {
            byte[] row = new byte[w * h];
            for (int i = 0; i < row.length; i++) row[i] = (byte) (argb[i] >> 16);
            o.getRaster().setDataElements(0, 0, w, h, row);
        } else o.setRGB(0, 0, w, h, argb, 0, w);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(o, "png", b);
        return b.toByteArray();
    }

    private TextureTool() {
    }
}
