package com.ytmhud.render;

import com.ytmhud.api.TrackData;
import com.ytmhud.config.ModConfig;
import com.ytmhud.lyrics.LyricsManager;
import com.ytmhud.texture.CoverArtManager;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.DeltaTracker;

public class YTMHudRenderer implements net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement {
    private final CoverArtManager coverArtManager;
    private final LyricsManager lyricsManager;
    private TrackData currentTrack = TrackData.empty();
    private String lastSongTitle = "";
    private long lastSongChangeTime = 0;
    private float vinylAngle = 0.0f;
    private long lastVinylTime = System.currentTimeMillis();
    private long lastListeningTick = System.currentTimeMillis();

    // Cached animation values â€“ recalculated max every 50ms, not every frame
    private float cachedGlowPulse = 0.8f;
    private float[] cachedEqWaves = {0.5f, 0.7f, 0.4f};
    private long lastAnimCacheTime = 0;
    private static final long ANIM_CACHE_MS = 50;

    public YTMHudRenderer(CoverArtManager coverArtManager) {
        this.coverArtManager = coverArtManager;
        this.lyricsManager = new LyricsManager();
    }

    public void updateTrack(TrackData trackData) {
        this.currentTrack = trackData;
        if (trackData.hasSong()) {
            String songKey = trackData.getTitle() + "_" + trackData.getAuthor();
            if (!songKey.equals(lastSongTitle)) {
                this.lastSongTitle = songKey;
                this.lastSongChangeTime = System.currentTimeMillis();
                if (!songKey.equals(coverArtManager.getLoadedSongKey())) {
                    coverArtManager.clearCover();
                }
                lyricsManager.updateSong(trackData.getTitle(), trackData.getAuthor());

                // Feature 6: Record song played in stats
                ModConfig.get().recordSongPlay(trackData.getAuthor());
            }
            if (trackData.getCoverUrl() != null && !trackData.getCoverUrl().isEmpty()) {
                coverArtManager.updateCover(trackData.getCoverUrl(), songKey);
            }
            com.ytmhud.discord.DiscordRpcManager.updatePresence(trackData);
        } else {
            coverArtManager.clearCover();
            lyricsManager.clear();
            com.ytmhud.discord.DiscordRpcManager.clearPresence();
        }
    }

    @Override
    public void extractRenderState(GuiGraphics context, DeltaTracker tickCounter) {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null) {
                return;
            }

            ModConfig config = ModConfig.get();
            if (!config.enabled || !currentTrack.hasSong()) {
                return;
            }

            long now = System.currentTimeMillis();

            // Update animation cache at most every 50ms (not every frame)
            if (now - lastAnimCacheTime >= ANIM_CACHE_MS) {
                lastAnimCacheTime = now;
                cachedGlowPulse = 0.6f + 0.4f * (float) Math.sin(now / 400.0);
                if (!currentTrack.isPaused()) {
                    for (int i = 0; i < 3; i++) {
                        cachedEqWaves[i] = (float) Math.abs(Math.sin((now / 140.0) + (i * 1.5)));
                    }
                }
            }

            // Track total listening time
            if (!currentTrack.isPaused() && now - lastListeningTick >= 1000) {
                long secondsPassed = (now - lastListeningTick) / 1000;
                config.addListeningTime(secondsPassed);
                lastListeningTick = now;
            } else if (currentTrack.isPaused()) {
                lastListeningTick = now;
            }

            long elapsed = now - lastSongChangeTime;
            if (config.autoHide && elapsed > config.autoHideDurationSeconds * 1000L) {
                return;
            }

            int screenWidth = client.getWindow().getGuiScaledWidth();
            int screenHeight = client.getWindow().getGuiScaledHeight();

            long dt = now - lastVinylTime;
            lastVinylTime = now;
            if (!currentTrack.isPaused()) {
                vinylAngle = (vinylAngle + (dt * 0.15f)) % 360.0f;
            }

            if (config.dynamicIsland) {
                renderDynamicIsland(context, client.font, screenWidth, elapsed, config);
                renderLyricsIfEnabled(context, client.font, (screenWidth - 260) / 2, 36, 260, config);
                return;
            }

