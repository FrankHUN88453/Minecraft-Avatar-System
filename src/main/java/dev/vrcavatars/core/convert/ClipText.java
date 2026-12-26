package dev.vrcavatars.core.convert;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Line-based reader for .anim files; they can be tens of megabytes, too much for the generic parser. */
final class ClipText {
    static final class Raw {
        String section = "", attribute = "", path = "";
        int classId;
        float[] times = new float[8];
        /** One value per time, or four for vectors and quaternions. */
        float[] values = new float[32];
        String[] refs;
        int n;
        boolean vector;
    }

    String name = "";
    float length;
    boolean loop;
    final List<Raw> curves = new ArrayList<>();

    static ClipText parse(byte[] data) throws IOException {
        ClipText c = new ClipText();
        if (data == null || data.length < 5 || data[0] != '%') return c;
        BufferedReader r = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8));
        String section = "";
        Raw cur = null;
        boolean editor = false, inPath = false;
        for (String line; (line = r.readLine()) != null; ) {
            if (line.startsWith("  m_") ) {
                inPath = false;
                int k = line.indexOf(':');
                String key = line.substring(2, Math.max(k, 2)), v = k < 0 ? "" : line.substring(k + 1).trim();
                if (key.equals("m_Name")) c.name = v;
                section = key.endsWith("Curves") && v.isEmpty() ? key : "";
                editor |= key.equals("m_EditorCurves");
                if (editor || key.startsWith("m_Compressed")) section = "";
                cur = null;
                continue;
            }
            String t = line.trim();
            if (section.isEmpty()) {
                if (t.startsWith("m_StopTime:")) c.length = f(t.substring(11));
                else if (t.startsWith("m_LoopTime:")) c.loop = t.endsWith("1");
                continue;
            }
            if (line.startsWith("  - ")) {
                cur = new Raw();
                cur.section = section;
                c.curves.add(cur);
                inPath = false;
                continue;
            }
            if (cur == null) continue;
            if (t.startsWith("time:") || t.startsWith("- time:")) {
                if (cur.n == cur.times.length) {
                    cur.times = Arrays.copyOf(cur.times, cur.n * 2);
                    cur.values = Arrays.copyOf(cur.values, cur.n * 8);
                }
                cur.times[cur.n++] = f(t.substring(t.indexOf(':') + 1));
            } else if (t.startsWith("value:") && cur.n > 0) {
                String v = t.substring(6).trim();
                if (!v.startsWith("{")) cur.values[(cur.n - 1) * 4] = f(v);
                else if (section.equals("m_PPtrCurves")) {
                    if (cur.refs == null) cur.refs = new String[cur.times.length];
                    if (cur.refs.length < cur.times.length) cur.refs = Arrays.copyOf(cur.refs, cur.times.length);
                    int g = v.indexOf("guid: ");
                    cur.refs[cur.n - 1] = g < 0 ? "" : v.substring(g + 6, Math.min(v.length(), g + 38));
                } else {
                    cur.vector = true;
                    for (int k = 0; k < 4; k++) {
                        int p = v.indexOf("xyzw".charAt(k) + ": ");
                        if (p < 0) continue;
                        int e = p + 3;
                        while (e < v.length() && v.charAt(e) != ',' && v.charAt(e) != '}') e++;
                        cur.values[(cur.n - 1) * 4 + k] = f(v.substring(p + 3, e));
                    }
                }
            } else if (line.startsWith("    attribute:")) cur.attribute = unquote(line.substring(14).trim());
            else if (line.startsWith("    path:")) {
                cur.path = line.substring(9).trim();
                inPath = true;
                continue;
            } else if (inPath && line.startsWith("      ")) {
                cur.path += " " + t;
                continue;
            } else if (line.startsWith("    classID:")) cur.classId = (int) f(line.substring(12));
            if (inPath) {
                cur.path = unquote(cur.path);
                inPath = false;
            }
        }
        for (Raw x : c.curves) if (x.n > 0) c.length = Math.max(c.length, 0);
        return c;
    }

    private static String unquote(String s) {
        if (s.length() > 1 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length() - 1).replace("''", "'");
        if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) return s.substring(1, s.length() - 1);
        return s;
    }

    private static float f(String s) {
        try {
            float v = Float.parseFloat(s.trim());
            return Float.isFinite(v) ? v : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    boolean humanoid() {
        for (Raw r : curves) if (r.classId == 95 && (r.attribute.startsWith("Spine ") || r.attribute.contains("Leg "))) return true;
        return false;
    }

    /** Drops keys that a straight line between their neighbours reproduces. */
    static int[] simplify(float[] t, float[] v, int n, float eps) {
        int[] keep = new int[n];
        int k = 0, a = 0;
        if (n == 0) return new int[0];
        keep[k++] = 0;
        while (a < n - 1) {
            int b = a + 1;
            float lo = Float.NEGATIVE_INFINITY, hi = Float.POSITIVE_INFINITY;
            for (int i = a + 1; i < n; i++) {
                float d = t[i] - t[a];
                if (d <= 0) { b = i; break; }
                float s = (v[i] - v[a]) / d;
                if (i > a + 1 && (s < lo || s > hi)) break;
                b = i;
                lo = Math.max(lo, (v[i] - eps - v[a]) / d);
                hi = Math.min(hi, (v[i] + eps - v[a]) / d);
            }
            keep[k++] = b;
            a = b;
        }
        return Arrays.copyOf(keep, k);
    }
}
