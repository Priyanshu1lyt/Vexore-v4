package dev.nothearty.vexoro.modules;

import dev.nothearty.vexoro.util.Json;

import java.util.*;

public final class ModuleManager {
    private final Map<String, Module> modules = new LinkedHashMap<>();
    private final Set<String> panicSnapshot = new LinkedHashSet<>();
    private boolean panicked;

    public Module register(Module m) {
        if (modules.putIfAbsent(m.id, m) != null) throw new IllegalStateException("duplicate module id " + m.id);
        return m;
    }

    public Module get(String id) { return modules.get(id); }
    public Collection<Module> all() { return Collections.unmodifiableCollection(modules.values()); }

    public List<Module> byCategory(Module.Category c) {
        List<Module> out = new ArrayList<>();
        for (Module m : modules.values()) if (m.category == c) out.add(m);
        return out;
    }

    /** Categories that actually contain modules (so the sidebar never shows empty tabs). */
    public List<Module.Category> usedCategories() {
        List<Module.Category> out = new ArrayList<>();
        for (Module.Category c : Module.Category.values()) if (!byCategory(c).isEmpty()) out.add(c);
        return out;
    }

    /** Case-insensitive search over name and description; name matches rank first. */
    public List<Module> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return new ArrayList<>(modules.values());
        List<Module> starts = new ArrayList<>(), contains = new ArrayList<>(), desc = new ArrayList<>();
        for (Module m : modules.values()) {
            String n = m.name.toLowerCase(Locale.ROOT);
            if (n.startsWith(q)) starts.add(m);
            else if (n.contains(q)) contains.add(m);
            else if (m.description.toLowerCase(Locale.ROOT).contains(q)) desc.add(m);
        }
        starts.addAll(contains); starts.addAll(desc);
        return starts;
    }

    public List<Module> favorites() {
        List<Module> out = new ArrayList<>();
        for (Module m : modules.values()) if (m.isFavorite()) out.add(m);
        return out;
    }

    /** Most recently enabled modules, newest first. */
    public List<Module> recent(int limit) {
        List<Module> out = new ArrayList<>();
        for (Module m : modules.values()) if (m.lastUsed() > 0) out.add(m);
        out.sort((a, b) -> Long.compare(b.lastUsed(), a.lastUsed()));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /**
     * Panic: disable every enabled module, remembering which. Calling again restores them.
     * Client-side overlays only; this does not touch anything on a server.
     */
    public boolean togglePanic() {
        if (!panicked) {
            panicSnapshot.clear();
            for (Module m : modules.values()) if (m.isEnabled()) { panicSnapshot.add(m.id); m.setEnabled(false); }
            panicked = true;
        } else {
            for (String id : panicSnapshot) { Module m = modules.get(id); if (m != null) m.setEnabled(true); }
            panicSnapshot.clear();
            panicked = false;
        }
        return panicked;
    }
    public boolean isPanicked() { return panicked; }

    public void resetAll() {
        for (Module m : modules.values()) { m.resetSettings(); m.setEnabled(false); m.setFavorite(false); }
    }

    // ----- persistence -----
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Module mod : modules.values()) m.put(mod.id, mod.toJson());
        return m;
    }

    public static List<String> validate(Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        if (m == null) { errs.add("modules must be an object"); return errs; }
        for (var e : m.entrySet()) {
            Map<String, Object> mod = Json.map(e.getValue());
            if (mod == null) { errs.add("module '" + e.getKey() + "' must be an object"); continue; }
            if (mod.containsKey("enabled") && !(mod.get("enabled") instanceof Boolean))
                errs.add("module '" + e.getKey() + "'.enabled must be true/false");
            if (mod.containsKey("settings") && Json.map(mod.get("settings")) == null)
                errs.add("module '" + e.getKey() + "'.settings must be an object");
        }
        return errs;
    }

    /** Unknown module ids are ignored (forward compatibility). Returns count of rejected setting values. */
    public int fromJson(Object section) {
        Map<String, Object> m = Json.map(section);
        int rejected = 0;
        if (m == null) return 0;
        for (var e : m.entrySet()) {
            Module mod = modules.get(e.getKey());
            Map<String, Object> data = Json.map(e.getValue());
            if (mod != null && data != null) rejected += mod.fromJson(data);
        }
        return rejected;
    }
}
