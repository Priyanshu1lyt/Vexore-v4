package dev.nothearty.vexoro.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

/**
 * ALL version-sensitive drawing and raw-input calls live here (and in {@link VScreen}).
 * Written against Yarn names for 1.21.9+ (2D matrix stack on DrawContext). NOT yet compiled against 1.21.11:
 * if the build reports errors in the client package, fix them here first.
 */
public final class Gfx {
    public final DrawContext c;
    public final TextRenderer tr;

    public Gfx(DrawContext c) { this.c = c; this.tr = MinecraftClient.getInstance().textRenderer; }

    /** Measurement-only instance (text width / line height) for code that has no DrawContext, e.g. input handlers. */
    public static Gfx measure() { return new Gfx(null); }

    // ---------- primitives ----------
    public void rect(int x, int y, int w, int h, int argb) { if (w > 0 && h > 0) c.fill(x, y, x + w, y + h, argb); }

    /** Rounded rectangle built from scanlines; radius is capped so it stays cheap. */
    public void rrect(int x, int y, int w, int h, int r, int argb) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 1) { rect(x, y, w, h, argb); return; }
        rect(x, y + r, w, h - 2 * r, argb);
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            rect(x + inset, y + i, w - 2 * inset, 1, argb);
            rect(x + inset, y + h - 1 - i, w - 2 * inset, 1, argb);
        }
    }

    public void border(int x, int y, int w, int h, int t, int argb) {
        if (t <= 0) return;
        rect(x, y, w, t, argb); rect(x, y + h - t, w, t, argb);
        rect(x, y + t, t, h - 2 * t, argb); rect(x + w - t, y + t, t, h - 2 * t, argb);
    }

    public int text(String s, int x, int y, int argb, boolean shadow) { return c.drawText(tr, s, x, y, argb, shadow); }
    public int width(String s) { return tr.getWidth(s); }
    public int lineHeight() { return tr.fontHeight; }

    // ---------- transforms / clipping ----------
    public void pushScale(float x, float y, float s) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(x, y);
        c.getMatrices().scale(s, s);
    }
    public void pop() { c.getMatrices().popMatrix(); }
    public void clip(int x, int y, int w, int h) { c.enableScissor(x, y, x + w, y + h); }
    public void unclip() { c.disableScissor(); }

    // ---------- raw input (GLFW, so it works the same on desktop and GLFW-emulating Android launchers) ----------
    private static long handle() { return MinecraftClient.getInstance().getWindow().getHandle(); }

    public static boolean keyDown(int key) { return key >= 0 && GLFW.glfwGetKey(handle(), key) == GLFW.GLFW_PRESS; }
    public static boolean mouseDown(int button) { return GLFW.glfwGetMouseButton(handle(), button) == GLFW.GLFW_PRESS; }

    /** Current modifier bits in {@code Keybind} order (SHIFT=1, CTRL=2, ALT=4). */
    public static int modifiers() {
        int m = 0;
        if (keyDown(GLFW.GLFW_KEY_LEFT_SHIFT) || keyDown(GLFW.GLFW_KEY_RIGHT_SHIFT)) m |= 1;
        if (keyDown(GLFW.GLFW_KEY_LEFT_CONTROL) || keyDown(GLFW.GLFW_KEY_RIGHT_CONTROL)) m |= 2;
        if (keyDown(GLFW.GLFW_KEY_LEFT_ALT) || keyDown(GLFW.GLFW_KEY_RIGHT_ALT)) m |= 4;
        return m;
    }

    public static String keyName(int key) {
        String n = GLFW.glfwGetKeyName(key, 0);
        return n == null ? null : n.toUpperCase();
    }
}
