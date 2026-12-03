package dev.nothearty.vexoro.modules;

import dev.nothearty.vexoro.modules.Module.Category;

/**
 * Registers the modules that have a real implementation in the client layer.
 * Do NOT add a module here until something actually consumes it (see TODO.md for planned ones).
 */
public final class Modules {
    private Modules() {}

    public static void registerDefaults(ModuleManager mm) {
        // ---- Combat (statistics only: nothing here acts on other players or entities) ----
        Module cps = mm.register(new Module("cps", "CPS Counter", "Shows your clicks per second.", Category.COMBAT, "cps"));
        cps.add(new Setting.Bool("right", "Show right click", "Also show right-click CPS.", false));
        mm.register(new Module("combo", "Combo Counter", "Counts consecutive hits you land before the combo resets.", Category.COMBAT, "combo"))
            .add(new Setting.Num("timeout", "Reset after (s)", "Seconds without a hit before the combo resets.", 2.0, 0.5, 5.0, 0.5));

        // ---- Movement ----
        Module sprint = mm.register(new Module("toggle_sprint", "Toggle Sprint", "Keeps sprint on while you move forward (client-side convenience).", Category.MOVEMENT, null));
        sprint.add(new Setting.Bool("indicator", "Show status", "Show a [Sprinting (Toggled)] line on the HUD.", true));
        Module speed = mm.register(new Module("speed", "Speed Display", "Shows your horizontal speed.", Category.MOVEMENT, "speed"));
        speed.add(new Setting.Mode("unit", "Unit", "Speed unit.", "blocks/s", "blocks/s", "km/h"));
        speed.add(new Setting.Num("decimals", "Decimals", "Decimal places shown.", 1, 0, 3, 1));
        mm.register(new Module("jumps", "Jump Counter", "Counts jumps this session.", Category.MOVEMENT, "jumps"));
        mm.register(new Module("movement", "Movement Status", "Shows ground/air, sprint and sneak state.", Category.MOVEMENT, "movement"));
        mm.register(new Module("direction", "Direction HUD", "Shows facing direction and yaw.", Category.MOVEMENT, "direction"));

        // ---- Player HUD ----
        Module fps = mm.register(new Module("fps", "FPS Counter", "Shows frames per second.", Category.PLAYER, "fps"));
        fps.add(new Setting.Bool("colorize", "Color by value", "Green/yellow/red depending on FPS.", true));
        mm.register(new Module("ping", "Ping Display", "Shows latency on servers (hidden in single-player).", Category.PLAYER, "ping"));
        Module coords = mm.register(new Module("coords", "Coordinates", "Shows your XYZ position.", Category.PLAYER, "coords"));
        coords.add(new Setting.Num("decimals", "Decimals", "Decimal places shown.", 0, 0, 3, 1));
        mm.register(new Module("biome", "Biome Display", "Shows the biome you are standing in.", Category.PLAYER, "biome"));
        Module clock = mm.register(new Module("clock", "Clock", "Shows the real-world time.", Category.PLAYER, "clock"));
        clock.add(new Setting.Mode("format", "Format", "12 or 24 hour clock.", "24h", "24h", "12h"));
        clock.add(new Setting.Bool("seconds", "Show seconds", "Include seconds.", false));
        mm.register(new Module("session", "Session Timer", "Shows how long you have been playing.", Category.PLAYER, "session"));
        mm.register(new Module("health", "Health Display", "Shows your health.", Category.PLAYER, "health"));
        mm.register(new Module("hunger", "Hunger Display", "Shows your food level.", Category.PLAYER, "hunger"));
        Module armor = mm.register(new Module("armor", "Armor HUD", "Shows worn armor with durability.", Category.PLAYER, "armor"));
        armor.add(new Setting.Mode("durability", "Durability", "How durability is shown.", "percent", "percent", "remaining", "off"));
        Module keys = mm.register(new Module("keystrokes", "Keystrokes", "Shows WASD, space and mouse buttons.", Category.PLAYER, "keystrokes"));
        keys.add(new Setting.Bool("mouse", "Mouse buttons", "Show LMB/RMB with CPS.", true));
        keys.add(new Setting.Bool("space", "Space bar", "Show the space bar.", true));
    }
}
