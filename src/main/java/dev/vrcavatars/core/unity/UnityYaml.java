package dev.vrcavatars.core.unity;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parser for the YAML subset Unity writes, plus typed accessors for the parsed tree. */
public final class UnityYaml {
    private static final Pattern HEADER = Pattern.compile("^--- !u!(\\d+) &(-?\\d+)( stripped)?.*");
    private static final int MAX_DEPTH = 64;

    private final List<String> lines;
    private int at;
    private int depth;

    private UnityYaml(List<String> lines) {
        this.lines = lines;
    }

    public static List<UnityObject> parse(byte[] bytes) {
        List<UnityObject> out = new ArrayList<>();
        if (bytes == null || bytes.length < 5 || bytes[0] != '%' || bytes[1] != 'Y') return out;
        List<String> cur = null;
        Matcher head = null;
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\n")) {
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            if (line.startsWith("--- ")) {
                finish(out, head, cur);
                Matcher m = HEADER.matcher(line);
                head = m.matches() ? m : null;
                cur = new ArrayList<>();
            } else if (cur != null) cur.add(line);
        }
        finish(out, head, cur);
        return out;
    }

    /** Parses a plain document such as a .meta file. */
    public static Map<String, Object> parseMeta(byte[] bytes) {
        if (bytes == null) return Map.of();
        List<String> l = new ArrayList<>();
        for (String s : new String(bytes, StandardCharsets.UTF_8).split("\n")) l.add(s.endsWith("\r") ? s.substring(0, s.length() - 1) : s);
        return map(new UnityYaml(l).block(0));
    }

    private static void finish(List<UnityObject> out, Matcher h, List<String> body) {
        if (h == null || body == null) return;
        Map<String, Object> root = map(new UnityYaml(body).block(0));
        if (root.isEmpty()) return;
        String type = root.keySet().iterator().next();
        out.add(new UnityObject(Integer.parseInt(h.group(1)), Long.parseLong(h.group(2)), type, h.group(3) != null, map(root.get(type))));
    }

    private static int indent(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == ' ') i++;
        return i;
    }

    private void skipBlank() {
        while (at < lines.size() && lines.get(at).isBlank()) at++;
    }

    private static boolean isItem(String s, int ind) {
        return s.startsWith("- ", ind) || (s.length() == ind + 1 && s.charAt(ind) == '-');
    }

    private Object block(int ind) {
        skipBlank();
        if (at >= lines.size() || ++depth > MAX_DEPTH) return Map.of();
        try {
            return isItem(lines.get(at), ind) ? sequence(ind) : mapping(ind);
        } finally {
            depth--;
        }
    }

    private static int keyEnd(String s, int from) {
        if (from < s.length() && (s.charAt(from) == '\'' || s.charAt(from) == '"')) {
            int q = s.indexOf(s.charAt(from), from + 1);
            return q > 0 && q + 1 < s.length() && s.charAt(q + 1) == ':' ? q + 1 : -1;
        }
        int i = s.indexOf(": ", from);
        if (i >= 0) return i;
        return s.length() > from && s.endsWith(":") ? s.length() - 1 : -1;
    }

    private Map<String, Object> mapping(int ind) {
        Map<String, Object> m = new LinkedHashMap<>();
        while (true) {
            skipBlank();
            if (at >= lines.size()) return m;
            String s = lines.get(at);
            if (indent(s) != ind || isItem(s, ind)) {
                if (indent(s) > ind) { at++; continue; }
                return m;
            }
            int k = keyEnd(s, ind);
            if (k < 0) { at++; continue; }
            String key = unquote(s.substring(ind, k));
            String rest = s.substring(k + 1).trim();
            at++;
            if (!rest.isEmpty()) {
                m.put(key, scalar(rest, ind));
                continue;
            }
            skipBlank();
            Object v = "";
            if (at < lines.size()) {
                String n = lines.get(at);
                int ni = indent(n);
                if (ni > ind || (ni == ind && isItem(n, ni))) v = block(ni);
            }
            m.put(key, v);
        }
    }

    private List<Object> sequence(int ind) {
        List<Object> l = new ArrayList<>();
        while (true) {
            skipBlank();
            if (at >= lines.size()) return l;
            String s = lines.get(at);
            if (indent(s) != ind || !isItem(s, ind)) return l;
            String rest = s.length() > ind + 2 ? s.substring(ind + 2) : "";
            char c = rest.isEmpty() ? 0 : rest.charAt(0);
            if (c != '{' && c != '[' && keyEnd(rest, 0) >= 0) {
                lines.set(at, " ".repeat(ind + 2) + rest);
                l.add(mapping(ind + 2));
            } else {
                at++;
                l.add(rest.isEmpty() ? "" : scalar(rest.trim(), ind));
            }
        }
    }

    private Object scalar(String s, int ind) {
        char c = s.charAt(0);
        StringBuilder b = new StringBuilder(s);
        if (c == '{' || c == '[') {
            while (!balanced(b) && at < lines.size()) b.append(' ').append(lines.get(at++).trim());
            return new Flow(b.toString()).value(0);
        }
        if (c == '\'' || c == '"') {
            while (!closed(b, c) && at < lines.size()) b.append(' ').append(lines.get(at++).trim());
            return unquote(b.toString());
        }
        while (at < lines.size() && !lines.get(at).isBlank() && indent(lines.get(at)) > ind) b.append(' ').append(lines.get(at++).trim());
        return b.toString();
    }

    private static boolean closed(CharSequence s, char q) {
        for (int i = 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q == '"' && c == '\\') i++;
            else if (c == q) {
                if (q == '\'' && i + 1 < s.length() && s.charAt(i + 1) == q) i++;
                else return true;
            }
        }
        return false;
    }

    private static boolean balanced(CharSequence s) {
        int d = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '[') d++;
            else if (c == '}' || c == ']') d--;
        }
        return d <= 0;
    }

    private static String unquote(String s) {
        s = s.trim();
        if (s.length() < 2) return s;
        char q = s.charAt(0);
        if (q == '\'' && s.endsWith("'")) return s.substring(1, s.length() - 1).replace("''", "'");
        if (q != '"' || !s.endsWith("\"")) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < s.length() - 1; i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length() - 1) { b.append(c); continue; }
            char e = s.charAt(++i);
            int hex = e == 'u' ? 4 : e == 'x' ? 2 : e == 'U' ? 8 : 0;
            if (hex > 0 && i + hex < s.length()) {
                try {
                    b.appendCodePoint(Integer.parseInt(s.substring(i + 1, i + 1 + hex), 16));
                } catch (IllegalArgumentException ignored) {
                    b.append('?');
                }
                i += hex;
            } else b.append(e == 'n' ? '\n' : e == 't' ? '\t' : e);
        }
        return b.toString();
    }

    private static final class Flow {
        private final String s;
        private int i;

        Flow(String s) {
            this.s = s;
        }

        private void ws() {
            while (i < s.length() && s.charAt(i) == ' ') i++;
        }

        Object value(int d) {
            ws();
            if (i >= s.length() || d > MAX_DEPTH) return "";
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                while (i < s.length()) {
                    ws();
                    if (i < s.length() && s.charAt(i) == '}') { i++; break; }
                    String k = token(true);
                    if (i < s.length() && s.charAt(i) == ':') { i++; m.put(k, value(d + 1)); }
                    ws();
                    if (i < s.length() && s.charAt(i) == ',') i++;
                    else if (i < s.length() && s.charAt(i) != '}') i++;
                }
                return m;
            }
            if (c == '[') {
                List<Object> l = new ArrayList<>();
                i++;
                while (i < s.length()) {
                    ws();
                    if (i < s.length() && s.charAt(i) == ']') { i++; break; }
                    l.add(value(d + 1));
                    ws();
                    if (i < s.length() && s.charAt(i) != ']') i++;
                }
                return l;
            }
            return token(false);
        }

        private String token(boolean key) {
            int st = i;
            if (i < s.length() && (s.charAt(i) == '\'' || s.charAt(i) == '"')) {
                char q = s.charAt(i++);
                while (i < s.length() && s.charAt(i) != q) i++;
                i = Math.min(i + 1, s.length());
                return unquote(s.substring(st, i));
            }
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ',' || c == '}' || c == ']' || (key && c == ':')) break;
                i++;
            }
            return s.substring(st, i).trim();
        }
    }

    // ---- accessors ----

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : List.of();
    }

    public static Object path(Object o, String... keys) {
        for (String k : keys) o = map(o).get(k);
        return o;
    }

    public static String str(Object o, String... keys) {
        return path(o, keys) instanceof String s ? s : "";
    }

    public static float num(Object o, float def, String... keys) {
        try {
            return Float.parseFloat(str(o, keys));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static long id(Object ref) {
        try {
            return Long.parseLong(str(ref, "fileID"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static String guid(Object ref) {
        return str(ref, "guid");
    }
}
