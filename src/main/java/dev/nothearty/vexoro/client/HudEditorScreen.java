package dev.nothearty.vexoro.client;

import dev.nothearty.vexoro.Core;
import dev.nothearty.vexoro.hud.HudLayout;
import dev.nothearty.vexoro.hud.HudManager;
import dev.nothearty.vexoro.modules.Module;
import dev.nothearty.vexoro.themes.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Drag-and-drop HUD editor. Positions are saved as screen fractions, so layouts survive resolution changes.
 * Controls are plain on-screen buttons (no hidden gestures) so they work with touch input too (untested on device).
 * Not yet compiled against 1.21.11 (see TODO.md).
 */
public final class HudEditorScreen extends VScreen {
    private record Btn(String label, Runnable action) {}

    private final Screen parent;
    private final Core core = VexoroClient.core();
    private String selectedId, dragId;
    private int offX, offY;
    private final List<Integer> guideXs = new ArrayList<>(), guideYs = new ArrayList<>();
    private final List<int[]> btnRects = new ArrayList<>();   // x,y,w,h parallel to buttons()
    private String message = "";
    private boolean preview;

    public HudEditorScreen(Screen parent) { super("HUD Editor"); this.parent = parent; }

    @Override public void close() { VexoroClient.changed(); MinecraftClient.getInstance().setScreen(parent); }

    private HudLayout layout() { return core.hud.active(); }

    private Module moduleFor(String hudId) {
        for (Module m : core.modules.all()) if (hudId.equals(m.hudId)) return m;
        return null;
    }

    // ------------------------------------------------------------------ buttons
    private List<Btn> buttons() {
        HudLayout l = layout();
        List<Btn> b = new ArrayList<>();
        b.add(new Btn("Done", this::close));
        b.add(new Btn("Snap: " + (l.snapToGrid ? "ON" : "OFF"), () -> { l.snapToGrid = !l.snapToGrid; }));
        b.add(new Btn("Grid " + l.gridSize, () -> { l.gridSize = l.gridSize >= 32 ? 4 : l.gridSize * 2; }));
        b.add(new Btn("Layout: " + core.hud.activeName(), () -> {
            List<String> n = core.hud.layoutNames();
            core.hud.select(n.get((n.indexOf(core.hud.activeName()) + 1) % n.size()));
        }));
        b.add(new Btn("New", () -> { String e = core.hud.create("Layout " + (core.hud.layoutNames().size() + 1)); message = e == null ? "Layout created." : e; }));
        b.add(new Btn("Reset", () -> { core.hud.resetActive(); message = "Layout reset."; }));
        b.add(new Btn(preview ? "Preview: ON" : "Preview", () -> preview = !preview));
        if (selectedId != null) {
            HudLayout.ElementState st = l.get(selectedId);
            b.add(new Btn("Scale -", () -> { st.scale -= 0.1f; st.clampAll(); }));
            b.add(new Btn("Scale +", () -> { st.scale += 0.1f; st.clampAll(); }));
            b.add(new Btn("Space -", () -> { st.spacing--; st.clampAll(); }));
            b.add(new Btn("Space +", () -> { st.spacing++; st.clampAll(); }));
            b.add(new Btn("BG -", () -> { st.bgOpacity -= 0.1f; st.clampAll(); }));
            b.add(new Btn("BG +", () -> { st.bgOpacity += 0.1f; st.clampAll(); }));
            b.add(new Btn("Shadow: " + (st.shadow ? "ON" : "OFF"), () -> st.shadow = !st.shadow));
            b.add(new Btn("Color", () -> {
                int[] palette = {0xFFFFFFFF, 0xFF55FF55, 0xFFFFFF55, 0xFFFF5555, 0xFF55FFFF, 0xFFFF55FF, core.themes.active().accent};
                int i = 0; for (int k = 0; k < palette.length; k++) if (palette[k] == st.color) i = k;
                st.color = palette[(i + 1) % palette.length];
            }));
            b.add(new Btn(st.visible ? "Hide" : "Show", () -> st.visible = !st.visible));
        }
        return b;
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void draw(Gfx g, int mouseX, int mouseY, float delta) {
        Theme t = core.themes.active();
        HudLayout l = layout();
        g.rect(0, 0, width, height, 0x88000000);
        if (l.snapToGrid && !preview) {
            int gs = Math.max(4, l.gridSize);
            for (int x = 0; x < width; x += gs) g.rect(x, 0, 1, height, 0x14FFFFFF);
            for (int y = 0; y < height; y += gs) g.rect(0, y, width, 1, 0x14FFFFFF);
        }
        VexoroClient.hud().render(g, width, height, !preview);
        if (preview) { g.text("Preview mode - press any button area to leave", 6, 6, t.textDim, true); drawToolbar(g, t, mouseX, mouseY); return; }

        for (Module m : core.modules.all()) {                                   // outlines
            if (m.hudId == null) continue;
            Rect r = rect(g, m.hudId);
            if (r == null) continue;
            boolean sel = m.hudId.equals(selectedId);
            g.border(r.x, r.y, r.w, r.h, 1, sel ? t.accent : 0x40FFFFFF);
            if (!layout().get(m.hudId).visible) g.text("hidden", r.x + 2, r.y + 2, 0xFFFF5555, false);
        }
        for (int x : guideXs) g.rect(x, 0, 1, height, 0xAAFF55FF);
        for (int y : guideYs) g.rect(0, y, width, 1, 0xAAFF55FF);
        drawToolbar(g, t, mouseX, mouseY);
    }

    private record Rect(int x, int y, int w, int h) {}

    private Rect rect(Gfx g, String id) {
        int[] sz = VexoroClient.hud().size(g, id);
        Module m = moduleFor(id);
        if (sz[0] == 0 && m != null && !m.isEnabled()) sz = new int[]{g.width(m.name) + 8, g.lineHeight() + 6};
        if (sz[0] == 0) return null;
        HudLayout.ElementState st = layout().get(id);
        return new Rect((int) Math.round(st.x * width), (int) Math.round(st.y * height), Math.round(sz[0] * st.scale), Math.round(sz[1] * st.scale));
    }

    private void drawToolbar(Gfx g, Theme t, int mx, int my) {
        btnRects.clear();
        List<Btn> bs = buttons();
        int bh = core.settings.compactLayout ? 14 : 18, x = 4, y = height - bh - 4;
        // wrap upward when the row is too wide
        int rowsNeeded = 1, cx = 4;
        for (Btn b : bs) { int w = g.width(b.label) + 12; if (cx + w > width - 4) { rowsNeeded++; cx = 4; } cx += w + 3; }
        y = height - rowsNeeded * (bh + 3) - 1;
        cx = 4;
        for (Btn b : bs) {
            int w = g.width(b.label) + 12;
            if (cx + w > width - 4) { cx = 4; y += bh + 3; }
            boolean hov = mx >= cx && mx < cx + w && my >= y && my < y + bh;
            g.rrect(cx, y, w, bh, Math.min(4, t.cornerRadius), hov ? Theme.withAlpha(t.accent, 0.6f) : Theme.withAlpha(t.panel, 0.95f));
            g.text(b.label, cx + 6, y + (bh - 8) / 2 + 1, t.text, false);
            btnRects.add(new int[]{cx, y, w, bh});
            cx += w + 3;
        }
        String info = selectedId == null ? "Drag an element to move it. Tap to select." : selectedId + " selected";
        if (!message.isEmpty()) info = message;
        g.text(info, 6, 6, t.textDim, true);
    }

    // ------------------------------------------------------------------ input
    @Override protected void onMouseDown(double mx, double my, int button) {
        message = "";
        List<Btn> bs = buttons();
        for (int i = 0; i < btnRects.size() && i < bs.size(); i++) {
            int[] r = btnRects.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) { bs.get(i).action.run(); VexoroClient.changed(); return; }
        }
        if (preview) return;
        Gfx g = Gfx.measure();
        String hitId = null;
        for (Module m : core.modules.all()) {
            if (m.hudId == null) continue;
            Rect r = rect(g, m.hudId);
            if (r != null && mx >= r.x && mx < r.x + r.w && my >= r.y && my < r.y + r.h) hitId = m.hudId;   // last drawn = topmost
        }
        selectedId = hitId;
        if (hitId != null) {
            Rect r = rect(g, hitId);
            dragId = hitId; offX = (int) mx - r.x; offY = (int) my - r.y;
            if (button == 1) layout().get(hitId).visible = !layout().get(hitId).visible;   // right-click / long-press hides
        }
    }

