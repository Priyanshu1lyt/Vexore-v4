package dev.nothearty.vexoro.client;

import dev.nothearty.vexoro.Core;
import dev.nothearty.vexoro.config.ClientSettings;
import dev.nothearty.vexoro.config.ConfigManager;
import dev.nothearty.vexoro.keybinds.Keybind;
import dev.nothearty.vexoro.keybinds.KeybindManager;
import dev.nothearty.vexoro.modules.Module;
import dev.nothearty.vexoro.modules.Setting;
import dev.nothearty.vexoro.themes.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.nio.file.Path;
import java.util.*;
import java.util.function.*;

/**
 * Compact dark Click GUI (original design, Vape-V4-inspired layout: left sidebar, search, module cards).
 * All state it edits lives in {@link Core}; this class only draws and routes input.
 * Mouse events cover Android touch too (launchers emulate touch as mouse); on-device behaviour is untested.
 * Not yet compiled against 1.21.11 (see TODO.md).
 */
public final class ClickGuiScreen extends VScreen {
    // ---- tabs ----
    private record Tab(String label, String kind, Module.Category cat) {}
    private final List<Tab> tabs = new ArrayList<>();

    // ---- rows ----
    private abstract static class Row {
        int h; String tip = "";
        abstract void draw(Gfx g, ClickGuiScreen s, int x, int y, int w, boolean hover);
        void click(ClickGuiScreen s, int mx, int x, int w, int button) {}
        void drag(ClickGuiScreen s, int mx, int x, int w) {}
    }
    private record Placed(Row row, int y) {}

    private final Screen parent;
    private final Core core = VexoroClient.core();
    private int tab = 0;
    private final StringBuilder search = new StringBuilder();
    private float scroll, maxScroll;
    private final Set<String> expanded = new HashSet<>();
    private final Map<String, Float> anim = new HashMap<>();
    private long lastNanos = System.nanoTime();
    private String captureAction, status = "", pendingReplaceAction; private Keybind pendingReplaceBind;
    private long statusUntil;
    private int selected;                       // keyboard-selected module row index
    private Row dragRow; private int dragX, dragW;
    // geometry of the last frame (ui space)
    private int px, py, pw, ph, sidebarW = 86, contentX, contentW, listY, listH;
    private float s = 1f;
    private final List<Placed> placed = new ArrayList<>();
    private final List<Module> visibleModules = new ArrayList<>();

    public ClickGuiScreen(Screen parent) {
        super("VEXORO V4");
        this.parent = parent;
        for (Module.Category c : core.modules.usedCategories()) tabs.add(new Tab(c.label, "cat", c));
        tabs.add(new Tab("Favorites", "fav", null)); tabs.add(new Tab("Recent", "recent", null));
        tabs.add(new Tab("Config", "config", null)); tabs.add(new Tab("Keybinds", "keys", null)); tabs.add(new Tab("Diagnostics", "diag", null));
    }

    @Override public void close() { VexoroClient.changed(); MinecraftClient.getInstance().setScreen(parent); }

    // ================================================================== drawing
    @Override protected void draw(Gfx g, int mouseX, int mouseY, float delta) {
        Theme t = core.themes.active();
        ClientSettings cs = core.settings;
        long now = System.nanoTime(); float dt = Math.min(0.1f, (now - lastNanos) / 1e9f); lastNanos = now;
        float animK = cs.animFactor(t.animationSpeed);

        s = Math.min(cs.guiScale, Math.min(width / 320f, height / 220f));
        int sw = (int) (width / s), sh = (int) (height / s);
        pw = Math.min(460, sw - 8); ph = Math.min(300, sh - 8);
        px = (sw - pw) / 2; py = (sh - ph) / 2;
        contentX = px + sidebarW; contentW = pw - sidebarW;
        int mx = (int) (mouseX / s), my = (int) (mouseY / s);

        g.pushScale(0, 0, s);
        g.rect(0, 0, sw, sh, 0x66000000);                                      // dim world behind
        g.rrect(px, py, pw, ph, t.cornerRadius, t.border);                     // border as outer shape
        int b = t.borderThickness;
        g.rrect(px + b, py + b, pw - 2 * b, ph - 2 * b, Math.max(0, t.cornerRadius - b), t.panelWithOpacity());
        g.rect(px + b, py + b, sidebarW - b, ph - 2 * b, Theme.withAlpha(t.panelAlt, t.panelOpacity));

        drawSidebar(g, t, mx, my);
        drawSearch(g, t);
        drawList(g, t, mx, my, dt, animK);
        drawStatus(g, t, mx, my);
        g.pop();
    }

