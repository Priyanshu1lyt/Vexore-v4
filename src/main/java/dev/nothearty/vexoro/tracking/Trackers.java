package dev.nothearty.vexoro.tracking;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Pure-logic statistics used by HUD elements. All take timestamps/positions as arguments so they
 * can be unit-tested without the game and cost almost nothing per frame.
 */
public final class Trackers {
    private Trackers() {}

    /** Clicks per second over a sliding one-second window. */
    public static final class Cps {
        private final ArrayDeque<Long> clicks = new ArrayDeque<>();
        public void click(long nowMs) { clicks.addLast(nowMs); prune(nowMs); }
        public int get(long nowMs) { prune(nowMs); return clicks.size(); }
        private void prune(long now) { while (!clicks.isEmpty() && now - clicks.peekFirst() >= 1000) clicks.pollFirst(); }
        public void reset() { clicks.clear(); }
    }

    /** Counts consecutive hits the local player lands; resets on timeout or when the player is hurt. */
    public static final class Combo {
        private int count; private long lastHit;
        public void hit(long nowMs, long timeoutMs) {
            if (count > 0 && nowMs - lastHit > timeoutMs) count = 0;
            count++; lastHit = nowMs;
        }
        public void playerHurt() { count = 0; }
        public int get(long nowMs, long timeoutMs) {
            if (count > 0 && nowMs - lastHit > timeoutMs) count = 0;
            return count;
        }
    }

    /** Counts ground -> air transitions caused by an upward velocity (a jump). */
    public static final class Jumps {
        private boolean wasOnGround = true; private int count;
        public void update(boolean onGround, double velocityY) {
            if (wasOnGround && !onGround && velocityY > 0.1) count++;
            wasOnGround = onGround;
        }
        public int get() { return count; }
        public void reset() { count = 0; wasOnGround = true; }
    }

    /** Horizontal speed from per-tick positions (20 ticks per second), lightly smoothed. */
    public static final class Speed {
        private double px, pz, blocksPerSecond; private boolean has;
        public void update(double x, double z) {
            if (has) {
                double inst = Math.hypot(x - px, z - pz) * 20.0;
                blocksPerSecond = blocksPerSecond * 0.5 + inst * 0.5;
                if (inst == 0 && blocksPerSecond < 0.05) blocksPerSecond = 0;
            }
            px = x; pz = z; has = true;
        }
        /** Call after teleports/dimension changes so one huge jump is not reported as speed. */
        public void resetPosition() { has = false; blocksPerSecond = 0; }
        public double blocksPerSecond() { return blocksPerSecond; }
        public double kmh() { return blocksPerSecond * 3.6; }
    }

    public static final class Session {
        private final long start;
        public Session(long startMs) { start = startMs; }
        public long elapsedMs(long now) { return Math.max(0, now - start); }
    }

    // ---------------- formatting helpers ----------------
    public static String duration(long ms) {
        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s % 60) : String.format(Locale.ROOT, "%02d:%02d", m, s % 60);
    }

    public static String decimals(double v, int places) { return String.format(Locale.ROOT, "%." + Math.max(0, places) + "f", v); }

    /** Compass label from a Minecraft yaw (0 = south, 90 = west, 180 = north, 270 = east). */
    public static String compass(float yaw) {
        double y = ((yaw % 360) + 360) % 360;
        String[] n = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        return n[(int) Math.floor((y + 22.5) / 45.0) % 8];
    }

    public static String clock(java.time.LocalTime t, boolean twelveHour, boolean seconds) {
        int h = t.getHour();
        String suffix = "";
        if (twelveHour) { suffix = h >= 12 ? " PM" : " AM"; h = h % 12 == 0 ? 12 : h % 12; }
        String base = twelveHour ? String.format(Locale.ROOT, "%d:%02d", h, t.getMinute()) : String.format(Locale.ROOT, "%02d:%02d", h, t.getMinute());
        if (seconds) base += String.format(Locale.ROOT, ":%02d", t.getSecond());
        return base + suffix;
    }
}
