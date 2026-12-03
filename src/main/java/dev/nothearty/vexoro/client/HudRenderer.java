package dev.nothearty.vexoro.client;

import dev.nothearty.vexoro.Core;
import dev.nothearty.vexoro.hud.HudLayout;
import dev.nothearty.vexoro.modules.Module;
import dev.nothearty.vexoro.tracking.Trackers;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;

import java.time.LocalTime;
import java.util.*;

/**
 * Draws HUD elements. Text elements are rebuilt at most every 100 ms and cached, so a frame costs
 * only a few fills and draws (no per-frame string formatting). Not yet compiled against 1.21.11.
 */
public final class HudRenderer {
    public record Line(String text, int color) {}   // color 0 = use element color

    private static final int PAD = 3;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final long REBUILD_MS = 100;

    private final Map<String, List<Line>> cache = new HashMap<>();
    private long lastBuild;

    /** Draws every visible element. In editor mode disabled modules are shown as dim placeholders. */
    public void render(Gfx g, int sw, int sh, boolean editor) {
        Core core = VexoroClient.core();
        if (!editor && !core.hud.isHudVisible()) return;
        long now = System.currentTimeMillis();
        if (now - lastBuild >= REBUILD_MS) { cache.clear(); lastBuild = now; }
        HudLayout layout = core.hud.active();
        for (Module m : core.modules.all()) {
            if (m.hudId == null) continue;
            HudLayout.ElementState st = layout.get(m.hudId);
            boolean on = m.isEnabled();
            if (!st.visible || (!on && !editor)) continue;
            int[] size = size(g, m.hudId);
            if (size[0] == 0 && !editor) continue;
            int x = (int) Math.round(st.x * sw), y = (int) Math.round(st.y * sh);
            draw(g, m, st, x, y, on);
        }
    }

    private void draw(Gfx g, Module m, HudLayout.ElementState st, int x, int y, boolean on) {
        int[] size = size(g, m.hudId);
        int w = Math.max(size[0], g.width(m.name) + 2 * PAD), h = Math.max(size[1], g.lineHeight() + 2 * PAD);
        g.pushScale(x, y, st.scale);
        if (st.bgOpacity > 0) g.rect(0, 0, w, h, ((int) (st.bgOpacity * 255) << 24));
        if (!on) {
            g.text("[" + m.name + "]", PAD, PAD, 0xFF888888, false);
        } else if (m.hudId.equals("keystrokes")) {
            drawKeystrokes(g, m);
        } else if (m.hudId.equals("armor")) {
            drawArmor(g, m, st);
        } else {
            int ty = PAD;
            for (Line l : lines(m)) {
                g.text(l.text(), PAD, ty, l.color() != 0 ? l.color() : st.color, st.shadow);
                ty += g.lineHeight() + st.spacing;
            }
        }
        g.pop();
    }

    /** Width/height in pixels at scale 1 (editor uses this for hit-testing and guides). */
    public int[] size(Gfx g, String hudId) {
        Core core = VexoroClient.core();
        Module m = null;
        for (Module c : core.modules.all()) if (hudId.equals(c.hudId)) m = c;
        if (m == null) return new int[]{0, 0};
        HudLayout.ElementState st = core.hud.active().get(hudId);
        if (hudId.equals("keystrokes")) return new int[]{3 * 18 + 4 + 2 * PAD, keystrokesHeight(m) + 2 * PAD};
        if (hudId.equals("armor")) return new int[]{16 + 4 + g.width("100%") + 2 * PAD, 4 * (16 + st.spacing) + PAD};
        List<Line> ls = lines(m);
        if (ls.isEmpty()) return new int[]{0, 0};
        int w = 0;
        for (Line l : ls) w = Math.max(w, g.width(l.text()));
        return new int[]{w + 2 * PAD, ls.size() * (g.lineHeight() + st.spacing) - st.spacing + 2 * PAD};
    }

    // ------------------------------------------------------------------ content
    private List<Line> lines(Module m) {
        return cache.computeIfAbsent(m.id, k -> build(m));
    }

