package dev.nothearty.vexoro.themes;

import dev.nothearty.vexoro.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class ThemeManager {
    public static final String DEFAULT = "Dark";

    private final Map<String, Theme> builtIn = new LinkedHashMap<>();
    private final Map<String, Theme> custom = new LinkedHashMap<>();
    private Theme active;

    public ThemeManager() {
        add(new Theme("Dark",         0xFF0F0F12, 0xFF18181D, 0xFF202028, 0xFFEDEDF2, 0xFF8A8A96, 0xFF4F8CFF, 0xFF2A2A33));
        add(new Theme("Light",        0xFFF2F3F7, 0xFFFFFFFF, 0xFFE8EAF0, 0xFF16161A, 0xFF6A6D78, 0xFF2D6BFF, 0xFFCDD0DA));
        add(new Theme("Purple Neon",  0xFF0C0814, 0xFF150E22, 0xFF1D1330, 0xFFF1E9FF, 0xFF9B8BB8, 0xFFB35CFF, 0xFF3A2160));
        add(new Theme("Red & Black",  0xFF0B0B0B, 0xFF151212, 0xFF1E1818, 0xFFF3EDED, 0xFF9A8888, 0xFFE0303A, 0xFF3A1A1C));
        add(new Theme("Blue Neon",    0xFF060B14, 0xFF0B1424, 0xFF111D33, 0xFFE8F3FF, 0xFF7F96B5, 0xFF1FB6FF, 0xFF16345A));
        add(new Theme("Minimal Gray", 0xFF1B1B1B, 0xFF242424, 0xFF2D2D2D, 0xFFE6E6E6, 0xFF8C8C8C, 0xFFBFBFBF, 0xFF3A3A3A));
        active = builtIn.get(DEFAULT).copy(DEFAULT);
    }

    private void add(Theme t) { builtIn.put(t.name, t); }

    public Theme active() { return active; }
    public List<String> builtInNames() { return new ArrayList<>(builtIn.keySet()); }
    public List<String> customNames() { return new ArrayList<>(custom.keySet()); }
    public boolean isBuiltIn(String n) { return builtIn.containsKey(n); }

    /** Activates a copy so live edits never mutate a built-in theme. */
    public boolean select(String name) {
        Theme t = builtIn.containsKey(name) ? builtIn.get(name) : custom.get(name);
        if (t == null) return false;
        active = t.copy(t.name);
        return true;
    }

    public void setActive(Theme t) { active = t; }
    public void restoreDefault() { active = builtIn.get(DEFAULT).copy(DEFAULT); }

    public void setAccent(int rgb) { active.accent = 0xFF000000 | (rgb & 0xFFFFFF); }

    /** Saves the active theme as a custom theme (built-in names are reserved). */
    public String saveActiveAs(String name, Path dir) throws IOException {
        String clean = sanitize(name);
        if (clean == null) return "Theme name must be 1-40 letters, digits, spaces, '_' or '-'.";
        if (builtIn.containsKey(clean)) return "'" + clean + "' is a built-in theme name.";
        Theme t = active.copy(clean);
        custom.put(clean, t);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(clean + ".json"), Json.write(t.toJson()), StandardCharsets.UTF_8);
        active = t.copy(clean);
        return null;
    }

    public void loadCustomThemes(Path dir) {
        custom.clear();
        if (!Files.isDirectory(dir)) return;
        try (var s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s.filter(f -> f.toString().endsWith(".json"))::iterator) {
                try {
                    Theme t = Theme.fromJson(Json.parse(Files.readString(p, StandardCharsets.UTF_8)));
                    if (t != null && sanitize(t.name) != null && !builtIn.containsKey(t.name)) custom.put(t.name, t);
                } catch (Exception ignored) { /* skip unreadable theme file */ }
            }
        } catch (IOException ignored) { }
    }

    public static String sanitize(String n) {
        if (n == null) return null;
        n = n.trim();
        return n.matches("[A-Za-z0-9 _-]{1,40}") ? n : null;
    }
}
