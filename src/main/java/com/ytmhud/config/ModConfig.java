package com.ytmhud.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class ModConfig {
    public enum HudPosition {
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
    }

    public enum HudTheme {
        MODERN_DARK, GLASSMORPHISM, CYBERPUNK_NEON, MINECRAFT_RPG, VINYL_RECORD
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ModConfig INSTANCE = new ModConfig();

    public boolean enabled = true;
    public HudPosition position = HudPosition.TOP_LEFT;
    public HudTheme theme = HudTheme.MODERN_DARK;
    public boolean dynamicIsland = false;
    public boolean showLyrics = true;
    public int offsetX = 10;
    public int offsetY = 10;
    public int cardWidth = 220;
    public int cardHeight = 48;
    public boolean showAlbumArt = true;
    public boolean showProgressBar = true;
    public boolean autoHide = false;
    public int autoHideDurationSeconds = 5;

    // Feature 1: Ambilight / Dynamic RGB Glow
    public boolean glowEffect = true;

    // Feature 4: Dimension/Atmospheric Adaptation for Glow (Nether/End/Night)
    public boolean dimensionAdaptation = true;

    // Feature 4: Cinematic Toast Animation on song change
    public boolean cinematicAnimation = true;

    // Feature 7: Discord Rich Presence
    public boolean discordRpc = true;

    // Feature 6: Music Stats
    public long totalListeningSeconds = 0;
    public int songsPlayedCount = 0;
    public Map<String, Integer> topArtists = new HashMap<>();

    public static ModConfig get() {
        return INSTANCE;
    }

    public static void load() {
        File configFile = getConfigFile();
        if (configFile.exists()) {
            try (FileReader reader = new FileReader(configFile)) {
                INSTANCE = GSON.fromJson(reader, ModConfig.class);
                if (INSTANCE == null) {
                    INSTANCE = new ModConfig();
                }
            } catch (Exception e) {
                INSTANCE = new ModConfig();
            }
        } else {
            INSTANCE = new ModConfig();
        }

        if (INSTANCE.position == null) INSTANCE.position = HudPosition.TOP_LEFT;
        if (INSTANCE.theme == null) INSTANCE.theme = HudTheme.MODERN_DARK;
        if (INSTANCE.topArtists == null) INSTANCE.topArtists = new HashMap<>();
        INSTANCE.save();
    }

    // ---- Dirty-flag auto-save: never block the game thread ----
    private volatile boolean dirty = false;
    private long lastAutoSaveMs = 0;
    private static final long AUTO_SAVE_INTERVAL_MS = 30_000; // Save at most every 30 seconds

    /** Call from game thread – just marks dirty, never writes disk. */
    public void saveLater() {
        dirty = true;
    }

    /** Call from any background thread to flush if dirty. */
    public void flushIfDirty() {
        if (!dirty) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoSaveMs < AUTO_SAVE_INTERVAL_MS) return;
        dirty = false;
        lastAutoSaveMs = now;
        save();
    }

    public void save() {
        if (this.position == null) this.position = HudPosition.TOP_LEFT;
        if (this.theme == null) this.theme = HudTheme.MODERN_DARK;
        if (this.topArtists == null) this.topArtists = new HashMap<>();

        File configFile = getConfigFile();
        configFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(configFile)) {
            GSON.toJson(this, writer);
        } catch (IOException ignored) {}
    }

    public void recordSongPlay(String artist) {
        songsPlayedCount++;
        if (artist != null && !artist.trim().isEmpty()) {
            String clean = artist.trim();
            topArtists.put(clean, topArtists.getOrDefault(clean, 0) + 1);
        }
        saveLater(); // Non-blocking: just marks dirty, background thread saves later
    }

    public void addListeningTime(long seconds) {
        totalListeningSeconds += seconds;
    }


    public String getTopArtist() {
        if (topArtists == null || topArtists.isEmpty()) return "Henuz Yok";
        String best = "Henuz Yok";
        int max = 0;
        for (Map.Entry<String, Integer> e : topArtists.entrySet()) {
            if (e.getValue() >= max && max == 0) {
                max = e.getValue();
                best = e.getKey();
            } else if (e.getValue() > max) {
                max = e.getValue();
                best = e.getKey();
            }
        }
        if (best.equals("Henuz Yok") && !topArtists.isEmpty()) {
            best = topArtists.keySet().iterator().next();
        }
        return best + " (" + (max > 0 ? max : 1) + " sarki)";
    }

    public String getFormattedTotalTime() {
        long hours = totalListeningSeconds / 3600;
        long minutes = (totalListeningSeconds % 3600) / 60;
        if (hours > 0) {
            return hours + " sa " + minutes + " dk";
        }
        return minutes + " dk";
    }

    private static File getConfigFile() {
        return new File(FabricLoader.getInstance().getConfigDir().toFile(), "ytmusic-hud.json");
    }
}