    private void drawSidebar(Gfx g, Theme t, int mx, int my) {
        g.text("VEXORO", px + 10, py + 10, t.accent, true);
        g.text("V4  " + Core.VERSION, px + 10, py + 21, t.textDim, false);
        int rh = core.settings.compactLayout ? 15 : 20, y = py + 40;
        for (int i = 0; i < tabs.size(); i++) {
            boolean sel = i == tab && search.length() == 0, hov = mx >= px && mx < px + sidebarW && my >= y && my < y + rh;
            if (sel) { g.rect(px + 2, y, 2, rh, t.accent); g.rect(px + 4, y, sidebarW - 6, rh, Theme.withAlpha(t.accent, 0.15f)); }
            else if (hov) g.rect(px + 4, y, sidebarW - 6, rh, Theme.withAlpha(t.text, 0.06f));
            g.text(tabs.get(i).label, px + 12, y + (rh - 8) / 2, sel ? t.text : t.textDim, false);
            y += rh;
        }
    }

    private void drawSearch(Gfx g, Theme t) {
        int x = contentX + 8, y = py + 8, w = contentW - 16;
        g.rrect(x, y, w, 16, Math.min(t.cornerRadius, 4), t.background);
        String shown = search.length() == 0 ? "Search modules..." : search.toString();
        g.text(shown + (search.length() > 0 && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : ""), x + 6, y + 4, search.length() == 0 ? t.textDim : t.text, false);
        listY = y + 22; listH = py + ph - listY - 16;
    }

    private void drawList(Gfx g, Theme t, int mx, int my, float dt, float animK) {
        buildRows();
        int total = 0;
        for (Placed p : placed) total += p.row.h;
        maxScroll = Math.max(0, total - listH);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        int x = contentX + 8, w = contentW - 16;
        g.clip(contentX, listY, contentW, listH);
        int y = listY - (int) scroll;
        List<Placed> relaid = new ArrayList<>();
        for (Placed p : placed) {
            relaid.add(new Placed(p.row, y));
            if (y + p.row.h >= listY && y <= listY + listH) {
                boolean hov = mx >= x && mx < x + w && my >= Math.max(y, listY) && my < Math.min(y + p.row.h, listY + listH);
                if (hov) hoverTip = p.row.tip;
                p.row.draw(g, this, x, y, w, hov);
            }
            y += p.row.h;
        }
        placed.clear(); placed.addAll(relaid);
        g.unclip();
        if (maxScroll > 0) {                                                   // scrollbar
            int bh = Math.max(12, (int) (listH * (listH / (float) total)));
            int by = listY + (int) ((listH - bh) * (scroll / maxScroll));
            g.rect(contentX + contentW - 4, by, 2, bh, Theme.withAlpha(t.textDim, 0.6f));
        }
        for (var e : new ArrayList<>(anim.entrySet())) {                       // ease animated values
            float target = animTargets.getOrDefault(e.getKey(), 0f);
            e.setValue(animK <= 0 ? target : e.getValue() + (target - e.getValue()) * Math.min(1f, dt * 14f * animK));
        }
    }

    private String hoverTip = "";
    private final Map<String, Float> animTargets = new HashMap<>();

    private void drawStatus(Gfx g, Theme t, int mx, int my) {
        int y = py + ph - 14;
        g.rect(contentX, y - 2, contentW, 1, t.border);
        String msg = System.currentTimeMillis() < statusUntil ? status : hoverTip;
        int col = System.currentTimeMillis() < statusUntil ? t.accent : t.textDim;
        g.text(trim(g, msg, contentW - 16), contentX + 8, y + 2, col, false);
        hoverTip = "";
    }