            int cardWidth = Math.max(config.cardWidth, 220);
            int cardHeight = Math.max(config.cardHeight, 48);

            // Feature 4: Cinematic Toast Animation (Smooth Spring / Ease-Out Bounce)
            float animProgress = Math.min(1.0f, (float) elapsed / 700.0f);
            float ease;
            if (config.cinematicAnimation) {
                // Overshoot bounce effect
                float c4 = (float) ((2.0 * Math.PI) / 3.0);
                if (animProgress >= 1.0f) {
                    ease = 1.0f;
                } else {
                    ease = (float) (Math.pow(2, -10 * animProgress) * Math.sin((animProgress * 10 - 0.75) * c4) + 1);
                }
            } else {
                ease = 1.0f - (float) Math.pow(1.0f - animProgress, 3);
            }

            int targetX, targetY;
            switch (config.position) {
                case TOP_RIGHT:
                    targetX = (int) (screenWidth - (cardWidth + config.offsetX) * ease);
                    targetY = config.offsetY;
                    break;
                case BOTTOM_LEFT:
                    targetX = (int) (-cardWidth + (cardWidth + config.offsetX) * ease);
                    targetY = screenHeight - cardHeight - config.offsetY;
                    break;
                case BOTTOM_RIGHT:
                    targetX = (int) (screenWidth - (cardWidth + config.offsetX) * ease);
                    targetY = screenHeight - cardHeight - config.offsetY;
                    break;
                case TOP_LEFT:
                default:
                    targetX = (int) (-cardWidth + (cardWidth + config.offsetX) * ease);
                    targetY = config.offsetY;
                    break;
            }

