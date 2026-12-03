package dev.nothearty.vexoro;

import dev.nothearty.vexoro.config.ClientSettings;
import dev.nothearty.vexoro.hud.HudManager;
import dev.nothearty.vexoro.keybinds.KeybindManager;
import dev.nothearty.vexoro.modules.ModuleManager;
import dev.nothearty.vexoro.modules.Modules;
import dev.nothearty.vexoro.themes.ThemeManager;

/** Minecraft-independent client state. Everything here compiles and is unit-tested without the game. */
public final class Core {
    public static final String NAME = "VEXORO V4";
    public static final String VERSION = "4.0.0-dev";
    public static final String AUTHOR = "NotHeartYT";

    public final ModuleManager modules = new ModuleManager();
    public final KeybindManager keybinds = new KeybindManager();
    public final ThemeManager themes = new ThemeManager();
    public final HudManager hud = new HudManager();
    public final ClientSettings settings = new ClientSettings();

    public Core() {
        Modules.registerDefaults(modules);
        // every module can be given its own toggle key (unbound by default)
        for (var m : modules.all()) keybinds.register(MODULE_PREFIX + m.id, "Toggle " + m.name, dev.nothearty.vexoro.keybinds.Keybind.NONE);
    }

    public static final String MODULE_PREFIX = "module:";

    /** Resets everything to factory defaults (does not delete profiles on disk). */
    public void resetAll() {
        modules.resetAll();
        keybinds.resetAll();
        themes.restoreDefault();
        hud.fromJson(new HudManager().toJson());
        settings.reset();
    }
}
