package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Clip;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Curve;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.AvatarModel.Option;
import dev.vrcavatars.core.model.AvatarModel.Part;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * What an avatar looks like for a given set of values: visibility, shapes and materials, plus the clips that keep moving.
 * Value keys are control ids, {@code part:<name>} (0/1) and {@code shape:<part>:<name>} (0..1).
 */
public final class Look {
    public final boolean[] nodes, parts;
    public final float[][] shapes;
    public final int[][] slots;
    /** Overridden material properties per part; NaN where the material's own value applies. */
    public final float[][] props;
    public final float[][] constraintWeights;
    /** How far the body is raised or lowered, in hip heights. */
    public float height;
    /** Clips with bone movement that play continuously. */
    public final List<Clip> moving = new ArrayList<>();

    private Look(AvatarModel m) {
        nodes = new boolean[m.nodes.size()];
        for (int i = 0; i < nodes.length; i++) nodes[i] = m.nodes.get(i).active;
        int n = m.parts.size();
        parts = new boolean[n];
        shapes = new float[n][];
        slots = new int[n][];
        props = new float[n][];
        for (int i = 0; i < n; i++) {
            Part p = m.parts.get(i);
            parts[i] = p.enabled;
            shapes[i] = new float[p.shapes.size()];
            for (int s = 0; s < shapes[i].length; s++) shapes[i][s] = p.shapes.get(s).weight;
            slots[i] = p.materials.clone();
        }
        constraintWeights = new float[m.constraints.size()][];
        for (int i = 0; i < constraintWeights.length; i++) constraintWeights[i] = m.constraints.get(i).weights.clone();
    }

    public static Look of(AvatarModel m, Map<String, Float> values) {
        Look l = new Look(m);
        for (int c : m.baseClips) l.apply(m, m.clips.get(c), Float.NaN);
        for (Control c : m.controls) {
            if (c.options.isEmpty() || c.kind == Kind.POSE || c.kind == Kind.ACTION) continue;
            float v = values.getOrDefault(c.id, c.def);
            if (c.kind == Kind.SLIDER) {
                v = Math.min(1, Math.max(0, v));
                for (int i : c.options.get(0).clips()) l.apply(m, m.clips.get(i), v * m.clips.get(i).length);
            } else {
                Option o = option(c, v);
                if (o != null) for (int i : o.clips()) l.apply(m, m.clips.get(i), Float.NaN);
            }
        }
        for (int i = 0; i < m.parts.size(); i++) {
            Part p = m.parts.get(i);
            Float on = values.get("part:" + p.name);
            if (on != null) {
                l.parts[i] = on >= 0.5f;
                if (on >= 0.5f) l.show(m, p.node);
            }
            for (int s = 0; s < l.shapes[i].length; s++) {
                Float w = values.get("shape:" + p.name + ":" + p.shapes.get(s).name);
                if (w != null) l.shapes[i][s] = w;
                if (!Float.isFinite(l.shapes[i][s])) l.shapes[i][s] = 0;
            }
        }
        for (int[] c : m.covers) if (Arrays.stream(c).noneMatch(g -> l.visible(m, g))) {
            l.parts[c[0]] = true;
            l.show(m, m.parts.get(c[0]).node);
        }
        return l;
    }

    public static Option option(Control c, float v) {
        for (Option o : c.options) if (Math.abs(o.value() - v) < 0.01f) return o;
        for (Option o : c.options) if (Math.abs(o.value() - c.def) < 0.01f) return o;
        return c.options.get(0);
    }

    private void show(AvatarModel m, int node) {
        for (int n = node; n >= 0; n = m.nodes.get(n).parent) nodes[n] = true;
    }

    public boolean visible(AvatarModel m, int part) {
        if (!parts[part]) return false;
        for (int n = m.parts.get(part).node; n >= 0; n = m.nodes.get(n).parent) if (!nodes[n]) return false;
        return true;
    }

    /** NaN time means "where the clip ends up". */
    private void apply(AvatarModel m, Clip clip, float time) {
        boolean moves = false;
        float t = Float.isNaN(time) ? (clip.loop ? 0 : Float.MAX_VALUE) : time;
        for (Curve c : clip.curves) {
            float v = c.at(t);
            switch (c.target()) {
                case ACTIVE -> nodes[c.index()] = v >= 0.5f;
                case ENABLED -> parts[c.index()] = v >= 0.5f;
                case SHAPE -> shapes[c.index()][c.sub()] = v;
                case SLOT -> slots[c.index()][c.sub()] = Math.round(v);
                case MATERIAL -> {
                    if (props[c.index()] == null) Arrays.fill(props[c.index()] = new float[dev.vrcavatars.core.model.MatProp.COUNT], Float.NaN);
                    props[c.index()][c.sub()] = v;
                }
                case HEIGHT -> height = v;
                case CONSTRAINT -> constraintWeights[c.index()][c.sub()] = v;
                case EULER, QUATERNION, POSITION, SCALE -> moves = true;
                default -> { }
            }
        }
        if (moves) moving.add(clip);
    }
}