            renderThemedCard(context, client.font, targetX, targetY, cardWidth, cardHeight, config);
            renderLyricsIfEnabled(context, client.font, targetX, targetY + cardHeight + 4, cardWidth, config);
        } catch (Throwable e) {
            System.err.println("[Music HUD] Render error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void renderLyricsIfEnabled(GuiGraphics context, Font textRenderer, int x, int y, int width, ModConfig config) {
        if (!config.showLyrics) return;

        double liveSeconds = currentTrack.getProgressSeconds();
        String currentLyric = lyricsManager.getCurrentLyric(liveSeconds);
        if (currentLyric == null || currentLyric.trim().isEmpty()) {
            return;
        }

        String fullText = "\u266B " + currentLyric.trim();
        int totalTextW = textRenderer.width(fullText);
        if (totalTextW <= 0) return;

        int startX = x + Math.max(0, (width - totalTextW) / 2);

        int accent = coverArtManager.getDominantColor();
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;

        int pad = 8;
        int pillX1 = startX - pad;
        int pillY1 = y - 2;
        int pillX2 = startX + totalTextW + pad;
        int pillY2 = y + 12;

        int topBorderColor = (0xCC << 24) | (r << 16) | (g << 8) | b;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            topBorderColor = 0xFF00FFFF;
        }

        DrawHelper.fillSafe(context, pillX1, pillY1, pillX2, pillY2, 0xF0080A0E);
        DrawHelper.fillSafe(context, pillX1, pillY1, pillX2, pillY1 + 1, topBorderColor);
        DrawHelper.fillSafe(context, pillX1, pillY2 - 1, pillX2, pillY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, pillX1, pillY1, pillX1 + 1, pillY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, pillX2 - 1, pillY1, pillX2, pillY2, 0x44FFFFFF);

        int textColor = (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) ? 0xFF00FFFF : 0xFFFFFFFF;
        DrawHelper.drawComponentSafe(context, textRenderer, fullText, startX, y + 1, textColor, true);
    }

    private void renderDynamicIsland(GuiGraphics context, Font textRenderer, int screenWidth, long elapsed, ModConfig config) {
        int pillWidth = 200;
        int pillHeight = 26;
        int x = (screenWidth - pillWidth) / 2;
        int y = 6;

        int accent = coverArtManager.getDominantColor();
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;

        int pillBg = 0xF505070A;
        int pillBorder = (0x66 << 24) | (r << 16) | (g << 8) | b;

        DrawHelper.fillSafe(context, x + 3, y, x + pillWidth - 3, y + pillHeight, pillBg);
        DrawHelper.fillSafe(context, x + 1, y + 2, x + pillWidth - 1, y + pillHeight - 2, pillBg);
        DrawHelper.fillSafe(context, x, y + 4, x + pillWidth, y + pillHeight - 4, pillBg);

        DrawHelper.fillSafe(context, x + 3, y, x + pillWidth - 3, y + 1, pillBorder);
        DrawHelper.fillSafe(context, x + 3, y + pillHeight - 1, x + pillWidth - 3, y + pillHeight, pillBorder);
        DrawHelper.fillSafe(context, x, y + 4, x + 1, y + pillHeight - 4, pillBorder);
        DrawHelper.fillSafe(context, x + pillWidth - 1, y + 4, x + pillWidth, y + pillHeight - 4, pillBorder);

        int coverSize = 18;
        int coverX = x + 5;
        int coverY = y + 4;

        if (config.showAlbumArt) {
            int coverBorderColor = (0x66 << 24) | (r << 16) | (g << 8) | b;
            DrawHelper.fillSafe(context, coverX - 1, coverY - 1, coverX + coverSize + 1, coverY + coverSize + 1, coverBorderColor);

            boolean coverDrawn = false;
            if (coverArtManager.hasCover()) {
                coverDrawn = DrawHelper.drawTextureSafe(
                        context, CoverArtManager.COVER_TEXTURE_ID,
                        coverX, coverY, 0.0f, 0.0f, coverSize, coverSize, coverSize, coverSize
                );
            }
            if (!coverDrawn) {
                DrawHelper.fillSafe(context, coverX, coverY, coverX + coverSize, coverY + coverSize, 0xCC1E2028);
                DrawHelper.drawComponentSafe(context, textRenderer, "\u266B", coverX + 5, coverY + 4, accent, true);
            }
        }

        int textX = config.showAlbumArt ? (coverX + coverSize + 7) : (x + 8);
        String title = truncate(currentTrack.getTitle(), 13);
        String artist = truncate(currentTrack.getAuthor(), 11);
        DrawHelper.drawComponentSafe(context, textRenderer, title, textX, y + 4, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, textRenderer, "\u00a77" + artist, textX, y + 14, 0xFFA0AAB8, false);

        int rightX = x + pillWidth - 8;
        long time = System.currentTimeMillis();
        boolean isPlaying = !currentTrack.isPaused();

        for (int i = 0; i < 3; i++) {
            int barH = 2;
            if (isPlaying) {
                float wave = (float) Math.sin((time / 140.0) + (i * 1.5));
                barH = 2 + (int) (Math.abs(wave) * 6);
            }
            int barX = rightX - 22 + (i * 4);
            int barY = y + pillHeight - 8 - barH;
            int eqBarColor = (0xEE << 24) | (r << 16) | (g << 8) | b;
            DrawHelper.fillSafe(context, barX, barY, barX + 2, y + pillHeight - 8, eqBarColor);
        }

        String playIcon = currentTrack.isPaused() ? "\u25B6" : "||";
        int iconOffset = currentTrack.isPaused() ? 1 : 0;
        DrawHelper.drawComponentSafe(context, textRenderer, playIcon, rightX - 7 + iconOffset, y + 8, (0xFF << 24) | (r << 16) | (g << 8) | b, false);
    }

    private void renderThemedCard(GuiGraphics context, Font textRenderer, int x, int y, int width, int height, ModConfig config) {
        int accent = coverArtManager.getDominantColor();
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;

        // Feature 4: Dimension/Atmospheric Adaptation
        if (config.dimensionAdaptation) {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc.level != null) {
                    String dimKey = mc.level.dimension().location().getPath().toLowerCase();
                    if (dimKey.contains("nether")) {
                        // Nether: Warm Lava Ember Glow
                        r = (int) (r * 0.4 + 255 * 0.6);
                        g = (int) (g * 0.4 + 60 * 0.6);
                        b = (int) (b * 0.4 + 10 * 0.6);
                    } else if (dimKey.contains("end")) {
                        // The End: Mystic Ender Dragon / Void Purple Glow
                        r = (int) (r * 0.4 + 180 * 0.6);
                        g = (int) (g * 0.4 + 40 * 0.6);
                        b = (int) (b * 0.4 + 240 * 0.6);
                    } else if (!mc.level.isDay()) {
                        // Nighttime: Deep Starlight Indigo Atmosphere
                        r = (int) (r * 0.6 + 40 * 0.4);
                        g = (int) (g * 0.6 + 90 * 0.4);
                        b = (int) (b * 0.6 + 230 * 0.4);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Feature 1: Dynamic RGB / Ambilight Halo Glow
        if (config.glowEffect) {
            float pulse = cachedGlowPulse;
            int glowAlpha = (int) (38 * pulse);
            int glowAlphaOuter = (int) (20 * pulse);

            int ambilightColor = (glowAlpha << 24) | (r << 16) | (g << 8) | b;
            int ambilightOuterColor = (glowAlphaOuter << 24) | (r << 16) | (g << 8) | b;

            // Outer layer glow
            DrawHelper.fillSafe(context, x - 4, y - 4, x + width + 4, y + height + 4, ambilightOuterColor);
            // Inner layer glow
            DrawHelper.fillSafe(context, x - 2, y - 2, x + width + 2, y + height + 2, ambilightColor);
        }

        int bgColor = 0xE60E1015;
        int borderColor = (0x44 << 24) | (r << 16) | (g << 8) | b;
        int titleColor = 0xFFFFFFFF;
        int artistColor = 0xFFA0AAB8;

        switch (config.theme) {
            case GLASSMORPHISM:
                bgColor = 0x88121824;
                borderColor = 0x66FFFFFF;
                break;
            case CYBERPUNK_NEON:
                bgColor = 0xF8030508;
                borderColor = (0xFF << 24) | (r << 16) | (g << 8) | b;
                titleColor = 0xFF00FFFF;
                artistColor = 0xFFFF007F;
                break;
            case MINECRAFT_RPG:
                bgColor = 0xF526180E;
                borderColor = 0xFF8B5A2B;
                titleColor = 0xFFFFAA00;
                artistColor = 0xFFFFFF55;
                break;
            case VINYL_RECORD:
                bgColor = 0xF2101115;
                borderColor = 0xFF4A4D55;
                titleColor = 0xFFE0E5EC;
                artistColor = 0xFF9098A4;
                break;
            case MODERN_DARK:
            default:
                bgColor = 0xE60E1015;
                borderColor = (0x44 << 24) | (r << 16) | (g << 8) | b;
                break;
        }

        DrawHelper.fillSafe(context, x + 3, y, x + width - 3, y + height, bgColor);
        DrawHelper.fillSafe(context, x, y + 3, x + width, y + height - 3, bgColor);

        if (config.theme == ModConfig.HudTheme.GLASSMORPHISM) {
            DrawHelper.fillSafe(context, x + 3, y + 1, x + width - 3, y + 2, 0x88FFFFFF);
        } else if (config.theme != ModConfig.HudTheme.MINECRAFT_RPG && config.theme != ModConfig.HudTheme.VINYL_RECORD) {
            int glowColor = (0x1A << 24) | (r << 16) | (g << 8) | b;
            DrawHelper.fillSafe(context, x + 3, y + 2, x + width - 3, y + height - 2, glowColor);
        }

        DrawHelper.fillSafe(context, x + 3, y, x + width - 3, y + 1, borderColor);
        DrawHelper.fillSafe(context, x + 3, y + height - 1, x + width - 3, y + height, borderColor);
        DrawHelper.fillSafe(context, x, y + 3, x + 1, y + height - 3, borderColor);
        DrawHelper.fillSafe(context, x + width - 1, y + 3, x + width, y + height - 3, borderColor);

        int coverMargin = 6;
        int coverSize = height - (coverMargin * 2) - 4;
        int coverX = x + coverMargin;
        int coverY = y + coverMargin;

        if (config.showAlbumArt) {
            if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
                int radius = coverSize / 2;
                int centerX = coverX + radius;
                int centerY = coverY + radius;

                DrawHelper.fillSafe(context, coverX - 2, coverY - 2, coverX + coverSize + 2, coverY + coverSize + 2, 0xFF0A0A0C);
                DrawHelper.fillSafe(context, coverX - 1, coverY - 1, coverX + coverSize + 1, coverY + coverSize + 1, 0xFF1C1D21);

                boolean coverDrawn = false;
                if (coverArtManager.hasCover()) {
                    coverDrawn = DrawHelper.drawTextureSafe(
                            context, CoverArtManager.COVER_TEXTURE_ID,
                            coverX + 2, coverY + 2, 0.0f, 0.0f, coverSize - 4, coverSize - 4, coverSize - 4, coverSize - 4
                    );
                }

                if (!coverDrawn) {
                    DrawHelper.fillSafe(context, coverX + 2, coverY + 2, coverX + coverSize - 2, coverY + coverSize - 2, 0xCC1E2028);
                    DrawHelper.drawComponentSafe(context, textRenderer, "\u266B", coverX + (coverSize / 2) - 3, coverY + (coverSize / 2) - 4, accent, true);
                }

                float rad = (float) Math.toRadians(vinylAngle);
                int sx = (int) (Math.cos(rad) * (radius - 2));
                int sy = (int) (Math.sin(rad) * (radius - 2));

                DrawHelper.fillSafe(context, centerX + sx - 1, centerY + sy - 1, centerX + sx + 2, centerY + sy + 2, 0x99FFFFFF);
                DrawHelper.fillSafe(context, centerX - sx - 1, centerY - sy - 1, centerX - sx + 2, centerY - sy + 2, 0x99FFFFFF);

                DrawHelper.fillSafe(context, centerX - 2, centerY - 2, centerX + 2, centerY + 2, 0xFF0A0A0C);
                DrawHelper.fillSafe(context, centerX - 1, centerY - 1, centerX + 1, centerY + 1, 0xFFE0E0E0);

                DrawHelper.fillSafe(context, coverX + coverSize + 1, coverY - 1, coverX + coverSize + 3, coverY + 8, 0xFFB8C0D0);
                DrawHelper.fillSafe(context, coverX + coverSize - 1, coverY + 7, coverX + coverSize + 2, coverY + 9, 0xFFFF3344);
            } else {
                int coverBorderColor = (0x77 << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    coverBorderColor = 0xFF5A5A5A;
                }
                DrawHelper.fillSafe(context, coverX - 1, coverY - 1, coverX + coverSize + 1, coverY + coverSize + 1, coverBorderColor);

                boolean coverDrawn = false;
                if (coverArtManager.hasCover()) {
                    coverDrawn = DrawHelper.drawTextureSafe(
                            context, CoverArtManager.COVER_TEXTURE_ID,
                            coverX, coverY, 0.0f, 0.0f, coverSize, coverSize, coverSize, coverSize
                    );
                }

                if (!coverDrawn) {
                    DrawHelper.fillSafe(context, coverX, coverY, coverX + coverSize, coverY + coverSize, 0xCC1E2028);
                    DrawHelper.drawComponentSafe(context, textRenderer, "\u266B", coverX + (coverSize / 2) - 3, coverY + (coverSize / 2) - 4, accent, true);
                }
            }
        }

        int textStartX = config.showAlbumArt ? (coverX + coverSize + 8) : (x + 8);
        int textCenterY = coverY + (coverSize / 2);

        String title = truncate(currentTrack.getTitle(), 18);
        DrawHelper.drawComponentSafe(context, textRenderer, title, textStartX, textCenterY - 10, titleColor, true);

        String artist = truncate(currentTrack.getAuthor(), 20);
        DrawHelper.drawComponentSafe(context, textRenderer, artist, textStartX, textCenterY + 2, artistColor, true);

        // Top-right corner live time counter
        String timeStr = currentTrack.getFormattedProgress();
        int timeW = textRenderer.width(timeStr);
        int timeX = x + width - timeW - 8;
        int timeY = y + 5;
        int timeColor = 0x88A0AAB8;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            timeColor = 0xAA00FFFF;
        } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
            timeColor = 0xAAFFAA00;
        }
        DrawHelper.drawComponentSafe(context, textRenderer, timeStr, timeX, timeY, timeColor, true);

        int controlsRightX = x + width - 8;
        int controlsCenterY = y + (height - 8) / 2 + 1;

        DrawHelper.drawComponentSafe(context, textRenderer, ">>", controlsRightX - 10, controlsCenterY - 4, 0x99FFFFFF, false);

        int badgeX = controlsRightX - 24;
        int badgeY = controlsCenterY - 5;
        int badgeBgColor = (0xDD << 24) | (r << 16) | (g << 8) | b;
        if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
            badgeBgColor = 0xFF8B5A2B;
        } else if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
            badgeBgColor = 0xFF2A2D34;
        }
        DrawHelper.fillSafe(context, badgeX, badgeY, badgeX + 11, badgeY + 11, badgeBgColor);

        String playIcon = currentTrack.isPaused() ? "\u25B6" : "||";
        int iconOffset = currentTrack.isPaused() ? 3 : 2;
        DrawHelper.drawComponentSafe(context, textRenderer, playIcon, badgeX + iconOffset, badgeY + 2, 0xFFFFFFFF, false);
        DrawHelper.drawComponentSafe(context, textRenderer, "<<", badgeX - 14, controlsCenterY - 4, 0x99FFFFFF, false);

        int eqStartX = badgeX - 28;
        int eqBottomY = controlsCenterY + 6;
        long time = System.currentTimeMillis();
        boolean isPlaying = !currentTrack.isPaused();

        for (int i = 0; i < 3; i++) {
            int barH = 2;
            if (isPlaying) {
                float wave = (float) Math.sin((time / 140.0) + (i * 1.5));
                barH = 3 + (int) (Math.abs(wave) * 7);
            }
            int barX = eqStartX + (i * 4);
            int barY = eqBottomY - barH;
            int eqBarColor = (0xCC << 24) | (r << 16) | (g << 8) | b;
            if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                eqBarColor = (i % 2 == 0) ? 0xFF00FFFF : 0xFFFF007F;
            } else if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
                eqBarColor = 0xFF9AA0A6;
            }
            DrawHelper.fillSafe(context, barX, barY, barX + 2, eqBottomY, eqBarColor);
        }

        if (config.showProgressBar) {
            int barStartX = x + 6;
            int barWidth = width - 12;
            int barY = y + height - 5;
            int barHeight = 2;

            DrawHelper.fillSafe(context, barStartX, barY, barStartX + barWidth, barY + barHeight, 0x33FFFFFF);

            double progressPercent = Math.min(Math.max(currentTrack.getProgressPercent(), 0.0), 1.0);
            int progressFilled = (int) (barWidth * progressPercent);

            if (progressFilled > 0) {
                int fillProgressColor = (0xFF << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                    fillProgressColor = 0xFF00FFFF;
                } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    fillProgressColor = 0xFFFFAA00;
                } else if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
                    fillProgressColor = 0xFFE0E0E0;
                }
                DrawHelper.fillSafe(context, barStartX, barY, barStartX + progressFilled, barY + barHeight, fillProgressColor);
            }

            int dotX = barStartX + progressFilled;
            int dotY = barY - 1;
            DrawHelper.fillSafe(context, dotX - 1, dotY, dotX + 2, dotY + 4, 0xFFFFFFFF);
            DrawHelper.fillSafe(context, dotX - 2, dotY + 1, dotX + 3, dotY + 3, 0xFFFFFFFF);
        }
    }

    private static String truncate(String text, int maxChars) {
        if (text == null) return "";
        if (text.length() > maxChars) {
            return text.substring(0, Math.max(0, maxChars - 3)) + "...";
        }
        return text;
    }
}