    @Override protected void onMouseDrag(double mx, double my, int button) {
        if (dragId == null || button != 0) return;
        Gfx g = Gfx.measure();
        Rect cur = rect(g, dragId);
        if (cur == null) return;
        HudLayout l = layout();
        int nx = (int) mx - offX, ny = (int) my - offY;
        guideXs.clear(); guideYs.clear();
        if (l.snapToGrid) { nx = HudLayout.snap(nx, l.gridSize); ny = HudLayout.snap(ny, l.gridSize); }
        else {
            List<HudManager.Rect> others = new ArrayList<>();
            for (Module m : core.modules.all()) {
                if (m.hudId == null || m.hudId.equals(dragId)) continue;
                Rect r = rect(g, m.hudId);
                if (r != null) others.add(new HudManager.Rect(r.x, r.y, r.w, r.h));
            }
            var res = HudManager.guides(new HudManager.Rect(nx, ny, cur.w, cur.h), others, width, height, 4);
            nx += res.dx(); ny += res.dy();
            guideXs.addAll(res.guideXs()); guideYs.addAll(res.guideYs());
        }
        nx = Math.max(0, Math.min(width - cur.w, nx)); ny = Math.max(0, Math.min(height - cur.h, ny));
        HudLayout.ElementState st = l.get(dragId);
        st.x = nx / (double) width; st.y = ny / (double) height;
        st.clampAll();
    }

    @Override protected void onMouseUp(double mx, double my, int button) {
        if (dragId != null) VexoroClient.changed();
        dragId = null; guideXs.clear(); guideYs.clear();
    }

    @Override protected void onScroll(double mx, double my, double amount) {
        if (selectedId == null) return;
        HudLayout.ElementState st = layout().get(selectedId);
        st.scale += (float) amount * 0.1f; st.clampAll(); VexoroClient.changed();
    }

    @Override protected boolean onKey(int key, int mods) { return false; }   // Esc closes via Screen default
    @Override protected void onChar(int cp) { }
}
