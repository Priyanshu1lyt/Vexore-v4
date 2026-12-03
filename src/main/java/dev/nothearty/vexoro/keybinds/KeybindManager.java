package dev.nothearty.vexoro.keybinds;

import dev.nothearty.vexoro.util.Json;

import java.util.*;
import java.util.function.IntFunction;

/**
 * Maps action ids ("gui", "panic", "hud_editor", ...) to key combinations.
 * Binding never silently steals a key: {@link #bind} reports conflicts so the UI can explain them.
 */
public final class KeybindManager {
    public static final String GUI = "gui", HUD_EDITOR = "hud_editor", TOGGLE_HUD = "toggle_hud",
        PANIC = "panic", TOGGLE_SPRINT = "toggle_sprint";

    public record Action(String id, String label, Keybind defaultBind) {}

    public record BindResult(boolean applied, List<String> conflictingActions, String message) {}

    private final Map<String, Action> actions = new LinkedHashMap<>();
    private final Map<String, Keybind> binds = new LinkedHashMap<>();

    public KeybindManager() {
        register(GUI, "Open Click GUI", new Keybind(Keybind.KEY_RIGHT_SHIFT, 0));
        register(HUD_EDITOR, "Open HUD Editor", Keybind.NONE);
        register(TOGGLE_SPRINT, "Toggle Sprint", Keybind.NONE);
        register(TOGGLE_HUD, "Toggle HUD", Keybind.NONE);
        register(PANIC, "Panic (disable overlays)", Keybind.NONE);
    }

    public void register(String id, String label, Keybind def) {
        actions.put(id, new Action(id, label, def));
        binds.putIfAbsent(id, def);
    }

    public Collection<Action> actions() { return Collections.unmodifiableCollection(actions.values()); }
    public Keybind get(String id) { return binds.getOrDefault(id, Keybind.NONE); }
    public String label(String id) { Action a = actions.get(id); return a == null ? id : a.label(); }

    /** Other actions using exactly this key+modifiers (ignores NONE). */
    public List<String> conflicts(String id, Keybind kb) {
        List<String> out = new ArrayList<>();
        if (!kb.isBound()) return out;
        for (var e : binds.entrySet())
            if (!e.getKey().equals(id) && e.getValue().equals(kb)) out.add(e.getKey());
        return out;
    }

    /** Human-readable conflict explanation, or null when there is none. */
    public String explainConflict(String id, Keybind kb, IntFunction<String> names) {
        List<String> c = conflicts(id, kb);
        if (c.isEmpty()) return null;
        StringBuilder b = new StringBuilder(kb.describe(names)).append(" is already used by ");
        for (int i = 0; i < c.size(); i++) { if (i > 0) b.append(", "); b.append(label(c.get(i))); }
        return b.append(". Choose another key, or replace the existing binding.").toString();
    }

    /** Bind without overriding others. If conflicts exist nothing changes and the result explains why. */
    public BindResult bind(String id, Keybind kb, IntFunction<String> names) {
        if (!actions.containsKey(id)) return new BindResult(false, List.of(), "Unknown action: " + id);
        String why = explainConflict(id, kb, names);
        if (why != null) return new BindResult(false, conflicts(id, kb), why);
        binds.put(id, kb);
        return new BindResult(true, List.of(), "Bound " + label(id) + " to " + kb.describe(names));
    }

    /** Bind and clear any conflicting actions (explicit user confirmation path). */
    public BindResult bindReplacing(String id, Keybind kb, IntFunction<String> names) {
        List<String> c = conflicts(id, kb);
        for (String other : c) binds.put(other, Keybind.NONE);
        binds.put(id, kb);
        return new BindResult(true, c, "Bound " + label(id) + " to " + kb.describe(names)
            + (c.isEmpty() ? "" : " (cleared " + c.size() + " conflicting binding(s))"));
    }

    public void clear(String id) { if (actions.containsKey(id)) binds.put(id, Keybind.NONE); }
    public void reset(String id) { Action a = actions.get(id); if (a != null) binds.put(id, a.defaultBind()); }
    public void resetAll() { for (Action a : actions.values()) binds.put(a.id(), a.defaultBind()); }

    /** Action ids triggered by this exact key+modifier combination. */
    public List<String> match(int key, int mods) {
        Keybind kb = new Keybind(key, mods);
        List<String> out = new ArrayList<>();
        for (var e : binds.entrySet()) if (e.getValue().equals(kb)) out.add(e.getKey());
        return out;
    }

    // ----- persistence -----
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        for (var e : binds.entrySet()) {
            Map<String, Object> k = new LinkedHashMap<>();
            k.put("key", e.getValue().key()); k.put("mods", e.getValue().mods());
            m.put(e.getKey(), k);
        }
        return m;
    }

    /** Returns validation errors for a "keybinds" JSON section. */
    public static List<String> validate(Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        if (m == null) { errs.add("keybinds must be an object"); return errs; }
        for (var e : m.entrySet()) {
            Map<String, Object> k = Json.map(e.getValue());
            if (k == null || !(k.get("key") instanceof Number key) || !(k.get("mods") instanceof Number mods)) {
                errs.add("keybind '" + e.getKey() + "' needs numeric key and mods"); continue;
            }
            if (key.intValue() < -1 || key.intValue() > 400) errs.add("keybind '" + e.getKey() + "' key out of range");
            if (mods.intValue() < 0 || mods.intValue() > 15) errs.add("keybind '" + e.getKey() + "' mods out of range");
        }
        return errs;
    }

    public void fromJson(Object section) {
        Map<String, Object> m = Json.map(section);
        if (m == null) return;
        for (var e : m.entrySet()) {
            Map<String, Object> k = Json.map(e.getValue());
            if (k == null || !actions.containsKey(e.getKey())) continue;
            try { binds.put(e.getKey(), new Keybind((int) Json.num(k.get("key"), -1), (int) Json.num(k.get("mods"), 0))); }
            catch (IllegalArgumentException ignored) { /* keep existing */ }
        }
    }
}