    private List<Line> build(Module m) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        List<Line> out = new ArrayList<>();
        if (p == null) return out;
        long now = System.currentTimeMillis();
        switch (m.id) {
            case "fps" -> {
                int fps = mc.getCurrentFps();
                int col = !m.bool("colorize").get() ? 0 : fps >= 60 ? 0xFF55FF55 : fps >= 30 ? 0xFFFFFF55 : 0xFFFF5555;
                out.add(new Line(fps + " FPS", col));
            }
            case "cps" -> {
                String s = "CPS: " + VexoroClient.cpsLeft.get(now);
                if (m.bool("right").get()) s += " | " + VexoroClient.cpsRight.get(now);
                out.add(new Line(s, 0));
            }
            case "combo" -> out.add(new Line("Combo: " + VexoroClient.combo.get(now, (long) (m.num("timeout").get() * 1000)), 0));
            case "coords" -> {
                int d = m.num("decimals").i();
                out.add(new Line("XYZ: " + Trackers.decimals(p.getX(), d) + " / " + Trackers.decimals(p.getY(), d) + " / " + Trackers.decimals(p.getZ(), d), 0));
            }
            case "direction" -> out.add(new Line(Trackers.compass(p.getYaw()) + " (" + Math.round(((p.getYaw() % 360) + 360) % 360) + "\u00B0)", 0));
            case "biome" -> {
                var key = mc.world == null ? Optional.<net.minecraft.registry.RegistryKey<net.minecraft.world.biome.Biome>>empty() : mc.world.getBiome(p.getBlockPos()).getKey();
                key.ifPresent(k -> out.add(new Line("Biome: " + pretty(k.getValue().getPath()), 0)));
            }
            case "ping" -> {
                if (!mc.isInSingleplayer() && mc.getNetworkHandler() != null) {
                    var e = mc.getNetworkHandler().getPlayerListEntry(p.getUuid());
                    if (e != null) out.add(new Line("Ping: " + e.getLatency() + " ms", 0));
                }
            }
            case "session" -> out.add(new Line("Session: " + Trackers.duration(VexoroClient.session.elapsedMs(now)), 0));
            case "clock" -> out.add(new Line(Trackers.clock(LocalTime.now(), m.mode("format").get().equals("12h"), m.bool("seconds").get()), 0));
            case "speed" -> {
                boolean kmh = m.mode("unit").get().equals("km/h");
                double v = kmh ? VexoroClient.speed.kmh() : VexoroClient.speed.blocksPerSecond();
                out.add(new Line(Trackers.decimals(v, m.num("decimals").i()) + (kmh ? " km/h" : " b/s"), 0));
            }
            case "jumps" -> out.add(new Line("Jumps: " + VexoroClient.jumps.get(), 0));
            case "movement" -> {
                out.add(new Line(p.isOnGround() ? "Ground" : "Air", 0));
                if (p.isSprinting()) out.add(new Line("Sprinting", 0xFF55FF55));
                if (p.isSneaking()) out.add(new Line("Sneaking", 0xFFFFFF55));
                if (VexoroClient.core().modules.get("toggle_sprint").isEnabled() && VexoroClient.core().modules.get("toggle_sprint").bool("indicator").get())
                    out.add(new Line("[Sprint toggled]", 0xFFAAAAAA));
            }
            case "health" -> out.add(new Line("Health: " + Trackers.decimals(p.getHealth(), 1) + " / " + Trackers.decimals(p.getMaxHealth(), 0), p.getHealth() <= 6 ? 0xFFFF5555 : 0));
            case "hunger" -> out.add(new Line("Hunger: " + p.getHungerManager().getFoodLevel() + " / 20", 0));
            default -> { }
        }
        return out;
    }

    private static String pretty(String path) {
        StringBuilder b = new StringBuilder();
        for (String part : path.split("_")) { if (b.length() > 0) b.append(' '); b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)); }
        return b.toString();
    }

    // ------------------------------------------------------------------ special elements
    private int keystrokesHeight(Module m) {
        int h = 2 * 18 + 2;
        if (m.bool("space").get()) h += 12 + 2;
        if (m.bool("mouse").get()) h += 18 + 2;
        return h;
    }

    private void key(Gfx g, int x, int y, int w, int h, String label, boolean down) {
        g.rect(x, y, w, h, down ? 0xCCFFFFFF : 0x80000000);
        g.text(label, x + (w - g.width(label)) / 2, y + (h - g.lineHeight()) / 2 + 1, down ? 0xFF000000 : 0xFFFFFFFF, false);
    }

    private void drawKeystrokes(Gfx g, Module m) {
        var o = MinecraftClient.getInstance().options;
        int x = PAD, y = PAD;
        key(g, x + 20, y, 18, 18, "W", o.forwardKey.isPressed());
        key(g, x, y + 20, 18, 18, "A", o.leftKey.isPressed());
        key(g, x + 20, y + 20, 18, 18, "S", o.backKey.isPressed());
        key(g, x + 40, y + 20, 18, 18, "D", o.rightKey.isPressed());
        y += 40;
        if (m.bool("space").get()) { key(g, x, y, 58, 12, "SPACE", o.jumpKey.isPressed()); y += 14; }
        if (m.bool("mouse").get()) {
            long now = System.currentTimeMillis();
            key(g, x, y, 28, 18, "L " + VexoroClient.cpsLeft.get(now), VexoroClient.leftDown);
            key(g, x + 30, y, 28, 18, "R " + VexoroClient.cpsRight.get(now), VexoroClient.rightDown);
        }
    }

    private void drawArmor(Gfx g, Module m, HudLayout.ElementState st) {
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p == null) return;
        String mode = m.mode("durability").get();
        int y = PAD;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = p.getEquippedStack(slot);
            if (!s.isEmpty()) {
                g.c.drawItem(s, PAD, y);
                if (s.isDamageable() && !mode.equals("off")) {
                    int max = s.getMaxDamage(), left = max - s.getDamage();
                    String t = mode.equals("percent") ? Math.round(100f * left / max) + "%" : String.valueOf(left);
                    int col = left * 4 < max ? 0xFFFF5555 : left * 2 < max ? 0xFFFFFF55 : st.color;
                    g.text(t, PAD + 20, y + 4, col, st.shadow);
                }
            }
            y += 16 + st.spacing;
        }
    }
}
