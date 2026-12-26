package dev.vrcavatars.core.convert;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.MatProp;
import dev.vrcavatars.core.unity.UnityObject;
import dev.vrcavatars.core.unity.UnityPackage;
import dev.vrcavatars.core.unity.UnityYaml;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.vrcavatars.core.unity.UnityYaml.guid;
import static dev.vrcavatars.core.unity.UnityYaml.list;
import static dev.vrcavatars.core.unity.UnityYaml.map;
import static dev.vrcavatars.core.unity.UnityYaml.num;
import static dev.vrcavatars.core.unity.UnityYaml.path;
import static dev.vrcavatars.core.unity.UnityYaml.str;

/** Turns Unity materials (Poiyomi, lilToon, Standard-like) into the small set of values the mod renders. */
final class MaterialReader {
    private static final String[] MC = {"", "2", "3", "4"}, EM = {"", "1", "2", "3"};
    private final UnityPackage pkg;
    /** Texture guid to index; masks are kept separately because they are stored as grey pictures. */
    final Map<String, Integer> colorTex = new HashMap<>(), maskTex = new HashMap<>();
    /** Masks made from normal maps. */
    final Set<String> reliefs = new HashSet<>();
    /** Matcap pictures only contribute their average colour: guid to the layers that want it. */
    final Map<String, Set<AvatarModel.Layer>> averages = new HashMap<>();

    MaterialReader(UnityPackage pkg) {
        this.pkg = pkg;
    }

    boolean isPicture(String guid) {
        UnityPackage.Entry e = pkg.entries().get(guid);
        return e != null && e.size() > 0 && Set.of("png", "jpg", "jpeg", "tga", "bmp").contains(e.extension());
    }

    int color(String guid) {
        return isPicture(guid) ? colorTex.computeIfAbsent(guid, k -> colorTex.size()) : -1;
    }

    private int mask(String guid) {
        return isPicture(guid) ? maskTex.computeIfAbsent(guid, k -> maskTex.size()) : -1;
    }

    static AvatarModel.Mat plain(String name, float r, float g, float b) {
        AvatarModel.Mat m = new AvatarModel.Mat();
        m.name = name;
        m.adjust = false;
        m.props[MatProp.R] = r;
        m.props[MatProp.G] = g;
        m.props[MatProp.B] = b;
        m.props[MatProp.A] = 1;
        return m;
    }

