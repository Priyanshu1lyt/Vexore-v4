package dev.nothearty.vexoro.config;

import dev.nothearty.vexoro.util.Json;

import java.util.*;

/** Client-wide options that are not tied to one module. */
public final class ClientSettings {
    public enum AnimationQuality { OFF, LOW, HIGH }

    public float guiScale = 1.0f;                       // 0.5..2.0
    public boolean compactLayout = false;
    public AnimationQuality animationQuality = AnimationQuality.HIGH;
    public boolean autoSave = true;
    public boolean notifications = true;
    public boolean firstRunDone = false;

    public void reset() {
        guiScale = 1.0f; compactLayout = false; animationQuality = AnimationQuality.HIGH;
        autoSave = true; notifications = true; firstRunDone = false;
    }

    /** Effective animation speed multiplier, combining theme speed and quality. */
    public float animFactor(float themeSpeed) {
        return switch (animationQuality) { case OFF -> 0f; case LOW -> Math.min(themeSpeed, 1f) * 0.5f; case HIGH -> themeSpeed; };
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("guiScale", (double) guiScale); m.put("compactLayout", compactLayout);
        m.put("animationQuality", animationQuality.name()); m.put("autoSave", autoSave);
        m.put("notifications", notifications); m.put("firstRunDone", firstRunDone);
        return m;
    }

    public static List<String> validate(Object section) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> m = Json.map(section);
        if (m == null) { errs.add("settings must be an object"); return errs; }
        if (!(m.get("guiScale") instanceof Number n && n.doubleValue() >= 0.5 && n.doubleValue() <= 2.0))
            errs.add("settings.guiScale must be between 0.5 and 2.0");
        if (m.get("animationQuality") instanceof String s) {
            try { AnimationQuality.valueOf(s); } catch (IllegalArgumentException e) { errs.add("settings.animationQuality must be OFF, LOW or HIGH"); }
        } else errs.add("settings.animationQuality missing");
        for (String k : new String[]{"compactLayout", "autoSave", "notifications", "firstRunDone"})
            if (m.containsKey(k) && !(m.get(k) instanceof Boolean)) errs.add("settings." + k + " must be true/false");
        return errs;
    }

    public boolean fromJson(Object section) {
        if (!validate(section).isEmpty()) return false;
        Map<String, Object> m = Json.map(section);
        guiScale = (float) Json.num(m.get("guiScale"), 1);
        compactLayout = Json.bool(m.get("compactLayout"), false);
        animationQuality = AnimationQuality.valueOf((String) m.get("animationQuality"));
        autoSave = Json.bool(m.get("autoSave"), true);
        notifications = Json.bool(m.get("notifications"), true);
        firstRunDone = Json.bool(m.get("firstRunDone"), false);
        return true;
    }
}
