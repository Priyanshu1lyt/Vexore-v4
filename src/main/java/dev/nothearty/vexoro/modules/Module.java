package dev.nothearty.vexoro.modules;

import dev.nothearty.vexoro.util.Json;

import java.util.*;

/** A toggleable client feature. Holds state + settings only; rendering/behaviour lives in the client layer. */
public class Module {
    public enum Category {
        COMBAT("Combat"), MOVEMENT("Movement"), VISUAL("Visual"), PLAYER("Player"), HUD("HUD");
        public final String label;
        Category(String l) { label = l; }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Category category;
    /** Non-null when this module is drawn by a HUD element with this id. */
    public final String hudId;

    private boolean enabled;
    private boolean favorite;
    private long lastUsedMillis;
    private final List<Setting<?>> settings = new ArrayList<>();
    private Runnable onEnable = () -> {}, onDisable = () -> {};

    public Module(String id, String name, String description, Category category, String hudId) {
        this.id = id; this.name = name; this.description = description;
        this.category = category; this.hudId = hudId;
    }

    public <S extends Setting<?>> S add(S s) { settings.add(s); return s; }
    public List<Setting<?>> settings() { return Collections.unmodifiableList(settings); }
    public Setting<?> setting(String settingId) {
        for (Setting<?> s : settings) if (s.id.equals(settingId)) return s;
        return null;
    }
    public Setting.Bool bool(String id) { return (Setting.Bool) setting(id); }
    public Setting.Num num(String id) { return (Setting.Num) setting(id); }
    public Setting.Mode mode(String id) { return (Setting.Mode) setting(id); }
    public Setting.Color color(String id) { return (Setting.Color) setting(id); }

    public Module hooks(Runnable enable, Runnable disable) { onEnable = enable; onDisable = disable; return this; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean v) {
        if (v == enabled) return;
        enabled = v;
        if (v) lastUsedMillis = System.currentTimeMillis();
        try { (v ? onEnable : onDisable).run(); } catch (RuntimeException e) { /* a hook must never break toggling */ }
    }
    public void toggle() { setEnabled(!enabled); }

    public boolean isFavorite() { return favorite; }
    public void setFavorite(boolean f) { favorite = f; }
    public long lastUsed() { return lastUsedMillis; }
    void setLastUsed(long t) { lastUsedMillis = t; }

    public void resetSettings() { for (Setting<?> s : settings) s.reset(); }

    // ----- persistence -----
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("favorite", favorite);
        m.put("lastUsed", (double) lastUsedMillis);
        Map<String, Object> st = new LinkedHashMap<>();
        for (Setting<?> s : settings) st.put(s.id, s.toJson());
        m.put("settings", st);
        return m;
    }

    /** Lenient load: invalid individual values are skipped. Returns number of rejected values. */
    public int fromJson(Map<String, Object> m) {
        int rejected = 0;
        setEnabled(Json.bool(m.get("enabled"), false));
        favorite = Json.bool(m.get("favorite"), false);
        lastUsedMillis = (long) Json.num(m.get("lastUsed"), 0);
        Map<String, Object> st = Json.map(m.get("settings"));
        if (st != null) for (var e : st.entrySet()) {
            Setting<?> s = setting(e.getKey());
            if (s != null && !s.fromJson(e.getValue())) rejected++;
        }
        return rejected;
    }
}
