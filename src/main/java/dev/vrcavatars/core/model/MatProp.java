package dev.vrcavatars.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** The material values the mod understands, laid out in one float array per material. */
public final class MatProp {
    public static final int HUE = 0, SAT = 1, BRIGHT = 2, R = 3, G = 4, B = 5, A = 6;
    /** Matcap layers: four blocks starting here. */
    public static final int MATCAP = 7, MC_STRIDE = 6, MC_INTENSITY = 0, MC_EMISSION = 1, MC_HUE = 2, MC_R = 3;
    public static final int EMISSION = MATCAP + 4 * MC_STRIDE, EM_STRIDE = 5, EM_STRENGTH = 0, EM_HUE = 1, EM_R = 2;
    public static final int COUNT = EMISSION + 4 * EM_STRIDE;
    private static final Map<String, Integer> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("_MainHueShift", HUE);
        NAMES.put("_Saturation", SAT);
        NAMES.put("_MainBrightness", BRIGHT);
        String[] ch = {".r", ".g", ".b"};
        for (int c = 0; c < 3; c++) NAMES.put("_Color" + ch[c], R + c);
        NAMES.put("_Color.a", A);
        String[] mc = {"", "2", "3", "4"}, em = {"", "1", "2", "3"};
        for (int k = 0; k < 4; k++) {
            int m = MATCAP + k * MC_STRIDE, e = EMISSION + k * EM_STRIDE;
            NAMES.put("_Matcap" + mc[k] + "Intensity", m + MC_INTENSITY);
            NAMES.put("_Matcap" + mc[k] + "EmissionStrength", m + MC_EMISSION);
            NAMES.put("_Matcap" + mc[k] + "HueShift", m + MC_HUE);
            NAMES.put("_EmissionStrength" + em[k], e + EM_STRENGTH);
            NAMES.put("_EmissionHueShift" + em[k], e + EM_HUE);
            for (int c = 0; c < 3; c++) {
                NAMES.put("_Matcap" + mc[k] + "Color" + ch[c], m + MC_R + c);
                NAMES.put("_EmissionColor" + em[k] + ch[c], e + EM_R + c);
            }
        }
    }

    /** Property id, or -1. Locked Poiyomi shaders may append the material name to the property. */
    public static int id(String name) {
        Integer i = NAMES.get(name);
        if (i != null) return i;
        String base = name, ch = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ch = name.substring(dot);
        }
        for (int u = base.indexOf('_', 1); u > 0; u = base.indexOf('_', u + 1)) {
            i = NAMES.get(base.substring(0, u) + ch);
            if (i != null) return i;
        }
        return -1;
    }

    private MatProp() {
    }
}
