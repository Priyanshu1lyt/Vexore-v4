package dev.nothearty.vexoro.client;

import dev.nothearty.vexoro.Core;
import dev.nothearty.vexoro.config.ConfigManager;
import dev.nothearty.vexoro.keybinds.Keybind;
import dev.nothearty.vexoro.keybinds.KeybindManager;
import dev.nothearty.vexoro.modules.Module;
import dev.nothearty.vexoro.tracking.Trackers;
import dev.nothearty.vexoro.util.Diagnostics;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Entrypoint. Owns the single {@link Core}, the config manager, and the per-tick statistics.
 * Every callback is wrapped so a bug in VEXORO logs a crash file instead of crashing the game.
 * Not yet compiled against 1.21.11 (see TODO.md).
 */
public final class VexoroClient implements ClientModInitializer {
    private static Core core;
    private static ConfigManager config;
    private static Diagnostics diagnostics;
    private static final HudRenderer HUD = new HudRenderer();

    public static final Trackers.Cps cpsLeft = new Trackers.Cps(), cpsRight = new Trackers.Cps();
    public static final Trackers.Combo combo = new Trackers.Combo();
    public static final Trackers.Jumps jumps = new Trackers.Jumps();
    public static final Trackers.Speed speed = new Trackers.Speed();
    public static final Trackers.Session session = new Trackers.Session(System.currentTimeMillis());
    public static volatile boolean leftDown, rightDown;

    private final Set<String> held = new HashSet<>();
    private int tickCounter, lastAge = Integer.MAX_VALUE, lastHurt;

    public static Core core() { return core; }
    public static ConfigManager config() { return config; }
    public static Diagnostics diagnostics() { return diagnostics; }
    public static HudRenderer hud() { return HUD; }
    /** GUI code calls this after any change so autosave picks it up. */
    public static void changed() { if (config != null) config.markDirty(); }

    @Override public void onInitializeClient() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("vexoro");
        diagnostics = new Diagnostics(dir.resolve("crash-logs"));
        try {
            core = new Core();
            addVersionInfo();
            config = new ConfigManager(dir, core);
            var r = config.init();
            if (r.recovered() || !r.ok()) diagnostics.logCrash("config: " + r.message(), new IllegalStateException(r.message()));
            wireModuleHooks();
            registerEvents();
        } catch (Throwable t) {
            diagnostics.logCrash("startup", t);
            if (core == null) core = new Core();      // keep the game running with in-memory defaults
        }
    }

    private void addVersionInfo() {
        for (String id : new String[]{"minecraft", "fabricloader", "fabric-api"}) {
            FabricLoader.getInstance().getModContainer(id).map(ModContainer::getMetadata)
                .ifPresentOrElse(md -> diagnostics.extra(id, md.getVersion().getFriendlyString()),
                    () -> diagnostics.extra(id, "NOT FOUND"));
        }
    }

    private void wireModuleHooks() {
        // Reset trackers when features are switched on so stale numbers never show.
        core.modules.get("jumps").hooks(jumps::reset, () -> {});
        core.modules.get("cps").hooks(() -> { cpsLeft.reset(); cpsRight.reset(); }, () -> {});
    }

    private void registerEvents() {
        ClientTickEvents.END_CLIENT_TICK.register(c -> guarded("tick", () -> tick(c)));
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> guarded("save", () -> config.saveProfile(config.activeProfile())));
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Identifier.of("vexoro", "hud"),
            (ctx, tickCounter) -> guarded("hud", () -> {
                MinecraftClient mc = MinecraftClient.getInstance();
                pollMouse();
                if (mc.player != null && !mc.options.hudHidden && mc.currentScreen == null)
                    HUD.render(new Gfx(ctx), mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight(), false);
            }));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient()) combo.hit(System.currentTimeMillis(), (long) (core.modules.get("combo").num("timeout").get() * 1000));
            return ActionResult.PASS;     // never interferes with the attack itself
        });
        // On-screen entry points: required for Android where there is no Right Shift key.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen || screen instanceof GameMenuScreen)
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("VEXORO"),
                    b -> client.setScreen(new ClickGuiScreen(screen))).dimensions(6, 6, 64, 20).build());
        });
    }

    private void guarded(String what, Runnable r) {
        try { r.run(); } catch (Throwable t) { if (diagnostics != null) diagnostics.logCrash(what, t); }
    }

    /** Polled each frame (not each tick) so fast clicking is not under-counted. */
    private void pollMouse() {
        long now = System.currentTimeMillis();
        boolean l = Gfx.mouseDown(0), r = Gfx.mouseDown(1);
        if (l && !leftDown) cpsLeft.click(now);
        if (r && !rightDown) cpsRight.click(now);
        leftDown = l; rightDown = r;
    }

    private void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        pollKeys(mc);
        if (p != null) {
            if (p.age < lastAge) { speed.resetPosition(); }      // new world / respawn
            lastAge = p.age;
            speed.update(p.getX(), p.getZ());
            jumps.update(p.isOnGround(), p.getVelocity().y);
            if (p.hurtTime > 0 && lastHurt == 0) combo.playerHurt();
            lastHurt = p.hurtTime;
            applyToggleSprint(mc, p);
        }
        if (++tickCounter % 20 == 0 && config != null) config.tickAutoSave();
    }

    private void applyToggleSprint(MinecraftClient mc, ClientPlayerEntity p) {
        Module m = core.modules.get("toggle_sprint");
        if (!m.isEnabled() || mc.currentScreen != null) return;
        if (mc.options.forwardKey.isPressed() && !p.isSneaking() && !p.horizontalCollision
            && (p.getHungerManager().getFoodLevel() > 6 || p.getAbilities().allowFlying))
            p.setSprinting(true);
    }

    /** Edge-triggered polling of every bound action. Only runs while no screen is open (the GUI handles its own keys). */
    private void pollKeys(MinecraftClient mc) {
        if (mc.currentScreen != null) { held.clear(); return; }
        int mods = Gfx.modifiers();
        for (KeybindManager.Action a : core.keybinds.actions()) {
            Keybind kb = core.keybinds.get(a.id());
            boolean down = kb.isBound() && Gfx.keyDown(kb.key()) && (mods & ~modBitFor(kb.key())) == kb.mods();
            if (down && held.add(a.id())) fire(mc, a.id());
            else if (!down) held.remove(a.id());
        }
    }

    /** If the bound key is itself a modifier (e.g. Right Shift), ignore its own bit when comparing. */
    private static int modBitFor(int key) {
        return switch (key) { case 340, 344 -> 1; case 341, 345 -> 2; case 342, 346 -> 4; default -> 0; };
    }

    private void fire(MinecraftClient mc, String id) {
        switch (id) {
            case KeybindManager.GUI -> mc.setScreen(new ClickGuiScreen(null));
            case KeybindManager.HUD_EDITOR -> mc.setScreen(new HudEditorScreen(null));
            case KeybindManager.TOGGLE_HUD -> { core.hud.toggleHudVisible(); changed(); }
            case KeybindManager.PANIC -> core.modules.togglePanic();
            case KeybindManager.TOGGLE_SPRINT -> { core.modules.get("toggle_sprint").toggle(); changed(); }
            default -> {
                if (id.startsWith(Core.MODULE_PREFIX)) {
                    Module m = core.modules.get(id.substring(Core.MODULE_PREFIX.length()));
                    if (m != null) { m.toggle(); changed(); }
                }
            }
        }
    }
}
