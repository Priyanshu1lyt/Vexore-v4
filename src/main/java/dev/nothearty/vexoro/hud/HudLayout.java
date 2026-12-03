package dev.nothearty.vexoro.hud;

import dev.nothearty.vexoro.modules.Setting;
import dev.nothearty.vexoro.util.Json;

import java.util.*;

/**
 * A named set of HUD element placements. Positions are stored as screen fractions (0..1) so a
 * layout adapts to any resolution/density, which matters on Android.
 */
public final class HudLayout {
    public static final class ElementState {
        public double x, y;               // fraction of screen width/height for the top-left corner
        public float scale = 1f;          // 0.5..3
        public int spacing = 2;           // px between lines, 0..12
        public boolean visible = true;
        public float bgOpacity = 0.35f;   // 0..1
        public boolean shadow = true;
        public int color = 0xFFFFFFFF;    // text color
        public String font = "default";

        public ElementState(double x, double y) { this.x = x; this.y = y; }

        public ElementState copy() {
            ElementState e = new ElementState(x, y);
            e.scale = scale; e.spacing = spacing; e.visible = visible; e.bgOpacity = bgOpacity;
            e.shadow = shadow; e.color = color; e.font = font;
            return e;
        }

        public void clampAll() {
            x = Math.max(0, Math.min(1, x)); y = Math.max(0, Math.min(1, y));
            scale = Math.max(0.5f, Math.min(3f, scale));
            spacing = Math.max(0, Math.min(12, spacing));
            bgOpacity = Math.max(0f, Math.min(1f, bgOpacity));
        }
    }

    /** Default placement (fractions) per HUD element id. Elements without an entry start top-left. */
    private static final Map<String, double[]> DEFAULTS = new LinkedHashMap<>();
    static {
        String[] left = {"fps", "cps", "combo", "coords", "direction", "biome", "ping", "session", "clock"};
        for (int i = 0; i < left.length; i++) DEFAULTS.put(left[i], new double[]{0.01, 0.02 + i * 0.045});
        String[] right = {"speed", "jumps", "movement", "health", "hunger"};
        for (int i = 0; i < right.length; i++) DEFAULTS.put(right[i], new double[]{0.86, 0.02 + i * 0.045});
        DEFAULTS.put("keystrokes", new double[]{0.01, 0.55});
        DEFAULTS.put("armor", new double[]{0.86, 0.30});
    }
    public static Set<String> knownElementIds() { return Collections.unmodifiableSet(DEFAULTS.keySet()); }

    public String name;
    public boolean snapToGrid = false;
    public int gridSize = 8;               // px, 4..64
    private final Map<String, ElementState> elements = new LinkedHashMap<>();

    public HudLayout(String name) { this.name = name; resetToDefaults(); }

    public void resetToDefaults() {
        elements.clear();
        for (var e : DEFAULTS.entrySet()) elements.put(e.getKey(), new ElementState(e.getValue()[0], e.getValue()[1]));
    }

    public ElementState get(String id) {
        return elements.computeIfAbsent(id, k -> {
            double[] d = DEFAULTS.getOrDefault(k, new double[]{0.02, 0.02});
            return new ElementState(d[0], d[1]);
        });
    }
    public Map<String, ElementState> elements() { return Collections.unmodifiableMap(elements); }

    public HudLayout copy(String newName) {
        HudLayout l = new HudLayout(newName);
        l.snapToGrid = snapToGrid; l.gridSize = gridSize;
        l.elements.clear();
        for (var e : elements.entrySet()) l.elements.put(e.getKey(), e.getValue().copy());
        return l;
    }

    /** Snap a pixel coordinate to the grid. */
    public static int snap(int px, int grid) { return grid <= 0 ? px : Math.round(px / (float) grid) * grid; }

    // ----- persistence -----
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("snapToGrid", snapToGrid); m.put("gridSize", gridSize);
        Map<String, Object> els = new LinkedHashMap<>();
        for (var e : elements.entrySet()) {
            ElementState s = e.getValue();
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("x", s.x); o.put("y", s.y); o.put("scale", (double) s.scale); o.put("spacing", s.spacing);
            o.put("visible", s.visible); o.put("bgOpacity", (double) s.bgOpacity); o.put("shadow", s.shadow);
            o.put("color", Setting.Color.hex(s.color)); o.put("font", s.font);
            els.put(e.getKey(), o);
        }
        m.put("elements", els);
        return m;
    }

    public static List<String> validate(String layoutName, Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        String p = "hud layout '" + layoutName + "'";
        if (m == null) { errs.add(p + " must be an object"); return errs; }
        if (m.containsKey("gridSize") && !(m.get("gridSize") instanceof Number g && g.intValue() >= 4 && g.intValue() <= 64))
            errs.add(p + ".gridSize must be 4-64");
        Map<String, Object> els = Json.map(m.get("elements"));
        if (els == null) { errs.add(p + ".elements must be an object"); return errs; }
        for (var e : els.entrySet()) {
            Map<String, Object> o = Json.map(e.getValue());
            if (o == null) { errs.add(p + " element '" + e.getKey() + "' must be an object"); continue; }
            for (String k : new String[]{"x", "y"})
                if (!(o.get(k) instanceof Number n) || n.doubleValue() < 0 || n.doubleValue() > 1)
                    errs.add(p + " element '" + e.getKey() + "'." + k + " must be 0-1");
            if (o.containsKey("scale") && !(o.get("scale") instanceof Number s && s.doubleValue() >= 0.5 && s.doubleValue() <= 3))
                errs.add(p + " element '" + e.getKey() + "'.scale must be 0.5-3");
            if (o.containsKey("color") && !(o.get("color") instanceof String c && Setting.Color.parse(c) != null))
                errs.add(p + " element '" + e.getKey() + "'.color invalid");
        }
        return errs;
    }

    public static HudLayout fromJson(String name, Object section) {
        if (!validate(name, section).isEmpty()) return null;
        Map<String, Object> m = Json.map(section);
        HudLayout l = new HudLayout(name);
        l.snapToGrid = Json.bool(m.get("snapToGrid"), false);
        l.gridSize = (int) Json.num(m.get("gridSize"), 8);
        for (var e : Json.map(m.get("elements")).entrySet()) {
            Map<String, Object> o = Json.map(e.getValue());
            ElementState s = new ElementState(Json.num(o.get("x"), 0), Json.num(o.get("y"), 0));
            s.scale = (float) Json.num(o.get("scale"), 1); s.spacing = (int) Json.num(o.get("spacing"), 2);
            s.visible = Json.bool(o.get("visible"), true); s.bgOpacity = (float) Json.num(o.get("bgOpacity"), 0.35);
            s.shadow = Json.bool(o.get("shadow"), true);
            Integer c = Setting.Color.parse(Json.str(o.get("color"), "#FFFFFFFF"));
            s.color = c == null ? 0xFFFFFFFF : c;
            s.font = Json.str(o.get("font"), "default");
            s.clampAll();
            l.elements.put(e.getKey(), s);
        }
        return l;
    }
}