    private static String trim(Gfx g, String s, int w) {
        if (g.width(s) <= w) return s;
        while (s.length() > 1 && g.width(s + "...") > w) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    void say(String m) { status = m; statusUntil = System.currentTimeMillis() + 5000; }

    // ================================================================== row building
    private void buildRows() {
        placed.clear(); visibleModules.clear();
        List<Row> rows = new ArrayList<>();
        Tab tb = tabs.get(tab);
        if (search.length() > 0) moduleRows(rows, core.modules.search(search.toString()));
        else switch (tb.kind) {
            case "cat" -> moduleRows(rows, core.modules.byCategory(tb.cat));
            case "fav" -> { if (core.modules.favorites().isEmpty()) rows.add(text("No favorites yet. Click the star on a module.", false)); moduleRows(rows, core.modules.favorites()); }
            case "recent" -> { if (core.modules.recent(8).isEmpty()) rows.add(text("Modules you enable will appear here.", false)); moduleRows(rows, core.modules.recent(8)); }
            case "config" -> configRows(rows);
            case "keys" -> keyRows(rows);
            case "diag" -> diagRows(rows);
            default -> { }
        }
        for (Row r : rows) placed.add(new Placed(r, 0));
        selected = Math.max(0, Math.min(selected, Math.max(0, visibleModules.size() - 1)));
    }

    private int rh() { return core.settings.compactLayout ? 16 : 22; }

    private void moduleRows(List<Row> rows, List<Module> mods) {
        for (Module m : mods) {
            visibleModules.add(m);
            rows.add(moduleRow(m));
            if (expanded.contains(m.id)) {
                for (Setting<?> st : m.settings()) rows.add(settingRow(m, st));
                rows.add(keybindRow(Core.MODULE_PREFIX + m.id, "Keybind"));
                rows.add(button("Reset to defaults", "Restore this module's settings.", () -> { m.resetSettings(); VexoroClient.changed(); say(m.name + " reset."); }));
            }
        }
    }

    private Row moduleRow(Module m) {
        Row r = new Row() {
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                boolean sel = visibleModules.indexOf(m) == selected;
                float a = anim(m.id, m.isEnabled() ? 1f : 0f);
                g.rrect(x, y + 1, w, h - 2, Math.min(t.cornerRadius, 4), Theme.lerp(t.panelAlt, Theme.withAlpha(t.accent, 0.25f), a * 0.6f));
                if (hover || sel) g.border(x, y + 1, w, h - 2, 1, sel ? t.accent : t.border);
                g.text(m.name, x + 8, y + (h - 8) / 2, m.isEnabled() ? t.text : t.textDim, false);
                // state indicator + toggle
                toggle(g, t, x + w - 44, y + (h - 10) / 2, a);
                g.text(m.isFavorite() ? "\u2605" : "\u2606", x + w - 62, y + (h - 8) / 2, m.isFavorite() ? 0xFFFFD24A : t.textDim, false);
                g.text(expanded.contains(m.id) ? "v" : ">", x + w - 74, y + (h - 8) / 2, t.textDim, false);
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) {
                if (b == 1 || (mx >= x + w - 80 && mx < x + w - 66)) { toggleSet(expanded, m.id); return; }
                if (mx >= x + w - 66 && mx < x + w - 50) { m.setFavorite(!m.isFavorite()); VexoroClient.changed(); return; }
                m.toggle(); VexoroClient.changed();
                if (core.settings.notifications) say(m.name + (m.isEnabled() ? " enabled" : " disabled"));
            }
        };
        r.h = rh(); r.tip = m.description; return r;
    }

    private Row settingRow(Module m, Setting<?> st) {
        if (st instanceof Setting.Bool b) return toggleRow(st.name, st.description, b::get, () -> { b.toggle(); VexoroClient.changed(); });
        if (st instanceof Setting.Mode md) return choice(st.name, st.description, md::get, () -> { md.cycle(); VexoroClient.changed(); });
        if (st instanceof Setting.Num n) return slider(st.name, st.description, n::get, n.min, n.max, n.step, v -> { n.set(v); VexoroClient.changed(); });
        return text(st.name + ": " + st.toJson(), true);
    }

