package dev.vrcavatars.core.convert;

import dev.vrcavatars.core.unity.UnityObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.vrcavatars.core.unity.UnityYaml.guid;
import static dev.vrcavatars.core.unity.UnityYaml.id;
import static dev.vrcavatars.core.unity.UnityYaml.list;
import static dev.vrcavatars.core.unity.UnityYaml.num;
import static dev.vrcavatars.core.unity.UnityYaml.path;
import static dev.vrcavatars.core.unity.UnityYaml.str;

/** Answers "which clip does each layer end up playing when these parameters are set". */
final class AnimatorReader {
    record Child(String clip, float threshold) {
    }

    /** A state's motion: either one clip or a one-dimensional blend. */
    record Motion(String clip, String blendParam, List<Child> children, String timeParam) {
    }

    final class Layer {
        String name = "";
        long machine;
        final Set<Long> states = new LinkedHashSet<>();
        /** Parameters that influence this layer. */
        final Set<String> params = new HashSet<>();
    }

    final List<Layer> layers = new ArrayList<>();
    final Map<String, Float> defaults = new HashMap<>();
    private final Map<Long, Map<String, Object>> objects = new HashMap<>();

    AnimatorReader(List<UnityObject> docs) {
        Map<String, Object> top = null;
        for (UnityObject o : docs) {
            objects.put(o.fileId(), o.data());
            if (o.classId() == 91) top = o.data();
        }
        if (top == null) return;
        for (Object p : list(top.get("m_AnimatorParameters"))) {
            float v = switch ((int) num(p, 1, "m_Type")) {
                case 3 -> num(p, 0, "m_DefaultInt");
                case 4, 9 -> num(p, 0, "m_DefaultBool");
                default -> num(p, 0, "m_DefaultFloat");
            };
            defaults.put(str(p, "m_Name"), v);
        }
        for (Object l : list(top.get("m_AnimatorLayers"))) {
            Layer y = new Layer();
            y.name = str(l, "m_Name");
            y.machine = id(path(l, "m_StateMachine"));
            collect(y, y.machine, 0);
            for (long s : y.states) {
                Motion m = motion(s);
                if (!m.timeParam.isEmpty()) y.params.add(m.timeParam);
                if (!m.blendParam.isEmpty()) y.params.add(m.blendParam);
            }
            layers.add(y);
        }
    }

    private Map<String, Object> obj(long id) {
        return objects.getOrDefault(id, Map.of());
    }

    private void collect(Layer y, long machine, int depth) {
        if (depth > 16) return;
        Map<String, Object> m = obj(machine);
        params(y, m.get("m_AnyStateTransitions"));
        params(y, m.get("m_EntryTransitions"));
        for (Object s : list(m.get("m_ChildStates"))) {
            long st = id(path(s, "m_State"));
            if (y.states.add(st)) params(y, obj(st).get("m_Transitions"));
        }
        for (Object s : list(m.get("m_ChildStateMachines"))) collect(y, id(path(s, "m_StateMachine")), depth + 1);
    }

    private void params(Layer y, Object transitions) {
        for (Object t : list(transitions)) for (Object c : list(obj(id(t)).get("m_Conditions"))) y.params.add(str(c, "m_ConditionEvent"));
    }

    /** States that are left as soon as a parameter stops having a value, i.e. that belong to that value. */
    List<Long> tiedTo(Layer y, String param, float value) {
        List<Long> r = new ArrayList<>();
        for (long s : y.states) for (Object t : list(obj(s).get("m_Transitions"))) for (Object c : list(obj(id(t)).get("m_Conditions")))
            if (str(c, "m_ConditionEvent").equals(param) && num(c, 0, "m_ConditionMode") == 7 && Math.round(num(c, 0, "m_EventTreshold")) == Math.round(value) && !r.contains(s)) r.add(s);
        return r;
    }

    String stateName(long s) {
        return str(obj(s), "m_Name");
    }

    /** True when the state leaves by itself, i.e. it only plays a transition animation. */
    boolean passing(long s) {
        for (Object t : list(obj(s).get("m_Transitions"))) if (list(obj(id(t)).get("m_Conditions")).isEmpty()) return true;
        return false;
    }

    Motion motion(long state) {
        Map<String, Object> s = obj(state);
        String time = num(s, 0, "m_TimeParameterActive") == 1 ? str(s, "m_TimeParameter") : "";
        Object ref = s.get("m_Motion");
        if (!guid(ref).isEmpty()) return new Motion(guid(ref), "", List.of(), time);
        Map<String, Object> tree = obj(id(ref));
        List<Child> kids = new ArrayList<>();
        tree(tree, kids, 0);
        return new Motion("", kids.isEmpty() ? "" : str(tree, "m_BlendParameter"), kids, time);
    }

    private void tree(Map<String, Object> tree, List<Child> out, int depth) {
        if (depth > 8) return;
        for (Object c : list(tree.get("m_Childs"))) {
            Object m = path(c, "m_Motion");
            if (!guid(m).isEmpty()) out.add(new Child(guid(m), num(c, 0, "m_Threshold")));
        }
        out.sort((a, b) -> Float.compare(a.threshold, b.threshold));
    }

    /** State the layer settles in, or 0. */
    long settle(Layer y, Map<String, Float> values) {
        long cur = enter(y.machine, values, 0);
        Set<Long> seen = new HashSet<>();
        while (seen.add(cur)) {
            long next = follow(obj(y.machine).get("m_AnyStateTransitions"), values, cur, y, false);
            if (next == 0 || next == cur) next = follow(obj(cur).get("m_Transitions"), values, cur, y, true);
            if (next == 0) break;
            cur = next;
        }
        return cur;
    }

    private long enter(long machine, Map<String, Float> v, int depth) {
        if (depth > 16) return 0;
        Map<String, Object> m = obj(machine);
        for (Object t : list(m.get("m_EntryTransitions"))) if (holds(obj(id(t)), v)) {
            long d = id(obj(id(t)).get("m_DstState"));
            return d != 0 ? d : enter(id(obj(id(t)).get("m_DstStateMachine")), v, depth + 1);
        }
        return id(m.get("m_DefaultState"));
    }

    private long follow(Object transitions, Map<String, Float> v, long cur, Layer y, boolean free) {
        for (Object r : list(transitions)) {
            Map<String, Object> t = obj(id(r));
            if (t.isEmpty() || num(t, 0, "m_Mute") == 1 || (!free && list(t.get("m_Conditions")).isEmpty()) || !holds(t, v)) continue;
            long d = id(t.get("m_DstState"));
            if (d == 0) d = num(t, 0, "m_IsExit") == 1 ? enter(y.machine, v, 0) : enter(id(t.get("m_DstStateMachine")), v, 0);
            if (d != 0 && d != cur) return d;
        }
        return 0;
    }

    private boolean holds(Map<String, Object> t, Map<String, Float> v) {
        for (Object c : list(t.get("m_Conditions"))) {
            String p = str(c, "m_ConditionEvent");
            float x = v.getOrDefault(p, defaults.getOrDefault(p, 0f)), k = num(c, 0, "m_EventTreshold");
            boolean ok = switch ((int) num(c, 0, "m_ConditionMode")) {
                case 1 -> x != 0;
                case 2 -> x == 0;
                case 3 -> x > k;
                case 4 -> x < k;
                case 6 -> Math.round(x) == Math.round(k);
                case 7 -> Math.round(x) != Math.round(k);
                default -> false;
            };
            if (!ok) return false;
        }
        return true;
    }
}
