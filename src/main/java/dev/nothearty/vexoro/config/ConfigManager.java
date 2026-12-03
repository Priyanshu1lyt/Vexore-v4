package dev.nothearty.vexoro.config;

import dev.nothearty.vexoro.Core;
import dev.nothearty.vexoro.hud.HudManager;
import dev.nothearty.vexoro.keybinds.KeybindManager;
import dev.nothearty.vexoro.modules.ModuleManager;
import dev.nothearty.vexoro.themes.Theme;
import dev.nothearty.vexoro.themes.ThemeManager;
import dev.nothearty.vexoro.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;

/**
 * Profile storage. Layout on disk (under the config root, e.g. config/vexoro/):
 *   client.json            -> {"activeProfile": "..."}
 *   profiles/NAME.json     -> one profile (modules, keybinds, theme, hud layouts, settings)
 *   backups/NAME-TS.json   -> rolling backups taken before every overwrite
 *   themes/NAME.json       -> saved custom themes
 */
public final class ConfigManager {
    public static final int FORMAT = 1;
    public static final String DEFAULT_PROFILE = "Default";
    public static final long MAX_IMPORT_BYTES = 1_048_576;
    private static final int MAX_BACKUPS = 5;
    private static final long AUTOSAVE_INTERVAL_MS = 5_000;

    public record LoadResult(boolean ok, boolean recovered, String message) {}
    public record Preview(String name, boolean valid, int enabledModules, int totalModules, String theme, String layout, String error) {}

    private final Path root, profilesDir, backupsDir, themesDir;
    private final Core core;
    private final LongSupplier clock;
    private String activeProfile = DEFAULT_PROFILE;
    private boolean dirty;
    private long lastSave;
    private long uniq;

    public ConfigManager(Path root, Core core) { this(root, core, System::currentTimeMillis); }

    public ConfigManager(Path root, Core core, LongSupplier clock) {
        this.root = root; this.core = core; this.clock = clock;
        profilesDir = root.resolve("profiles"); backupsDir = root.resolve("backups"); themesDir = root.resolve("themes");
    }

    public Path themesDir() { return themesDir; }
    public String activeProfile() { return activeProfile; }

    // ------------------------------------------------------------------ startup
    /** Loads client.json + active profile. Never throws: problems are reported in the result. */
    public LoadResult init() {
        try {
            Files.createDirectories(profilesDir); Files.createDirectories(backupsDir); Files.createDirectories(themesDir);
        } catch (IOException e) { return new LoadResult(false, false, "Cannot create config folders: " + e.getMessage()); }
        core.themes.loadCustomThemes(themesDir);
        Path cj = root.resolve("client.json");
        if (Files.exists(cj)) {
            try {
                Map<String, Object> m = Json.map(Json.parse(Files.readString(cj, StandardCharsets.UTF_8)));
                String a = m == null ? null : Json.str(m.get("activeProfile"), null);
                if (a != null && ThemeManager.sanitize(a) != null) activeProfile = a;
            } catch (Exception ignored) { /* fall back to Default */ }
        }
        if (!Files.exists(profilePath(activeProfile))) {
            if (!listProfiles().contains(activeProfile)) activeProfile = listProfiles().isEmpty() ? DEFAULT_PROFILE : listProfiles().get(0);
            if (!Files.exists(profilePath(activeProfile))) { saveProfile(activeProfile); return new LoadResult(true, false, "Created default profile."); }
        }
        return loadProfile(activeProfile);
    }

