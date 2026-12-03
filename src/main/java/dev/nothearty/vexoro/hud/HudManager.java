package dev.nothearty.vexoro.hud;

import dev.nothearty.vexoro.themes.ThemeManager;
import dev.nothearty.vexoro.util.Json;

import java.util.*;

/** Owns the saved HUD layouts and the global HUD visibility flag. */
public final class HudManager {
    public static final String DEFAULT_LAYOUT = "Default";

    private final Map<String, HudLayout> layouts = new LinkedHashMap<>();
    private String activeName = DEFAULT_LAYOUT;
    private boolean hudVisible = true;

    public HudManager() { layouts.put(DEFAULT_LAYOUT, new HudLayout(DEFAULT_LAYOUT)); }

    public HudLayout active() { return layouts.get(activeName); }
    public String activeName() { return activeName; }
    public List<String> layoutNames() { return new ArrayList<>(layouts.keySet()); }
    public boolean isHudVisible() { return hudVisible; }
    public void setHudVisible(boolean v) { hudVisible = v; }
    public void toggleHudVisible() { hudVisible = !hudVisible; }

    /** Returns an error message, or null on success. */
    public String create(String name) {
        String n = ThemeManager.sanitize(name);
        if (n == null) return "Layout name must be 1-40 letters, digits, spaces, '_' or '-'.";
        if (layouts.containsKey(n)) return "A layout named '" + n + "' already exists.";
        layouts.put(n, new HudLayout(n)); activeName = n;
        return null;
    }

    public String duplicate(String src, String name) {
        String n = ThemeManager.sanitize(name);
        if (n == null) return "Invalid layout name.";
        if (!layouts.containsKey(src)) return "No such layout: " + src;
        if (layouts.containsKey(n)) return "A layout named '" + n + "' already exists.";
        layouts.put(n, layouts.get(src).copy(n)); activeName = n;
        return null;
    }

    public String delete(String name) {
        if (!layouts.containsKey(name)) return "No such layout.";
        if (layouts.size() == 1) return "Cannot delete the only layout.";
        layouts.remove(name);
        if (activeName.equals(name)) activeName = layouts.keySet().iterator().next();
        return null;
    }

    public boolean select(String name) {
        if (!layouts.containsKey(name)) return false;
        activeName = name; return true;
    }

    public void resetActive() { active().resetToDefaults(); }

    // ----- alignment guides -----
    public record Rect(int x, int y, int w, int h) {
        int cx() { return x + w / 2; }
        int right() { return x + w; }
        int cy() { return y + h / 2; }
        int bottom() { return y + h; }
    }

    /** dx/dy are corrections to apply to the moving rect; guideXs/guideYs are the lines to draw. */
    public record GuideResult(int dx, int dy, List<Integer> guideXs, List<Integer> guideYs) {}

    public static GuideResult guides(Rect moving, List<Rect> others, int screenW, int screenH, int threshold) {
        List<Integer> tx = new ArrayList<>(List.of(0, screenW / 2, screenW));
        List<Integer> ty = new ArrayList<>(List.of(0, screenH / 2, screenH));
        for (Rect o : others) {
            tx.add(o.x()); tx.add(o.cx()); tx.add(o.right());
            ty.add(o.y()); ty.add(o.cy()); ty.add(o.bottom());
        }
        int[] mx = {moving.x(), moving.cx(), moving.right()};
        int[] my = {moving.y(), moving.cy(), moving.bottom()};
        int dx = 0, dy = 0, bestX = threshold + 1, bestY = threshold + 1;
        Integer lineX = null, lineY = null;
        for (int m : mx) for (int t : tx) { int d = t - m; if (Math.abs(d) < bestX) { bestX = Math.abs(d); dx = d; lineX = t; } }
        for (int m : my) for (int t : ty) { int d = t - m; if (Math.abs(d) < bestY) { bestY = Math.abs(d); dy = d; lineY = t; } }
        List<Integer> gx = new ArrayList<>(), gy = new ArrayList<>();
        if (bestX <= threshold && lineX != null) gx.add(lineX); else dx = 0;
        if (bestY <= threshold && lineY != null) gy.add(lineY); else dy = 0;
        return new GuideResult(dx, dy, gx, gy);
    }

    // ----- persistence -----
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("active", activeName); m.put("visible", hudVisible);
        Map<String, Object> ls = new LinkedHashMap<>();
        for (var e : layouts.entrySet()) ls.put(e.getKey(), e.getValue().toJson());
        m.put("layouts", ls);
        return m;
    }

    public static List<String> validate(Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        if (m == null) { errs.add("hud must be an object"); return errs; }
        Map<String, Object> ls = Json.map(m.get("layouts"));
        if (ls == null || ls.isEmpty()) { errs.add("hud.layouts must contain at least one layout"); return errs; }
        for (var e : ls.entrySet()) {
            if (ThemeManager.sanitize(e.getKey()) == null) errs.add("hud layout name '" + e.getKey() + "' is invalid");
            errs.addAll(HudLayout.validate(e.getKey(), e.getValue()));
        }
        return errs;
    }

    /** Replaces all layouts from validated JSON. No-op (returns false) if validation fails. */
    public boolean fromJson(Object section) {
        if (!validate(section).isEmpty()) return false;
        Map<String, Object> m = Json.map(section);
        layouts.clear();
        for (var e : Json.map(m.get("layouts")).entrySet()) layouts.put(e.getKey(), HudLayout.fromJson(e.getKey(), e.getValue()));
        String a = Json.str(m.get("active"), "");
        activeName = layouts.containsKey(a) ? a : layouts.keySet().iterator().next();
        hudVisible = Json.bool(m.get("visible"), true);
        return true;
    }
}
