package dev.nothearty.vexoro.util;

import java.util.*;

/** Minimal dependency-free JSON reader/writer. Types: Map, List, String, Double, Boolean, null. */
public final class Json {
    public static final class JsonException extends Exception {
        public JsonException(String m) { super(m); }
    }

    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    public static Object parse(String text) throws JsonException {
        Json p = new Json(text);
        p.ws();
        Object v = p.value(0);
        p.ws();
        if (p.i != p.s.length()) throw p.err("Trailing data");
        return v;
    }

    private JsonException err(String m) { return new JsonException(m + " at offset " + i); }
    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private Object value(int depth) throws JsonException {
        if (depth > 64) throw err("Nesting too deep");
        if (i >= s.length()) throw err("Unexpected end");
        char c = s.charAt(i);
        if (c == '{') return object(depth);
        if (c == '[') return array(depth);
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        return number();
    }

    private Map<String, Object> object(int depth) throws JsonException {
        Map<String, Object> m = new LinkedHashMap<>();
        i++; ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (true) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') throw err("Expected key");
            String k = string(); ws();
            if (i >= s.length() || s.charAt(i) != ':') throw err("Expected ':'");
            i++; ws();
            m.put(k, value(depth + 1)); ws();
            if (i >= s.length()) throw err("Unterminated object");
            char c = s.charAt(i++);
            if (c == '}') return m;
            if (c != ',') throw err("Expected ',' or '}'");
        }
    }

    private List<Object> array(int depth) throws JsonException {
        List<Object> l = new ArrayList<>();
        i++; ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
        while (true) {
            ws();
            l.add(value(depth + 1)); ws();
            if (i >= s.length()) throw err("Unterminated array");
            char c = s.charAt(i++);
            if (c == ']') return l;
            if (c != ',') throw err("Expected ',' or ']'");
        }
    }

    private String string() throws JsonException {
        StringBuilder b = new StringBuilder();
        i++;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c == '\\') {
                if (i >= s.length()) break;
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case '"', '\\', '/' -> b.append(e);
                    case 'u' -> {
                        if (i + 4 > s.length()) throw err("Bad unicode escape");
                        try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                        catch (NumberFormatException ex) { throw err("Bad unicode escape"); }
                        i += 4;
                    }
                    default -> throw err("Bad escape");
                }
            } else b.append(c);
        }
        throw err("Unterminated string");
    }

    private Double number() throws JsonException {
        int st = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (st == i) throw err("Unexpected character");
        try { return Double.parseDouble(s.substring(st, i)); }
        catch (NumberFormatException e) { throw err("Bad number"); }
    }

    // ---------- writer ----------
    public static String write(Object o) { StringBuilder b = new StringBuilder(); w(b, o, 0); return b.toString(); }

    @SuppressWarnings("unchecked")
    private static void w(StringBuilder b, Object o, int ind) {
        if (o == null) b.append("null");
        else if (o instanceof String str) quote(b, str);
        else if (o instanceof Boolean) b.append(o);
        else if (o instanceof Number n) {
            double d = n.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d); else b.append(d);
        } else if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) { b.append("{}"); return; }
            b.append("{\n");
            int n = 0;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                pad(b, ind + 1); quote(b, e.getKey()); b.append(": "); w(b, e.getValue(), ind + 1);
                if (++n < m.size()) b.append(',');
                b.append('\n');
            }
            pad(b, ind); b.append('}');
        } else if (o instanceof List<?> l) {
            b.append('[');
            for (int k = 0; k < l.size(); k++) { if (k > 0) b.append(", "); w(b, l.get(k), ind); }
            b.append(']');
        } else quote(b, o.toString());
    }

    private static void pad(StringBuilder b, int n) { for (int k = 0; k < n; k++) b.append("  "); }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        b.append('"');
    }

    // ---------- lenient typed accessors ----------
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object o) { return o instanceof Map ? (Map<String, Object>) o : null; }
    public static double num(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }
    public static boolean bool(Object o, boolean def) { return o instanceof Boolean b ? b : def; }
    public static String str(Object o, String def) { return o instanceof String s ? s : def; }
}