    // ------------------------------------------------------------------ snapshot / validate / apply
    public Map<String, Object> snapshot(String profileName) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("format", FORMAT); d.put("client", Core.NAME + " " + Core.VERSION); d.put("name", profileName);
        d.put("settings", core.settings.toJson());
        d.put("modules", core.modules.toJson());
        d.put("keybinds", core.keybinds.toJson());
        d.put("theme", core.themes.active().toJson());
        d.put("hud", core.hud.toJson());
        return d;
    }

    /** Full structural validation of a profile document. Empty list means valid. */
    public static List<String> validate(Object doc) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(doc);
        if (m == null) { errs.add("Profile file must be a JSON object."); return errs; }
        if (!(m.get("format") instanceof Number f) || f.intValue() != FORMAT)
            errs.add("Unsupported or missing format version (expected " + FORMAT + ").");
        if (!(m.get("name") instanceof String n) || ThemeManager.sanitize(n) == null) errs.add("Profile name missing or invalid.");
        for (String k : new String[]{"settings", "modules", "keybinds", "theme", "hud"})
            if (!m.containsKey(k)) errs.add("Missing section: " + k);
        if (!errs.isEmpty()) return errs;
        errs.addAll(ClientSettings.validate(m.get("settings")));
        errs.addAll(ModuleManager.validate(m.get("modules")));
        errs.addAll(KeybindManager.validate(m.get("keybinds")));
        errs.addAll(Theme.validate(m.get("theme")));
        errs.addAll(HudManager.validate(m.get("hud")));
        return errs;
    }

    /** Applies an already-validated document to the live client state. */
    private void apply(Map<String, Object> m) {
        core.settings.fromJson(m.get("settings"));
        core.modules.resetAll();
        core.modules.fromJson(m.get("modules"));
        core.keybinds.resetAll();
        core.keybinds.fromJson(m.get("keybinds"));
        Theme t = Theme.fromJson(m.get("theme"));
        if (t != null) core.themes.setActive(t);
        core.hud.fromJson(m.get("hud"));
    }

    // ------------------------------------------------------------------ save / load
    public Path profilePath(String name) { return profilesDir.resolve(name + ".json"); }

    public List<String> listProfiles() {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(profilesDir)) return out;
        try (var s = Files.list(profilesDir)) {
            s.map(p -> p.getFileName().toString()).filter(f -> f.endsWith(".json"))
                .map(f -> f.substring(0, f.length() - 5)).filter(n -> ThemeManager.sanitize(n) != null)
                .sorted(String.CASE_INSENSITIVE_ORDER).forEach(out::add);
        } catch (IOException ignored) { }
        return out;
    }

    /** Saves live state to the named profile (taking a backup of the previous file). Returns error or null. */
    public String saveProfile(String name) {
        String n = ThemeManager.sanitize(name);
        if (n == null) return "Invalid profile name.";
        try {
            Files.createDirectories(profilesDir);
            Path target = profilePath(n);
            if (Files.exists(target)) backup(n, target);
            writeAtomic(target, Json.write(snapshot(n)));
            activeProfile = n;
            writeAtomic(root.resolve("client.json"), Json.write(Map.of("activeProfile", n)));
            dirty = false; lastSave = clock.getAsLong();
            return null;
        } catch (IOException e) { return "Could not save profile: " + e.getMessage(); }
    }

    /** Loads a profile. On corruption the bad file is quarantined and the newest valid backup is restored. */
    public LoadResult loadProfile(String name) {
        String n = ThemeManager.sanitize(name);
        if (n == null) return new LoadResult(false, false, "Invalid profile name.");
        Path p = profilePath(n);
        if (!Files.exists(p)) return new LoadResult(false, false, "Profile '" + n + "' does not exist.");
        String problem;
        try {
            Object doc = Json.parse(Files.readString(p, StandardCharsets.UTF_8));
            List<String> errs = validate(doc);
            if (errs.isEmpty()) { apply(Json.map(doc)); activeProfile = n; writeActive(); dirty = false; return new LoadResult(true, false, "Loaded profile '" + n + "'."); }
            problem = errs.get(0) + (errs.size() > 1 ? " (+" + (errs.size() - 1) + " more)" : "");
        } catch (Exception e) { problem = "Unreadable file: " + e.getMessage(); }
        return recover(n, p, problem);
    }

    private LoadResult recover(String n, Path bad, String problem) {
        try { Files.move(bad, bad.resolveSibling(n + ".corrupt-" + stamp() + ".json")); } catch (IOException ignored) { }
        for (Path b : backupsFor(n)) {
            try {
                Object doc = Json.parse(Files.readString(b, StandardCharsets.UTF_8));
                if (validate(doc).isEmpty()) {
                    apply(Json.map(doc)); activeProfile = n;
                    saveProfile(n);
                    return new LoadResult(true, true, "Profile '" + n + "' was invalid (" + problem + "). Restored from backup " + b.getFileName() + ".");
                }
            } catch (Exception ignored) { /* try the next backup */ }
        }
        core.resetAll(); activeProfile = n; saveProfile(n);
        return new LoadResult(true, true, "Profile '" + n + "' was invalid (" + problem + ") and no valid backup existed. Defaults restored.");
    }

    // ------------------------------------------------------------------ profile management
    public String createProfile(String name) {
        String n = ThemeManager.sanitize(name);
        if (n == null) return "Profile name must be 1-40 letters, digits, spaces, '_' or '-'.";
        if (Files.exists(profilePath(n))) return "Profile '" + n + "' already exists.";
        core.resetAll();
        return saveProfile(n);
    }

    public String duplicateProfile(String src, String dst) {
        String d = ThemeManager.sanitize(dst);
        if (d == null) return "Invalid profile name.";
        if (!Files.exists(profilePath(src))) return "No such profile: " + src;
        if (Files.exists(profilePath(d))) return "Profile '" + d + "' already exists.";
        try {
            Object doc = Json.parse(Files.readString(profilePath(src), StandardCharsets.UTF_8));
            if (!validate(doc).isEmpty()) return "Source profile is invalid and cannot be duplicated.";
            Map<String, Object> m = Json.map(doc); m.put("name", d);
            writeAtomic(profilePath(d), Json.write(m));
            return null;
        } catch (Exception e) { return "Could not duplicate: " + e.getMessage(); }
    }

    public String renameProfile(String old, String neu) {
        String n = ThemeManager.sanitize(neu);
        if (n == null) return "Invalid profile name.";
        if (!Files.exists(profilePath(old))) return "No such profile: " + old;
        if (Files.exists(profilePath(n))) return "Profile '" + n + "' already exists.";
        try {
            Object doc = Json.parse(Files.readString(profilePath(old), StandardCharsets.UTF_8));
            Map<String, Object> m = Json.map(doc);
            if (m == null) return "Profile file is invalid.";
            m.put("name", n);
            writeAtomic(profilePath(n), Json.write(m));
            Files.delete(profilePath(old));
            if (activeProfile.equals(old)) { activeProfile = n; writeActive(); }
            return null;
        } catch (Exception e) { return "Could not rename: " + e.getMessage(); }
    }

    public String deleteProfile(String name) {
        if (!Files.exists(profilePath(name))) return "No such profile.";
        if (listProfiles().size() <= 1) return "Cannot delete the only profile.";
        if (name.equals(activeProfile)) return "Switch to another profile before deleting the active one.";
        try { Files.delete(profilePath(name)); return null; } catch (IOException e) { return "Could not delete: " + e.getMessage(); }
    }

    /** Read-only summary of a stored profile without applying it. */
    public Preview preview(String name) {
        try {
            Object doc = Json.parse(Files.readString(profilePath(name), StandardCharsets.UTF_8));
            List<String> errs = validate(doc);
            if (!errs.isEmpty()) return new Preview(name, false, 0, 0, "?", "?", errs.get(0));
            Map<String, Object> m = Json.map(doc);
            int on = 0, total = 0;
            for (Object o : Json.map(m.get("modules")).values()) { total++; if (Json.bool(Json.map(o).get("enabled"), false)) on++; }
            return new Preview(name, true, on, total, Json.str(Json.map(m.get("theme")).get("name"), "?"),
                Json.str(Json.map(m.get("hud")).get("active"), "?"), null);
        } catch (Exception e) { return new Preview(name, false, 0, 0, "?", "?", e.getMessage()); }
    }

    // ------------------------------------------------------------------ import / export
    /** Exports a stored profile to any path. Returns error or null. */
    public String exportProfile(String name, Path target) {
        if (!Files.exists(profilePath(name))) return "No such profile: " + name;
        try { Files.copy(profilePath(name), target, StandardCopyOption.REPLACE_EXISTING); return null; }
        catch (IOException e) { return "Could not export: " + e.getMessage(); }
    }

    /** Validates then imports a file as a new profile. Returns the list of problems (empty on success). */
    public List<String> importProfile(Path source, String asName) {
        List<String> errs = new ArrayList<>();
        try {
            if (Files.size(source) > MAX_IMPORT_BYTES) { errs.add("File is larger than 1 MB; refusing to import."); return errs; }
            Object doc = Json.parse(Files.readString(source, StandardCharsets.UTF_8));
            errs.addAll(validate(doc));
            if (!errs.isEmpty()) return errs;
            Map<String, Object> m = Json.map(doc);
            String n = ThemeManager.sanitize(asName != null ? asName : (String) m.get("name"));
            if (n == null) { errs.add("Invalid profile name."); return errs; }
            if (Files.exists(profilePath(n))) { errs.add("Profile '" + n + "' already exists. Choose a different name."); return errs; }
            m.put("name", n);
            writeAtomic(profilePath(n), Json.write(m));
        } catch (Json.JsonException e) { errs.add("Not valid JSON: " + e.getMessage()); }
        catch (IOException e) { errs.add("Could not read file: " + e.getMessage()); }
        return errs;
    }

    // ------------------------------------------------------------------ autosave / reset
    public void markDirty() { dirty = true; }
    public boolean isDirty() { return dirty; }

    /** Call about once per second. Saves when dirty, autosave is on, and the debounce interval elapsed. */
    public boolean tickAutoSave() {
        if (!dirty || !core.settings.autoSave) return false;
        if (clock.getAsLong() - lastSave < AUTOSAVE_INTERVAL_MS) return false;
        return saveProfile(activeProfile) == null;
    }

    /** Resets live state to defaults and overwrites the active profile (a backup is kept). */
    public String resetSettings() { core.resetAll(); return saveProfile(activeProfile); }

    // ------------------------------------------------------------------ helpers
    private void writeActive() { try { writeAtomic(root.resolve("client.json"), Json.write(Map.of("activeProfile", activeProfile))); } catch (IOException ignored) { } }

    private String stamp() { return clock.getAsLong() + "-" + (uniq++); }

    private void backup(String n, Path src) throws IOException {
        Files.createDirectories(backupsDir);
        Files.copy(src, backupsDir.resolve(n + "-" + stamp() + ".json"), StandardCopyOption.REPLACE_EXISTING);
        List<Path> all = backupsFor(n);
        for (int i = MAX_BACKUPS; i < all.size(); i++) Files.deleteIfExists(all.get(i));
    }

    /** Backups for a profile, newest first (by file modification time then name). */
    public List<Path> backupsFor(String n) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(backupsDir)) return out;
        try (var s = Files.list(backupsDir)) {
            s.filter(p -> p.getFileName().toString().startsWith(n + "-") && p.toString().endsWith(".json")
                    && p.getFileName().toString().substring(n.length() + 1).matches("\\d+-\\d+\\.json"))
                .forEach(out::add);
        } catch (IOException ignored) { }
        out.sort(Comparator.comparingLong((Path p) -> stampOf(p, n)).reversed());
        return out;
    }

    private static long stampOf(Path p, String n) {
        String f = p.getFileName().toString().substring(n.length() + 1);
        String[] parts = f.substring(0, f.length() - 5).split("-");
        return Long.parseLong(parts[0]) * 1000 + Long.parseLong(parts[1]);
    }

    private static void writeAtomic(Path target, String content) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING); }
    }
}
