package dev.vrcavatars.core.model;

import java.util.Map;

/** How tall an avatar is on a screen, in centimetres. Virtual reality keeps a height of its own; both start from the same one. */
public final class BodyHeight {
    /** Key among an avatar's values. The factor "size" of versions up to 0.3.9 is not read any more. */
    public static final String KEY = "height";
    public static final int LEAST = 50, MOST = 300;

    /** The avatar's own height as far as it suits a player; 180 without an avatar. */
    public static int own(AvatarModel m) {
        return m == null || !(m.height > 0) ? 180 : Math.max(150, Math.min(220, Math.round(m.height * 100)));
    }

    public static int of(Map<String, Float> values, AvatarModel m) {
        Float v = values.get(KEY);
        return v == null || v.isNaN() ? own(m) : Math.max(LEAST, Math.min(MOST, Math.round(v)));
    }

    /** Factor from the model's units to blocks. */
    public static float scale(Map<String, Float> values, AvatarModel m) {
        return of(values, m) / 100f / m.height;
    }

    private BodyHeight() {
    }
}
