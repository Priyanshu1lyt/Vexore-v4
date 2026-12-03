package dev.nothearty.vexoro.themes;

import dev.nothearty.vexoro.modules.Setting;
import dev.nothearty.vexoro.util.Json;

import java.util.*;

/** Visual style for the Click GUI and HUD editor. Colors are ARGB ints. */
public final class Theme {
    public enum ToggleStyle { PILL, SQUARE, DOT }

    public String name;
    public int background, panel, panelAlt, text, textDim, accent, border;
    public int cornerRadius = 4;          // 0..12 px
    public int borderThickness = 1;       // 0..4 px
    public float panelOpacity = 0.92f;    // 0.3..1
    public float animationSpeed = 1.0f;   // 0.25..3 (0 handled by animation quality setting)
    public ToggleStyle toggleStyle = ToggleStyle.PILL;
    public boolean blur = false;          // optional; renderer may ignore on low-end devices
    public String font = "default";       // "default" or a font id under assets/vexoro/fonts
    public String backgroundImage = "";   // "" or texture id; renderer falls back to solid color

    public Theme(String name, int background, int panel, int panelAlt, int text, int textDim, int accent, int border) {
        this.name = name; this.background = background; this.panel = panel; this.panelAlt = panelAlt;
        this.text = text; this.textDim = textDim; this.accent = accent; this.border = border;
    }

    public Theme copy(String newName) {
        Theme t = new Theme(newName, background, panel, panelAlt, text, textDim, accent, border);
        t.cornerRadius = cornerRadius; t.borderThickness = borderThickness; t.panelOpacity = panelOpacity;
        t.animationSpeed = animationSpeed; t.toggleStyle = toggleStyle; t.blur = blur;
        t.font = font; t.backgroundImage = backgroundImage;
        return t;
    }

    /** Alpha-modulated panel color (panelOpacity applied). */
    public int panelWithOpacity() { return withAlpha(panel, panelOpacity); }
    public static int withAlpha(int argb, float a) {
        int na = Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
        return (na << 24) | (argb & 0xFFFFFF);
    }
    /** Linear blend used for hover/animation; t in 0..1. */
    public static int lerp(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 24; s >= 0; s -= 8) {
            int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
            out |= (Math.round(ca + (cb - ca) * t) & 0xFF) << s;
        }
        return out;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("background", Setting.Color.hex(background)); m.put("panel", Setting.Color.hex(panel));
        m.put("panelAlt", Setting.Color.hex(panelAlt)); m.put("text", Setting.Color.hex(text));
        m.put("textDim", Setting.Color.hex(textDim)); m.put("accent", Setting.Color.hex(accent));
        m.put("border", Setting.Color.hex(border));
        m.put("cornerRadius", cornerRadius); m.put("borderThickness", borderThickness);
        m.put("panelOpacity", (double) panelOpacity); m.put("animationSpeed", (double) animationSpeed);
        m.put("toggleStyle", toggleStyle.name()); m.put("blur", blur);
        m.put("font", font); m.put("backgroundImage", backgroundImage);
        return m;
    }

    private static final String[] COLOR_KEYS = {"background", "panel", "panelAlt", "text", "textDim", "accent", "border"};

    public static List<String> validate(Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        if (m == null) { errs.add("theme must be an object"); return errs; }
        if (!(m.get("name") instanceof String s) || s.isBlank() || s.length() > 40) errs.add("theme.name must be 1-40 characters");
        for (String k : COLOR_KEYS)
            if (!(m.get(k) instanceof String c) || Setting.Color.parse(c) == null) errs.add("theme." + k + " must be a #RRGGBB or #AARRGGBB color");
        range(errs, m, "cornerRadius", 0, 12); range(errs, m, "borderThickness", 0, 4);
        range(errs, m, "panelOpacity", 0.3, 1.0); range(errs, m, "animationSpeed", 0.25, 3.0);
        if (m.get("toggleStyle") instanceof String ts) {
            try { ToggleStyle.valueOf(ts); } catch (IllegalArgumentException e) { errs.add("theme.toggleStyle must be PILL, SQUARE or DOT"); }
        } else errs.add("theme.toggleStyle missing");
        return errs;
    }

    private static void range(List<String> errs, Map<String, Object> m, String k, double lo, double hi) {
        if (!(m.get(k) instanceof Number n) || n.doubleValue() < lo || n.doubleValue() > hi)
            errs.add("theme." + k + " must be between " + lo + " and " + hi);
    }

    /** Builds a theme from validated JSON, or returns null if validation fails. */
    public static Theme fromJson(Object section) {
        if (!validate(section).isEmpty()) return null;
        Map<String, Object> m = Json.map(section);
        Theme t = new Theme((String) m.get("name"),
            Setting.Color.parse((String) m.get("background")), Setting.Color.parse((String) m.get("panel")),
            Setting.Color.parse((String) m.get("panelAlt")), Setting.Color.parse((String) m.get("text")),
            Setting.Color.parse((String) m.get("textDim")), Setting.Color.parse((String) m.get("accent")),
            Setting.Color.parse((String) m.get("border")));
        t.cornerRadius = (int) Json.num(m.get("cornerRadius"), 4);
        t.borderThickness = (int) Json.num(m.get("borderThickness"), 1);
        t.panelOpacity = (float) Json.num(m.get("panelOpacity"), 0.92);
        t.animationSpeed = (float) Json.num(m.get("animationSpeed"), 1);
        t.toggleStyle = ToggleStyle.valueOf((String) m.get("toggleStyle"));
        t.blur = Json.bool(m.get("blur"), false);
        t.font = Json.str(m.get("font"), "default");
        t.backgroundImage = Json.str(m.get("backgroundImage"), "");
        return t;
    }
}
