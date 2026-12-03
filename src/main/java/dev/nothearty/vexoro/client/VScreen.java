package dev.nothearty.vexoro.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * Adapts Minecraft's Screen input overrides (which changed signature in 1.21.9: Click/KeyInput/CharInput records)
 * into plain callbacks. NOT yet compiled against 1.21.11 - if input overrides fail to compile, fix only this class.
 * Coordinates are passed in raw GUI pixels; subclasses divide by their own scale.
 */
public abstract class VScreen extends Screen {
    protected VScreen(String title) { super(Text.literal(title)); }

    protected abstract void onMouseDown(double x, double y, int button);
    protected abstract void onMouseDrag(double x, double y, int button);
    protected abstract void onMouseUp(double x, double y, int button);
    protected abstract void onScroll(double x, double y, double amount);
    /** Return true if consumed. */
    protected abstract boolean onKey(int key, int mods);
    protected abstract void onChar(int codepoint);
    protected abstract void draw(Gfx g, int mouseX, int mouseY, float delta);

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        draw(new Gfx(context), mouseX, mouseY, delta);
    }

    // The default Screen background blur/dim is skipped on purpose (cheaper on low-end devices).
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        onMouseDown(click.x(), click.y(), click.button()); return true;
    }
    @Override public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        onMouseDrag(click.x(), click.y(), click.button()); return true;
    }
    @Override public boolean mouseReleased(Click click) {
        onMouseUp(click.x(), click.y(), click.button()); return true;
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        onScroll(mouseX, mouseY, vertical); return true;
    }
    @Override public boolean keyPressed(KeyInput input) {
        return onKey(input.key(), input.modifiers()) || super.keyPressed(input);
    }
    @Override public boolean charTyped(CharInput input) { onChar(input.codepoint()); return true; }

    @Override public boolean shouldPause() { return false; }
}
