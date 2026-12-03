# VEXORO V4

Premium client-side Minecraft Fabric mod (HUD, Click GUI, themes, profiles). By **NotHeartYT**.
Target: Minecraft Java 1.21.11 · Fabric · Java 21 · Android + PC. Original code and assets; no Vape code.

> **Status: work in progress. No JAR has been built yet.**
> The logic layer is compiled and tested (151 checks pass in the author's sandbox).
> The Fabric layer (Click GUI, HUD, editor) has **never been compiled against real Minecraft 1.21.11 or launched**.
> Nothing has been tested on Mojo, Zailth, Android or PC.

## Scope
Client-side utilities, HUD and visualization only. No KillAura, auto-aim, anti-cheat bypass, or server automation.

## Build
GitHub Actions builds the JAR automatically on every push: open the **Actions** tab, open the latest run,
and download the **VEXORO-V4-jar** artifact. Local build: JDK 21 + `gradle build` (Gradle 9.2.1).

## Config
`config/vexoro/` : `client.json`, `profiles/`, `backups/`, `themes/`, `crash-logs/`.
Open the menu with **Right Shift**, or the **VEXORO** button on the title / pause screen (use this on Android).
