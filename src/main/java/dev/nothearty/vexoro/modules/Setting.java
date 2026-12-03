package dev.nothearty.vexoro.modules;

import java.util.List;

/** A single configurable value on a module. Values are always validated/clamped on set. */
public abstract class Setting<T> {
    public final String id;
    public final String name;
    public final String description;
    protected T value;
    protected final T defaultValue;

    protected Setting(String id, String name, String description, T def) {
        this.id = id; this.name = name; this.description = description;
        this.value = def; this.defaultValue = def;
    }

    public T get() { return value; }
    public T getDefault() { return defaultValue; }
    public boolean isDefault() { return value.equals(defaultValue); }
    public void reset() { value = defaultValue; }

    /** Set from an untyped JSON value. Returns false (leaving value unchanged) if the value is invalid. */
    public abstract boolean fromJson(Object o);
    public abstract Object toJson();

    // ------------------------------------------------------------------
    public static final class Bool extends Setting<Boolean> {
        public Bool(String id, String name, String desc, boolean def) { super(id, name, desc, def); }
        public void set(boolean v) { value = v; }
        public void toggle() { value = !value; }
        @Override public boolean fromJson(Object o) {
            if (o instanceof Boolean b) { value = b; return true; }
            return false;
        }
        @Override public Object toJson() { return value; }
    }

    public static final class Num extends Setting<Double> {
        public final double min, max, step;
        public Num(String id, String name, String desc, double def, double min, double max, double step) {
            super(id, name, desc, clamp(def, min, max));
            this.min = min; this.max = max; this.step = step;
        }
        private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
        public void set(double v) {
            if (Double.isNaN(v)) return;
            if (step > 0) v = Math.round((v - min) / step) * step + min;
            value = clamp(v, min, max);
        }
        public float f() { return value.floatValue(); }
        public int i() { return (int) Math.round(value); }
        /** 0..1 position for slider rendering. */
        public double fraction() { return max == min ? 0 : (value - min) / (max - min); }
        @Override public boolean fromJson(Object o) {
            if (o instanceof Number n && !Double.isNaN(n.doubleValue())) { set(n.doubleValue()); return true; }
            return false;
        }
        @Override public Object toJson() { return value; }
    }

    public static final class Mode extends Setting<String> {
        public final List<String> options;
        public Mode(String id, String name, String desc, String def, String... options) {
            super(id, name, desc, def);
            this.options = List.of(options);
            if (!this.options.contains(def)) throw new IllegalArgumentException("default not in options: " + id);
        }
        public void set(String v) { if (options.contains(v)) value = v; }
        public void cycle() { value = options.get((options.indexOf(value) + 1) % options.size()); }
        @Override public boolean fromJson(Object o) {
            if (o instanceof String s && options.contains(s)) { value = s; return true; }
            return false;
        }
        @Override public Object toJson() { return value; }
    }

    /** ARGB color stored as int, serialized as "#AARRGGBB". */
    public static final class Color extends Setting<Integer> {
        public Color(String id, String name, String desc, int argb) { super(id, name, desc, argb); }
        public void set(int argb) { value = argb; }
        public static String hex(int argb) { return String.format("#%08X", argb); }
        public static Integer parse(String s) {
            if (s == null || !s.matches("#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return null;
            if (s.startsWith("#")) s = s.substring(1);
            long v = Long.parseLong(s, 16);
            return s.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
        }
        @Override public boolean fromJson(Object o) {
            Integer c = o instanceof String s ? parse(s) : null;
            if (c == null) return false;
            value = c; return true;
        }
        @Override public Object toJson() { return hex(value); }
    }
}
