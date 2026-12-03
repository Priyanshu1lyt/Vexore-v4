package dev.nothearty.vexoro.util;

import dev.nothearty.vexoro.Core;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Crash logging + environment report. The game layer adds Minecraft/Fabric/launcher details via {@link #extra}. */
public final class Diagnostics {
    private final Path crashDir;
    private final Map<String, String> extra = new LinkedHashMap<>();
    private static final int MAX_LOGS = 20;

    public Diagnostics(Path crashDir) { this.crashDir = crashDir; }

    /** Adds a line to the diagnostics report (e.g. "Minecraft" -> "1.21.11"). */
    public void extra(String key, String value) { extra.put(key, value); }

    public Map<String, String> collect() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("Client", Core.NAME + " " + Core.VERSION + " by " + Core.AUTHOR);
        m.put("Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        m.put("OS", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        Runtime r = Runtime.getRuntime();
        m.put("Memory", ((r.totalMemory() - r.freeMemory()) >> 20) + " MB used / " + (r.maxMemory() >> 20) + " MB max");
        m.put("Processors", String.valueOf(r.availableProcessors()));
        m.putAll(extra);
        return m;
    }

    /** Warnings about environment conditions that are likely to hurt, e.g. low memory. */
    public List<String> warnings() {
        List<String> w = new ArrayList<>();
        long maxMb = Runtime.getRuntime().maxMemory() >> 20;
        if (maxMb < 1024) w.add("Low memory: only " + maxMb + " MB available to the JVM. Enable low-quality animations and disable optional visuals.");
        if (Runtime.version().feature() < 21) w.add("Java " + Runtime.version().feature() + " detected; VEXORO V4 targets Java 21.");
        return w;
    }

    public String report() {
        StringBuilder b = new StringBuilder();
        collect().forEach((k, v) -> b.append(k).append(": ").append(v).append('\n'));
        for (String w : warnings()) b.append("WARNING: ").append(w).append('\n');
        return b.toString();
    }

    /** Writes a crash log and returns its path, or null if even that failed (never throws). */
    public Path logCrash(String context, Throwable t) {
        try {
            Files.createDirectories(crashDir);
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
            Path p = crashDir.resolve("vexoro-" + ts + ".log");
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            Files.writeString(p, "VEXORO crash log\nContext: " + context + "\n\n" + report() + "\n" + sw, StandardCharsets.UTF_8);
            prune();
            return p;
        } catch (Throwable ignored) { return null; }
    }

    /** Crash logs, newest first. */
    public List<Path> listLogs() {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(crashDir)) return out;
        try (var s = Files.list(crashDir)) { s.filter(p -> p.getFileName().toString().startsWith("vexoro-")).forEach(out::add); }
        catch (IOException ignored) { }
        out.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
        return out;
    }

    /** Reads at most maxChars of a log for the in-game viewer. */
    public String read(Path log, int maxChars) {
        try {
            String s = Files.readString(log, StandardCharsets.UTF_8);
            return s.length() > maxChars ? s.substring(0, maxChars) + "\n... (truncated)" : s;
        } catch (IOException e) { return "Could not read log: " + e.getMessage(); }
    }

    private void prune() {
        List<Path> logs = listLogs();
        for (int i = MAX_LOGS; i < logs.size(); i++) { try { Files.deleteIfExists(logs.get(i)); } catch (IOException ignored) { } }
    }
}