    private Row keybindRow(String action, String label) {
        KeybindManager km = core.keybinds;
        Row r = new Row() {
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                boolean cap = action.equals(captureAction);
                g.rrect(x + 10, y + 1, w - 10, h - 2, 3, cap ? Theme.withAlpha(t.accent, 0.3f) : t.background);
                g.text(label, x + 16, y + (h - 8) / 2, t.text, false);
                String v = cap ? "Press a key..." : km.get(action).describe(Gfx::keyName);
                g.text(v, x + w - 6 - g.width(v), y + (h - 8) / 2, cap ? t.accent : t.textDim, false);
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) {
                captureAction = action.equals(captureAction) ? null : action; pendingReplaceAction = null;
                if (captureAction != null) say("Press a key (Ctrl/Alt/Shift + key ok). Esc cancel, Backspace clear, Delete reset.");
            }
        };
        r.h = rh(); r.tip = "Click, then press the key to bind. Current: " + km.get(action).describe(Gfx::keyName); return r;
    }

    // ---- generic rows ----
    private Row text(String s, boolean dim) {
        Row r = new Row() { @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hv) {
            Theme t = core.themes.active(); g.text(trim(g, s, w - 8), x + 6, y + 4, dim ? t.textDim : t.text, false); } };
        r.h = 14; return r;
    }
    private Row header(String s) {
        Row r = new Row() { @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hv) {
            Theme t = core.themes.active(); g.text(s.toUpperCase(), x + 2, y + 8, t.accent, false); g.rect(x, y + 19, w, 1, t.border); } };
        r.h = 24; return r;
    }
    private Row button(String label, String tip, Runnable action) {
        Row r = new Row() {
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                g.rrect(x + 10, y + 1, w - 10, h - 2, 3, hover ? Theme.withAlpha(t.accent, 0.35f) : t.background);
                g.text(label, x + 16, y + (h - 8) / 2, t.text, false);
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) { action.run(); }
        };
        r.h = rh(); r.tip = tip; return r;
    }
    private Row toggleRow(String label, String tip, BooleanSupplier get, Runnable flip) {
        Row r = new Row() {
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                g.text(label, x + 16, y + (h - 8) / 2, t.text, false);
                toggle(g, t, x + w - 34, y + (h - 10) / 2, anim(label + "@" + System.identityHashCode(get), get.getAsBoolean() ? 1f : 0f));
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) { flip.run(); }
        };
        r.h = rh(); r.tip = tip; return r;
    }
    private Row choice(String label, String tip, Supplier<String> get, Runnable cycle) {
        Row r = new Row() {
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                g.text(label, x + 16, y + (h - 8) / 2, t.text, false);
                String v = "< " + get.get() + " >";
                g.text(v, x + w - 6 - g.width(v), y + (h - 8) / 2, t.accent, false);
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) { cycle.run(); }
        };
        r.h = rh(); r.tip = tip; return r;
    }
    private Row slider(String label, String tip, Supplier<Double> get, double min, double max, double step, Consumer<Double> set) {
        Row r = new Row() {
            private void apply(int mx, int x, int w) {
                int sx = x + w / 2, sw = w / 2 - 38;
                set.accept(min + Math.max(0, Math.min(1, (mx - sx) / (double) sw)) * (max - min));
            }
            @Override void draw(Gfx g, ClickGuiScreen sc, int x, int y, int w, boolean hover) {
                Theme t = core.themes.active();
                g.text(label, x + 16, y + (h - 8) / 2, t.text, false);
                int sx = x + w / 2, sw = w / 2 - 38, cy = y + h / 2;
                double frac = max == min ? 0 : (get.get() - min) / (max - min);
                g.rect(sx, cy - 1, sw, 3, t.background);
                g.rect(sx, cy - 1, (int) (sw * frac), 3, t.accent);
                g.rect(sx + (int) (sw * frac) - 2, cy - 4, 4, 9, t.text);
                String v = step >= 1 ? String.valueOf(Math.round(get.get())) : String.format(Locale.ROOT, "%.2f", get.get());
                g.text(v, x + w - 6 - g.width(v), y + (h - 8) / 2, t.textDim, false);
            }
            @Override void click(ClickGuiScreen sc, int mx, int x, int w, int b) { dragRow = this; dragX = x; dragW = w; apply(mx, x, w); }
            @Override void drag(ClickGuiScreen sc, int mx, int x, int w) { apply(mx, x, w); }
        };
        r.h = rh(); r.tip = tip; return r;
    }

    private void toggle(Gfx g, Theme t, int x, int y, float a) {
        int on = t.accent, off = t.border;
        switch (t.toggleStyle) {
            case PILL -> { g.rrect(x, y, 24, 10, 5, Theme.lerp(off, on, a)); int kx = x + 1 + Math.round(a * 14); g.rrect(kx, y + 1, 8, 8, 4, t.text); }
            case SQUARE -> { g.rect(x + 8, y, 10, 10, Theme.lerp(off, on, a)); g.border(x + 8, y, 10, 10, 1, t.text); }
            case DOT -> { g.rrect(x + 8, y, 10, 10, 5, Theme.lerp(off, on, a)); }
        }
    }

    private float anim(String key, float target) {
        animTargets.put(key, target);
        return anim.computeIfAbsent(key, k -> target);
    }
    private static <T> void toggleSet(Set<T> set, T v) { if (!set.remove(v)) set.add(v); }

    // ---- config tab ----
    private void configRows(List<Row> rows) {
        Theme t = core.themes.active(); ClientSettings cs = core.settings;
        rows.add(header("Theme"));
        for (String n : core.themes.builtInNames()) rows.add(themeButton(n));
        for (String n : core.themes.customNames()) rows.add(themeButton(n));
        rows.add(slider("Accent red", "Custom accent color (red).", () -> (double) ((t.accent >> 16) & 255), 0, 255, 1, v -> setAccent(0, v)));
        rows.add(slider("Accent green", "Custom accent color (green).", () -> (double) ((t.accent >> 8) & 255), 0, 255, 1, v -> setAccent(1, v)));
        rows.add(slider("Accent blue", "Custom accent color (blue).", () -> (double) (t.accent & 255), 0, 255, 1, v -> setAccent(2, v)));
        rows.add(slider("Corner radius", "Rounded corners (px).", () -> (double) t.cornerRadius, 0, 12, 1, v -> { t.cornerRadius = v.intValue(); VexoroClient.changed(); }));
        rows.add(slider("Border thickness", "Border width (px).", () -> (double) t.borderThickness, 0, 4, 1, v -> { t.borderThickness = v.intValue(); VexoroClient.changed(); }));
        rows.add(slider("Panel opacity", "Panel transparency.", () -> (double) t.panelOpacity, 0.3, 1, 0.05, v -> { t.panelOpacity = v.floatValue(); VexoroClient.changed(); }));
        rows.add(slider("Animation speed", "Speed of GUI animations.", () -> (double) t.animationSpeed, 0.25, 3, 0.25, v -> { t.animationSpeed = v.floatValue(); VexoroClient.changed(); }));
        rows.add(choice("Toggle style", "Pill, square or dot toggles.", () -> t.toggleStyle.name(), () -> { t.toggleStyle = Theme.ToggleStyle.values()[(t.toggleStyle.ordinal() + 1) % 3]; VexoroClient.changed(); }));
        rows.add(button("Save as custom theme", "Stores the current look under a new name.", () -> {
            String name = "Custom " + (core.themes.customNames().size() + 1);
            try { String err = core.themes.saveActiveAs(name, VexoroClient.config().themesDir()); say(err == null ? "Saved theme '" + name + "'." : err); VexoroClient.changed(); }
            catch (Exception e) { say("Could not save theme: " + e.getMessage()); } }));
        rows.add(button("Restore default theme", "Back to the Dark theme.", () -> { core.themes.restoreDefault(); VexoroClient.changed(); say("Default theme restored."); }));

        rows.add(header("Interface"));
        rows.add(slider("GUI scale", "Scale of this menu.", () -> (double) cs.guiScale, 0.5, 2, 0.1, v -> { cs.guiScale = v.floatValue(); VexoroClient.changed(); }));
        rows.add(toggleRow("Compact layout", "Smaller rows (expanded is more touch-friendly).", () -> cs.compactLayout, () -> { cs.compactLayout = !cs.compactLayout; VexoroClient.changed(); }));
        rows.add(choice("Animation quality", "OFF is best for low-end devices.", () -> cs.animationQuality.name(), () -> { cs.animationQuality = ClientSettings.AnimationQuality.values()[(cs.animationQuality.ordinal() + 1) % 3]; VexoroClient.changed(); }));
        rows.add(toggleRow("Notifications", "Status messages when toggling modules.", () -> cs.notifications, () -> { cs.notifications = !cs.notifications; VexoroClient.changed(); }));
        rows.add(toggleRow("Auto-save", "Save changes automatically.", () -> cs.autoSave, () -> { cs.autoSave = !cs.autoSave; VexoroClient.changed(); }));
        rows.add(button("Open HUD editor", "Drag, scale and snap HUD elements.", () -> client.setScreen(new HudEditorScreen(this))));

        rows.add(header("HUD layouts"));
        for (String n : core.hud.layoutNames()) {
            boolean act = n.equals(core.hud.activeName());
            rows.add(button((act ? "\u25CF " : "  ") + n, "Switch to this layout.", () -> { core.hud.select(n); VexoroClient.changed(); }));
        }
        rows.add(button("New layout", "Create a layout with default positions.", () -> { String e = core.hud.create("Layout " + (core.hud.layoutNames().size() + 1)); say(e == null ? "Layout created." : e); VexoroClient.changed(); }));
        rows.add(button("Duplicate layout", "Copy the active layout.", () -> { String e = core.hud.duplicate(core.hud.activeName(), core.hud.activeName() + " copy"); say(e == null ? "Layout duplicated." : e); VexoroClient.changed(); }));
        rows.add(button("Reset active layout", "Restore default positions.", () -> { core.hud.resetActive(); VexoroClient.changed(); say("Layout reset."); }));
        rows.add(button("Delete active layout", "Delete the active layout.", () -> { String e = core.hud.delete(core.hud.activeName()); say(e == null ? "Layout deleted." : e); VexoroClient.changed(); }));

        rows.add(header("Profiles"));
        ConfigManager cm = VexoroClient.config();
        for (String n : cm.listProfiles()) {
            ConfigManager.Preview pv = cm.preview(n);
            String label = (n.equals(cm.activeProfile()) ? "\u25CF " : "  ") + n + (pv.valid() ? "  (" + pv.enabledModules() + " on, " + pv.theme() + ")" : "  (invalid)");
            rows.add(button(label, "Click to load this profile.", () -> { var r = cm.loadProfile(n); say(r.message()); }));
        }
        rows.add(button("Save profile", "Write current settings to the active profile.", () -> { String e = cm.saveProfile(cm.activeProfile()); say(e == null ? "Saved." : e); }));
        rows.add(button("New profile", "Create a profile with default settings.", () -> { String e = cm.createProfile("Profile " + (cm.listProfiles().size() + 1)); say(e == null ? "Profile created." : e); }));
        rows.add(button("Duplicate profile", "Copy the active profile.", () -> { String e = cm.duplicateProfile(cm.activeProfile(), cm.activeProfile() + " copy"); say(e == null ? "Profile duplicated." : e); }));
        rows.add(button("Export profile", "Writes <profile>.json next to your config folder.", () -> {
            Path out = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("vexoro-export-" + cm.activeProfile() + ".json");
            cm.saveProfile(cm.activeProfile()); String e = cm.exportProfile(cm.activeProfile(), out); say(e == null ? "Exported to " + out.getFileName() : e); }));
        rows.add(button("Import profile", "Imports config/vexoro-import.json (validated).", () -> {
            Path in = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("vexoro-import.json");
            var errs = cm.importProfile(in, null); say(errs.isEmpty() ? "Imported." : "Import failed: " + errs.get(0)); }));
        rows.add(button("Reset all settings", "Restores defaults (a backup of the old file is kept).", () -> { String e = cm.resetSettings(); say(e == null ? "All settings reset." : e); }));
    }

    private Row themeButton(String n) {
        return button((n.equals(core.themes.active().name) ? "\u25CF " : "  ") + n, "Apply this theme.", () -> { core.themes.select(n); VexoroClient.changed(); });
    }

    private void setAccent(int channel, double v) {
        Theme t = core.themes.active();
        int c = t.accent, shift = 16 - 8 * channel;
        t.accent = 0xFF000000 | (c & ~(0xFF << shift) & 0xFFFFFF) | (((int) v & 0xFF) << shift);
        VexoroClient.changed();
    }

    // ---- keybinds tab ----
    private void keyRows(List<Row> rows) {
        rows.add(header("Client keybinds"));
        for (KeybindManager.Action a : core.keybinds.actions()) {
            if (a.id().startsWith(Core.MODULE_PREFIX)) continue;
            rows.add(keybindRow(a.id(), a.label()));
        }
        rows.add(button("Reset all keybinds", "Restore default keys.", () -> { core.keybinds.resetAll(); VexoroClient.changed(); say("Keybinds reset."); }));
        rows.add(text("Per-module keys: expand a module and use its Keybind row.", true));
    }

    // ---- diagnostics tab ----
    private void diagRows(List<Row> rows) {
        rows.add(header("Diagnostics"));
        for (String line : VexoroClient.diagnostics().report().split("\n")) rows.add(text(line, false));
        rows.add(header("Crash logs"));
        var logs = VexoroClient.diagnostics().listLogs();
        if (logs.isEmpty()) rows.add(text("No crash logs. Good.", true));
        for (int i = 0; i < Math.min(5, logs.size()); i++) {
            Path p = logs.get(i);
            rows.add(button(p.getFileName().toString(), "Click to view the first lines below.", () -> {
                String body = VexoroClient.diagnostics().read(p, 600).replace("\r", "");
                say(body.lines().skip(1).findFirst().orElse("(empty)")); }));
        }
        rows.add(text("Full logs: .minecraft/config/vexoro/crash-logs/", true));
    }

    // ================================================================== input
    private Placed hit(double ux, double uy) {
        if (ux < contentX || ux > contentX + contentW || uy < listY || uy > listY + listH) return null;
        for (Placed p : placed) if (uy >= p.y && uy < p.y + p.row.h) return p;
        return null;
    }

    @Override protected void onMouseDown(double mx, double my, int button) {
        double ux = mx / s, uy = my / s;
        dragRow = null;
        if (ux >= px && ux < px + sidebarW) {                                   // sidebar
            int rh = core.settings.compactLayout ? 15 : 20, y = py + 40;
            for (int i = 0; i < tabs.size(); i++, y += rh) if (uy >= y && uy < y + rh) { tab = i; search.setLength(0); scroll = 0; selected = 0; captureAction = null; }
            return;
        }
        Placed p = hit(ux, uy);
        if (p != null) p.row.click(this, (int) ux, contentX + 8, contentW - 16, button);
    }
    @Override protected void onMouseDrag(double mx, double my, int button) { if (dragRow != null) dragRow.drag(this, (int) (mx / s), dragX, dragW); }
    @Override protected void onMouseUp(double mx, double my, int button) { dragRow = null; }
    @Override protected void onScroll(double mx, double my, double amount) { scroll -= (float) amount * 18f; }
    @Override protected void onChar(int cp) {
        if (captureAction != null || cp < 32 || cp == 127 || search.length() >= 24) return;
        search.appendCodePoint(cp); scroll = 0; selected = 0;
    }

    @Override protected boolean onKey(int key, int mods) {
        if (captureAction != null) return captureKey(key, mods);
        switch (key) {
            case 256 -> { if (search.length() > 0) { search.setLength(0); return true; } return false; }   // Esc: clear search, else close
            case 259 -> { if (search.length() > 0) search.setLength(search.length() - 1); return true; }  // Backspace
            case 265 -> { selected = Math.max(0, selected - 1); return true; }                              // Up
            case 264 -> { selected = Math.min(visibleModules.size() - 1, selected + 1); return true; }      // Down
            case 257 -> { if (selected < visibleModules.size()) { visibleModules.get(selected).toggle(); VexoroClient.changed(); } return true; }  // Enter
            case 262 -> { if (selected < visibleModules.size()) expanded.add(visibleModules.get(selected).id); return true; }     // Right
            case 263 -> { if (selected < visibleModules.size()) expanded.remove(visibleModules.get(selected).id); return true; }  // Left
            case 258 -> { tab = (tab + ((mods & 1) != 0 ? tabs.size() - 1 : 1)) % tabs.size(); scroll = 0; selected = 0; search.setLength(0); return true; } // Tab
            default -> { return false; }
        }
    }

    private boolean captureKey(int key, int mods) {
        KeybindManager km = core.keybinds;
        if (key == 256) { captureAction = null; say("Cancelled."); return true; }
        if (key == 259) { km.clear(captureAction); say("Cleared."); captureAction = null; VexoroClient.changed(); return true; }
        if (key == 261) { km.reset(captureAction); say("Reset to default."); captureAction = null; VexoroClient.changed(); return true; }
        if (key == 257 && pendingReplaceAction != null) {                       // Enter confirms replacing a conflict
            say(km.bindReplacing(pendingReplaceAction, pendingReplaceBind, Gfx::keyName).message());
            captureAction = null; pendingReplaceAction = null; VexoroClient.changed(); return true;
        }
        if (Keybind.isModifierKey(key)) return true;                            // modifiers only count as part of a combo
        Keybind kb = new Keybind(key, mods & 7);
        var r = km.bind(captureAction, kb, Gfx::keyName);
        if (r.applied()) { say(r.message()); captureAction = null; pendingReplaceAction = null; VexoroClient.changed(); }
        else { pendingReplaceAction = captureAction; pendingReplaceBind = kb; say(r.message() + " Press Enter to replace it."); }
        return true;
    }
}
