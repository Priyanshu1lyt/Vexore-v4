package dev.nothearty.vexoro.keybinds;

import java.util.Map;
import java.util.function.IntFunction;

/**
 * Immutable key + modifier combination. Key codes and modifier bits follow GLFW
 * (SHIFT=1, CTRL=2, ALT=4, SUPER=8) so the Minecraft layer can pass values through unchanged.
 */
public record Keybind(int key, int mods) {
    public static final int SHIFT = 1, CTRL = 2, ALT = 4, SUPER = 8;
    public static final Keybind NONE = new Keybind(-1, 0);

    public static final int KEY_C = 67, KEY_RIGHT_SHIFT = 344;

    public Keybind {
        if (key < -1 || key > 400) throw new IllegalArgumentException("key out of range: " + key);
        mods &= 0xF;
        if (key == -1) mods = 0;
    }

    public boolean isBound() { return key != -1; }

    /** Lookup for non-alphanumeric key names supplied by the game layer (e.g. GLFW names). */
    private static final Map<Integer, String> FALLBACK = Map.ofEntries(
        Map.entry(344, "Right Shift"), Map.entry(340, "Left Shift"),
        Map.entry(345, "Right Ctrl"), Map.entry(341, "Left Ctrl"),
        Map.entry(32, "Space"), Map.entry(256, "Escape"), Map.entry(257, "Enter"),
        Map.entry(258, "Tab"), Map.entry(259, "Backspace"));

    public String describe(IntFunction<String> nameLookup) {
        if (!isBound()) return "None";
        StringBuilder b = new StringBuilder();
        if ((mods & CTRL) != 0) b.append("Ctrl+");
        if ((mods & ALT) != 0) b.append("Alt+");
        if ((mods & SHIFT) != 0) b.append("Shift+");
        if ((mods & SUPER) != 0) b.append("Super+");
        String n = nameLookup == null ? null : nameLookup.apply(key);
        if (n == null) n = FALLBACK.get(key);
        if (n == null) n = (key >= 48 && key <= 90) ? String.valueOf((char) key) : "Key " + key;
        return b.append(n).toString();
    }

    @Override public String toString() { return describe(null); }

    /** Keys that are modifiers themselves (cannot be bound as the main key together with modifiers). */
    public static boolean isModifierKey(int k) { return (k >= 340 && k <= 347); }
}