    AvatarModel.Mat read(String guid) throws IOException {
        Map<String, Object> d = null;
        for (UnityObject o : UnityYaml.parse(pkg.read(guid))) if (o.classId() == 21) d = o.data();
        if (d == null) return null;
        Object saved = d.get("m_SavedProperties");
        Map<String, Object> tex = flatten(path(saved, "m_TexEnvs")), floats = flatten(path(saved, "m_Floats")), colors = flatten(path(saved, "m_Colors"));
        AvatarModel.Mat m = plain(str(d, "m_Name"), 1, 1, 1);
        for (String k : List.of("_MainTex", "_BaseMap", "_BaseColorMap", "_MainTexture")) {
            m.main = color(guid(path(tex, k, "m_Texture")));
            if (m.main >= 0) break;
        }
        for (String k : List.of("_BumpMap", "_NormalMap")) {
            String g = guid(path(tex, k, "m_Texture"));
            if (m.relief >= 0 || !isPicture(g) || maskTex.containsKey(g) && !reliefs.contains(g)) continue;
            m.relief = mask(g);
            reliefs.add(g);
        }
        Object c = colors.containsKey("_Color") ? colors.get("_Color") : colors.get("_BaseColor");
        rgb(m.props, MatProp.R, c);
        m.props[MatProp.A] = num(c, 1, "a");

        int queue = (int) num(d, -1, "m_CustomRenderQueue");
        String type = str(d, "stringTagMap", "RenderType"), shader = str(d, "stringTagMap", "OriginalShader");
        boolean poi = shader.toLowerCase().contains("poiyomi") || floats.containsKey("_MainColorAdjustToggle") || floats.containsKey("_MainHueShift");
        int mode = (int) num(floats, 0, "_Mode"), lil = (int) num(floats, 0, "_TransparentMode");
        if (poi) m.mode = mode == 1 ? AvatarModel.Mode.CUTOUT : mode >= 2 && mode != 8 ? AvatarModel.Mode.TRANSPARENT : AvatarModel.Mode.OPAQUE;
        else if (lil == 1 || type.contains("Cutout") || mode == 1) m.mode = AvatarModel.Mode.CUTOUT;
        else if (lil >= 2 || type.contains("Transparent") || mode >= 2) m.mode = AvatarModel.Mode.TRANSPARENT;
        if (m.mode == AvatarModel.Mode.OPAQUE && queue >= 3000 && type.contains("Transparent")) m.mode = AvatarModel.Mode.TRANSPARENT;
        if (num(floats, 0, "_AlphaForceOpaque") == 1) m.mode = AvatarModel.Mode.OPAQUE;

        String words = str(d, "m_ShaderKeywords") + " " + str(d, "stringTagMap", "OriginalKeywords") + " " + list(d.get("m_ValidKeywords"));
        if (poi ? words.contains("MOCHIE_PBR") && num(floats, 0, "_MochieBRDF") == 1 : num(floats, 1, "_SpecularHighlights") == 1 && !floats.containsKey("_UseShadow")) {
            m.metal = unit(num(floats, 0, poi ? "_MochieMetallicMultiplier" : "_Metallic"));
            m.gloss = unit(poi ? 1 - num(floats, 1, "_MochieRoughnessMultiplier") : num(floats, 0, "_Glossiness"));
        }
        m.props[MatProp.HUE] = num(floats, 0, "_MainHueShift");
        m.props[MatProp.SAT] = num(floats, 0, "_Saturation");
        m.props[MatProp.BRIGHT] = num(floats, 0, "_MainBrightness");
        m.adjust = num(floats, 0, "_MainColorAdjustToggle") == 1 || num(floats, 0, "_MainHueShiftToggle") == 1;
        for (int k = 0; k < 4; k++) {
            String p = "_Matcap" + MC[k];
            AvatarModel.Layer l = m.matcaps[k];
            int at = MatProp.MATCAP + k * MatProp.MC_STRIDE;
            l.enabled = num(floats, 0, p + "Enable") == 1;
            l.invert = num(floats, 0, p + "MaskInvert") == 1;
            l.replace = num(floats, 0, p + "Replace");
            l.multiply = num(floats, 0, p + "Multiply");
            l.add = num(floats, 0, p + "Add") + num(floats, 0, p + "Mixed");
            m.props[at + MatProp.MC_INTENSITY] = num(floats, 1, p + "Intensity");
            m.props[at + MatProp.MC_EMISSION] = num(floats, 0, p + "EmissionStrength");
            m.props[at + MatProp.MC_HUE] = num(floats, 0, p + "HueShift");
            rgb(m.props, at + MatProp.MC_R, colors.get(p + "Color"));
            if (!l.enabled) continue;
            l.mask = mask(guid(path(tex, p + "Mask", "m_Texture")));
            String pic = guid(path(tex, p, "m_Texture"));
            if (isPicture(pic)) {
                l.map = 0;
                averages.computeIfAbsent(pic, x -> new HashSet<>()).add(l);
            }
        }
        for (int k = 0; k < 4; k++) {
            AvatarModel.Layer l = m.emissions[k];
            int at = MatProp.EMISSION + k * MatProp.EM_STRIDE;
            l.enabled = num(floats, 0, "_EnableEmission" + EM[k]) == 1 || (k == 0 && !poi
                    && (num(floats, 0, "_UseEmission") == 1 || str(d, "m_ShaderKeywords").contains("_EMISSION") || list(d.get("m_ValidKeywords")).contains("_EMISSION")));
            m.props[at + MatProp.EM_STRENGTH] = num(floats, 1, "_EmissionStrength" + EM[k]);
            m.props[at + MatProp.EM_HUE] = num(floats, 0, "_EmissionHueShift" + EM[k]);
            rgb(m.props, at + MatProp.EM_R, colors.get("_EmissionColor" + EM[k]));
            if (!l.enabled) continue;
            l.baseAsMap = num(floats, 0, "_EmissionBaseColorAsMap" + EM[k]) == 1;
            String pic = guid(path(tex, "_EmissionMap" + EM[k], "m_Texture"));
            l.map = color(pic);
            l.mask = mask(guid(path(tex, "_EmissionMask" + EM[k], "m_Texture")));
            // a picture the package refers to but does not contain: keep only a hint of the glow
            if (l.map < 0 && !pic.isEmpty()) m.props[at + MatProp.EM_STRENGTH] *= 0.05f;
        }
        return m;
    }

    /** Whether some layer of the material reacts to a property. */
    static boolean uses(AvatarModel.Mat m, int prop) {
        if (prop < MatProp.MATCAP) return prop > MatProp.BRIGHT || m.adjust;
        if (prop < MatProp.EMISSION) return m.matcaps[(prop - MatProp.MATCAP) / MatProp.MC_STRIDE].enabled;
        return m.emissions[(prop - MatProp.EMISSION) / MatProp.EM_STRIDE].enabled;
    }

    private static float unit(float v) {
        return v >= 0 ? Math.min(1, v) : 0;
    }

    private static void rgb(float[] p, int at, Object c) {
        p[at] = num(c, 1, "r");
        p[at + 1] = num(c, 1, "g");
        p[at + 2] = num(c, 1, "b");
    }

    /** Unity stores these as a list of single-entry maps. */
    private static Map<String, Object> flatten(Object o) {
        Map<String, Object> m = new HashMap<>();
        for (Object e : list(o)) m.putAll(map(e));
        return m;
    }
}
