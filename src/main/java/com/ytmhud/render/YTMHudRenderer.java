package com.ytmhud.render;

import com.ytmhud.api.TrackData;
import com.ytmhud.config.ModConfig;
import com.ytmhud.lyrics.LyricsManager;
import com.ytmhud.texture.CoverArtManager;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.DeltaTracker;
import net.minecraft.network.chat.Component;

public class YTMHudRenderer implements net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement {
    private final CoverArtManager coverArtManager;
    private final LyricsManager lyricsManager;
    private TrackData currentTrack = TrackData.empty();
    private String lastSongTitle = "";
    private long lastSongChangeTime = 0;
    private volatile long lastWakeTime = 0;
    private float vinylAngle = 0.0f;
    private long lastVinylTime = System.currentTimeMillis();
    private long lastListeningTick = System.currentTimeMillis();

    // Real-time 33Hz per-session beat & 3-band stereo EQ state
    private volatile boolean targetMeterActive = false;
    private volatile float targetBeat = 0.0f;
    private volatile float targetEq0 = 0.0f;
    private volatile float targetEq1 = 0.0f;
    private volatile float targetEq2 = 0.0f;
    private float smoothBeat = 0.0f;
    private final float[] smoothEq = {0.0f, 0.0f, 0.0f};
    private long lastBeatFrameNs = System.nanoTime();

    // Volume bar toast state
    private volatile int toastVolume = -1;
    private volatile boolean toastMuted = false;
    private volatile int lastObservedSysVol = -1;
    private volatile boolean lastObservedSysMuted = false;
    private volatile boolean volumeBaselineInitialized = false;
    private volatile long volumeToastUntilMs = 0;
    private static final long VOLUME_TOAST_DURATION_MS = 2400L;

    // Cached animation & layout values (eliminates per-frame string/dimension/width allocations)
    private float cachedGlowPulse = 0.8f;
    private long lastAnimCacheTime = 0;
    private static final long ANIM_CACHE_MS = 50;

    // Dimension tint cache (refreshed every 500ms instead of every frame)
    private int cachedDimMode = 0; // 0=overworld day, 1=night, 2=nether, 3=end
    private long lastDimCheckMs = 0L;

    // Cached volume pill string
    private int cachedVolVal = -999;
    private boolean cachedVolMuted = false;
    private String cachedVolLabel = "";
    private int cachedVolLabelW = 0;

    // Cached lyric formatting & widths
    private String cachedLyricSrc1 = "";
    private String cachedLyricSrc2 = "";
    private String cachedLyricLine1 = "";
    private String cachedLyricLine2 = "";
    private int cachedLyricRawW1 = 0;
    private int cachedLyricRawW2 = 0;

    // Cached time width
    private String cachedTimeStr = "";
    private int cachedTimeW = 0;

    public YTMHudRenderer(CoverArtManager coverArtManager) {
        this.coverArtManager = coverArtManager;
        this.lyricsManager = new LyricsManager();
    }

    public boolean isExternalMusicActivelyPlaying() {
        TrackData t = this.currentTrack;
        return t != null && t.hasSong() && !t.isPaused();
    }

    /** Returns true only when beat-reactive EQ bars or Ambilight glow are actually displayed. */
    public boolean needsBeatPolling() {
        ModConfig cfg = ModConfig.get();
        if (!cfg.enabled || !isExternalMusicActivelyPlaying()) return false;
        if (cfg.glowEffect && cfg.theme != ModConfig.HudTheme.ULTRA_MINIMAL) return true;
        if (cfg.dynamicIsland) return cfg.theme != ModConfig.HudTheme.RETRO_CASSETTE;
        return cfg.theme != ModConfig.HudTheme.RETRO_CASSETTE && cfg.theme != ModConfig.HudTheme.ULTRA_MINIMAL;
    }

    public void updateBeat(boolean active, float beat, float eq0, float eq1, float eq2) {
        this.targetMeterActive = active;
        this.targetBeat = Math.max(0.0f, Math.min(1.0f, beat));
        this.targetEq0 = Math.max(0.0f, Math.min(1.0f, eq0));
        this.targetEq1 = Math.max(0.0f, Math.min(1.0f, eq1));
        this.targetEq2 = Math.max(0.0f, Math.min(1.0f, eq2));
    }

    public void wakeHud() {
        this.lastWakeTime = System.currentTimeMillis();
    }

    public void onVolumeKeyTriggered(String cmd) {
        int base = toastVolume >= 0 ? toastVolume : currentTrack.getVolumePercent();
        if (base < 0) base = 50;
        if ("volumeUp".equals(cmd)) {
            toastVolume = Math.min(100, base + 5);
            toastMuted = false;
        } else if ("volumeDown".equals(cmd)) {
            toastVolume = Math.max(0, base - 5);
        } else if ("volumeMute".equals(cmd)) {
            toastMuted = !toastMuted;
            toastVolume = base;
        }
        volumeToastUntilMs = System.currentTimeMillis() + VOLUME_TOAST_DURATION_MS;
    }

    public void showVolumeToast(int volumePercent, boolean isMuted) {
        if (volumePercent >= 0) {
            this.toastVolume = Math.max(0, Math.min(100, volumePercent));
        }
        this.toastMuted = isMuted;
        this.volumeToastUntilMs = System.currentTimeMillis() + VOLUME_TOAST_DURATION_MS;
    }

    public void updateTrack(TrackData trackData) {
        this.currentTrack = trackData;
        int sysVol = trackData.getVolumePercent();
        boolean sysMuted = trackData.isMuted();
        if (sysVol >= 0) {
            if (!volumeBaselineInitialized) {
                volumeBaselineInitialized = true;
                lastObservedSysVol = sysVol;
                lastObservedSysMuted = sysMuted;
                toastVolume = sysVol;
                toastMuted = sysMuted;
            } else if (sysVol != lastObservedSysVol || sysMuted != lastObservedSysMuted) {
                lastObservedSysVol = sysVol;
                lastObservedSysMuted = sysMuted;
                toastVolume = sysVol;
                toastMuted = sysMuted;
                if (ModConfig.get().showVolumeBar) {
                    volumeToastUntilMs = System.currentTimeMillis() + VOLUME_TOAST_DURATION_MS;
                }
            } else if (System.currentTimeMillis() >= volumeToastUntilMs) {
                toastVolume = sysVol;
                toastMuted = sysMuted;
            }
        }
        if (trackData.hasSong()) {
            String songKey = trackData.getTitle() + "_" + trackData.getAuthor();
            if (!songKey.equals(lastSongTitle)) {
                this.lastSongTitle = songKey;
                this.lastSongChangeTime = System.currentTimeMillis();
                if (!songKey.equals(coverArtManager.getLoadedSongKey())) {
                    coverArtManager.clearCover();
                }
                lyricsManager.updateSong(trackData.getTitle(), trackData.getAuthor());

                // Feature 6: Record song played in stats + recent history
                ModConfig.get().recordSongPlay(trackData.getTitle(), trackData.getAuthor());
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

    // Cached isDay / isBrightOutside method across 26.2 / 26.3 / 26.4
    private static java.lang.reflect.Method cachedDayMethod = null;
    private static boolean dayMethodResolved = false;

    // Minecraft 26.2 / 26.3 HudElement entrypoint
    @Override
    public void extractRenderState(GuiGraphics context, DeltaTracker tickCounter) {
        extractRenderState(context);
    }

    // Minecraft 26.4+ HudElement entrypoint (single-argument extractRenderState)
    public void extractRenderState(GuiGraphics context) {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null) {
                return;
            }

            ModConfig config = ModConfig.get();
            if (!config.enabled) {
                return;
            }

            long now = System.currentTimeMillis();
            boolean hasSong = currentTrack.hasSong();
            boolean volumeToastActive = config.showVolumeBar && now < volumeToastUntilMs && toastVolume >= 0;

            if (!hasSong && !volumeToastActive) {
                return;
            }

            // Track total listening time even while auto-hidden
            if (hasSong && !currentTrack.isPaused() && now - lastListeningTick >= 1000) {
                long secondsPassed = (now - lastListeningTick) / 1000;
                config.addListeningTime(secondsPassed);
                lastListeningTick = now;
            } else if (!hasSong || currentTrack.isPaused()) {
                lastListeningTick = now;
            }

            long elapsed = now - lastSongChangeTime;
            boolean cardHiddenByAutoHide = false;

            if ((!hasSong || cardHiddenByAutoHide) && !volumeToastActive) {
                return;
            }

            // Frame-rate-independent dt smoothing for 33Hz CoreAudio beat & stereo EQ
            long nowNs = System.nanoTime();
            float dtSec = Math.max(0.001f, Math.min(0.10f, (nowNs - lastBeatFrameNs) / 1_000_000_000.0f));
            lastBeatFrameNs = nowNs;

            boolean activelyPlaying = hasSong && !currentTrack.isPaused();
            float tb = activelyPlaying ? targetBeat : 0.0f;
            float te0 = activelyPlaying ? targetEq0 : 0.0f;
            float te1 = activelyPlaying ? targetEq1 : 0.0f;
            float te2 = activelyPlaying ? targetEq2 : 0.0f;

            float attackAlpha = 1.0f - (float) Math.exp(-dtSec / 0.016f);
            float decayAlpha = 1.0f - (float) Math.exp(-dtSec / 0.080f);

            smoothBeat += (tb - smoothBeat) * (tb > smoothBeat ? attackAlpha : decayAlpha);
            smoothEq[0] += (te0 - smoothEq[0]) * (te0 > smoothEq[0] ? attackAlpha : decayAlpha);
            smoothEq[1] += (te1 - smoothEq[1]) * (te1 > smoothEq[1] ? attackAlpha : decayAlpha);
            smoothEq[2] += (te2 - smoothEq[2]) * (te2 > smoothEq[2] ? attackAlpha : decayAlpha);

            // Update animation & dimension caches at low frequency (not every frame)
            if (now - lastAnimCacheTime >= ANIM_CACHE_MS) {
                lastAnimCacheTime = now;
                cachedGlowPulse = 0.6f + 0.4f * (float) Math.sin(now / 400.0);
            }
            if (config.dimensionAdaptation && now - lastDimCheckMs >= 500L) {
                lastDimCheckMs = now;
                cachedDimMode = resolveDimensionMode(client);
            }

            int rawWidth = client.getWindow().getGuiScaledWidth();
            int rawHeight = client.getWindow().getGuiScaledHeight();
            float scale = Math.max(0.5f, Math.min(2.0f, config.hudScale));
            boolean pushedScale = false;
            int screenWidth = rawWidth;
            int screenHeight = rawHeight;

            if (Math.abs(scale - 1.0f) > 0.01f) {
                pushedScale = DrawHelper.pushScaleSafe(context, scale);
                if (pushedScale) {
                    screenWidth = Math.max(160, Math.round(rawWidth / scale));
                    screenHeight = Math.max(100, Math.round(rawHeight / scale));
                }
            }

            try {
                if (!hasSong || cardHiddenByAutoHide) {
                    int pillW = 160;
                    int vx;
                    int vy;
                    if (config.dynamicIsland) {
                        vx = (screenWidth - pillW) / 2;
                        vy = 8;
                    } else {
                        vx = (config.position == ModConfig.HudPosition.TOP_RIGHT || config.position == ModConfig.HudPosition.BOTTOM_RIGHT)
                                ? (screenWidth - pillW - config.offsetX)
                                : config.offsetX;
                        vy = (config.position == ModConfig.HudPosition.BOTTOM_LEFT || config.position == ModConfig.HudPosition.BOTTOM_RIGHT)
                                ? (screenHeight - 20 - config.offsetY)
                                : config.offsetY;
                    }
                    renderVolumePill(context, client.font, vx, vy, pillW, config);
                    return;
                }

                long dt = now - lastVinylTime;
                lastVinylTime = now;
                if (!currentTrack.isPaused()) {
                    vinylAngle = (vinylAngle + (dt * 0.15f)) % 360.0f;
                }

                if (config.dynamicIsland) {
                    renderDynamicIsland(context, client.font, screenWidth, elapsed, config);
                    int subY = 36;
                    if (volumeToastActive) {
                        renderVolumePill(context, client.font, (screenWidth - 180) / 2, subY - 2, 180, config);
                        subY += 18;
                    }
                    renderLyricsIfEnabled(context, client.font, (screenWidth - 260) / 2, subY, 260, screenWidth, false, config);
                    return;
                }

                int cardWidth = Math.max(config.cardWidth, 220);
                int cardHeight = Math.max(config.cardHeight, 48);

                // Feature 4: Cinematic Toast Animation (Smooth Spring / Ease-Out Bounce)
                float animProgress = Math.min(1.0f, (float) elapsed / 700.0f);
                float ease;
                if (config.cinematicAnimation) {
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
                boolean isBottom = false;
                switch (config.position) {
                    case TOP_RIGHT:
                        targetX = (int) (screenWidth - (cardWidth + config.offsetX) * ease);
                        targetY = config.offsetY;
                        break;
                    case BOTTOM_LEFT:
                        targetX = (int) (-cardWidth + (cardWidth + config.offsetX) * ease);
                        targetY = screenHeight - cardHeight - config.offsetY;
                        isBottom = true;
                        break;
                    case BOTTOM_RIGHT:
                        targetX = (int) (screenWidth - (cardWidth + config.offsetX) * ease);
                        targetY = screenHeight - cardHeight - config.offsetY;
                        isBottom = true;
                        break;
                    case TOP_LEFT:
                    default:
                        targetX = (int) (-cardWidth + (cardWidth + config.offsetX) * ease);
                        targetY = config.offsetY;
                        break;
                }

                renderThemedCard(context, client.font, targetX, targetY, cardWidth, cardHeight, config);

                if (isBottom) {
                    int aboveY = targetY - 4;
                    if (volumeToastActive) {
                        aboveY -= 15;
                        renderVolumePill(context, client.font, targetX + (cardWidth - 180) / 2, aboveY, 180, config);
                        aboveY -= 4;
                    }
                    renderLyricsIfEnabled(context, client.font, targetX, aboveY, cardWidth, screenWidth, true, config);
                } else {
                    int belowY = targetY + cardHeight + 4;
                    if (volumeToastActive) {
                        renderVolumePill(context, client.font, targetX + (cardWidth - 180) / 2, belowY - 1, 180, config);
                        belowY += 18;
                    }
                    renderLyricsIfEnabled(context, client.font, targetX, belowY, cardWidth, screenWidth, false, config);
                }
            } finally {
                if (pushedScale) {
                    DrawHelper.popScaleSafe(context);
                }
            }
        } catch (Throwable e) {
            System.err.println("[Music HUD] Render error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void renderVolumePill(GuiGraphics context, Font textRenderer, int x, int y, int width, ModConfig config) {
        int accent = coverArtManager.getDominantColor();
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;

        int pillH = 15;
        int topBorder = (0xDD << 24) | (r << 16) | (g << 8) | b;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            topBorder = 0xFF00FFFF;
        } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
            topBorder = 0xFF1DB954;
        } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
            topBorder = 0xFFE67E22;
        }

        if (config.theme == ModConfig.HudTheme.ULTRA_MINIMAL) {
            DrawHelper.fillSafe(context, x, y + 1, x + width, y + pillH - 1, 0x55000000);
        } else {
            DrawHelper.fillSafe(context, x, y, x + width, y + pillH, 0xF2080A0E);
            DrawHelper.fillSafe(context, x, y, x + width, y + 1, topBorder);
            DrawHelper.fillSafe(context, x, y + pillH - 1, x + width, y + pillH, 0x44FFFFFF);
            DrawHelper.fillSafe(context, x, y, x + 1, y + pillH, 0x44FFFFFF);
            DrawHelper.fillSafe(context, x + width - 1, y, x + width, y + pillH, 0x44FFFFFF);
        }

        boolean muted = toastMuted || toastVolume == 0;
        if (toastVolume != cachedVolVal || muted != cachedVolMuted) {
            cachedVolVal = toastVolume;
            cachedVolMuted = muted;
            cachedVolLabel = muted
                    ? Component.translatable("ytmhud.hud.volume_muted").getString()
                    : Component.translatable("ytmhud.hud.volume", toastVolume).getString();
            cachedVolLabelW = textRenderer.width(cachedVolLabel);
        }

        int labelW = cachedVolLabelW;
        DrawHelper.drawComponentSafe(context, textRenderer, cachedVolLabel, x + 6, y + 4, muted ? 0xFFFF6666 : 0xFFFFFFFF, true);

        int barX = x + labelW + 12;
        int barRight = x + width - 7;
        int barW = barRight - barX;
        if (barW >= 24) {
            int barY = y + 6;
            DrawHelper.fillSafe(context, barX, barY, barRight, barY + 3, 0x38FFFFFF);
            int filled = muted ? 0 : Math.round((barW * Math.max(0, Math.min(100, toastVolume))) / 100.0f);
            if (filled > 0) {
                int fillColor = (0xFF << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                    fillColor = 0xFF00FFFF;
                } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    fillColor = 0xFFFFAA00;
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    fillColor = 0xFF1DB954;
                } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                    fillColor = 0xFFFF9800;
                }
                DrawHelper.fillSafe(context, barX, barY, barX + filled, barY + 3, fillColor);
            }
        }
    }

    private void renderLyricsIfEnabled(GuiGraphics context, Font textRenderer, int x, int y, int width, int screenWidth, boolean anchorAbove, ModConfig config) {
        if (!config.showLyrics) return;

        double liveSeconds = currentTrack.getLiveProgressSeconds();
        String[] pair = lyricsManager.getCurrentAndNextLyric(liveSeconds);
        String raw1 = pair[0];
        String raw2 = (config.twoLineLyrics && pair.length > 1 && pair[1] != null) ? pair[1] : "";

        if (raw1 == null || raw1.isEmpty()) {
            return;
        }

        if (!raw1.equals(cachedLyricSrc1) || !raw2.equals(cachedLyricSrc2)) {
            cachedLyricSrc1 = raw1;
            cachedLyricSrc2 = raw2;
            String t1 = raw1.trim();
            cachedLyricLine1 = t1.isEmpty() ? "" : ("\u266B " + t1);
            cachedLyricLine2 = raw2.trim();
            cachedLyricRawW1 = cachedLyricLine1.isEmpty() ? 0 : textRenderer.width(cachedLyricLine1);
            cachedLyricRawW2 = cachedLyricLine2.isEmpty() ? 0 : textRenderer.width(cachedLyricLine2);
        }

        if (cachedLyricLine1.isEmpty()) {
            return;
        }

        String line1 = cachedLyricLine1;
        String nextLyric = cachedLyricLine2;
        boolean hasLine2 = !nextLyric.isEmpty();

        int maxContentW = Math.max(120, Math.min(screenWidth - 24, Math.max(width + 40, 260)));
        int w1 = Math.min(maxContentW, cachedLyricRawW1);
        int w2 = hasLine2 ? Math.min(maxContentW, cachedLyricRawW2) : 0;
        int contentW = Math.max(w1, w2);
        if (contentW <= 0) return;

        int pad = 8;
        int pillW = contentW + pad * 2;
        int pillH = hasLine2 ? 25 : 14;

        int pillX1 = x + (width - pillW) / 2;
        if (pillX1 < 4) pillX1 = 4;
        if (pillX1 + pillW > screenWidth - 4) pillX1 = Math.max(4, screenWidth - 4 - pillW);
        int pillX2 = pillX1 + pillW;

        int pillY1 = anchorAbove ? (y - pillH) : (y - 2);
        int pillY2 = pillY1 + pillH;

        int accent = coverArtManager.getDominantColor();
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;

        int topBorderColor = (0xCC << 24) | (r << 16) | (g << 8) | b;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            topBorderColor = 0xFF00FFFF;
        } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
            topBorderColor = 0xFF1DB954;
        } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
            topBorderColor = 0xFFE67E22;
        }

        if (config.theme != ModConfig.HudTheme.ULTRA_MINIMAL) {
            int pillBg = (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) ? 0xF2121212
                    : (config.theme == ModConfig.HudTheme.RETRO_CASSETTE ? 0xF21B1714 : 0xF0080A0E);
            DrawHelper.fillSafe(context, pillX1, pillY1, pillX2, pillY2, pillBg);
            DrawHelper.fillSafe(context, pillX1, pillY1, pillX2, pillY1 + 1, topBorderColor);
            DrawHelper.fillSafe(context, pillX1, pillY2 - 1, pillX2, pillY2, 0x44FFFFFF);
            DrawHelper.fillSafe(context, pillX1, pillY1, pillX1 + 1, pillY2, 0x44FFFFFF);
            DrawHelper.fillSafe(context, pillX2 - 1, pillY1, pillX2, pillY2, 0x44FFFFFF);
        }

        int textColor = 0xFFFFFFFF;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            textColor = 0xFF00FFFF;
        } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
            textColor = 0xFFFFF3E0;
        }
        int line1DrawX = pillX1 + pad + Math.max(0, (contentW - w1) / 2);
        DrawHelper.drawMarqueeOrTruncate(context, textRenderer, line1, line1DrawX, pillY1 + 3, contentW, textColor, true, config.marqueeText, 0L);

        if (hasLine2) {
            int line2DrawX = pillX1 + pad + Math.max(0, (contentW - w2) / 2);
            int nextColor = 0x999BA6B8;
            if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                nextColor = 0x99A8D8EA;
            } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                nextColor = 0xCCB3B3B3;
            } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                nextColor = 0xCCD4A373;
            } else if (config.theme == ModConfig.HudTheme.ULTRA_MINIMAL) {
                nextColor = 0xCCCFD8E3;
            }
            boolean line2Shadow = (config.theme == ModConfig.HudTheme.ULTRA_MINIMAL);
            DrawHelper.drawMarqueeOrTruncate(context, textRenderer, nextLyric, line2DrawX, pillY1 + 14, contentW, nextColor, line2Shadow, false, 0L);
        }
    }

    private int computeBeatBarHeight(int barIndex, int minH, int rangeH, long timeMs, boolean isPlaying) {
        if (!isPlaying) return minH;
        if (targetMeterActive) {
            float lvl = Math.max(0.0f, Math.min(1.0f, smoothEq[barIndex]));
            return minH + Math.round(lvl * rangeH);
        }
        // Fallback wave only when Windows CoreAudio session metering is unavailable
        float idleWave = 0.20f + 0.25f * (float) Math.abs(Math.sin((timeMs / 180.0) + (barIndex * 1.5)));
        return minH + Math.round(idleWave * rangeH);
    }

    private static int resolveDimensionMode(Minecraft mc) {
        try {
            if (mc != null && mc.level != null) {
                String dimStr = String.valueOf(mc.level.dimension()).toLowerCase(java.util.Locale.ROOT);
                if (dimStr.contains("nether")) return 2;
                if (dimStr.contains("end")) return 3;
                if (!dayMethodResolved) {
                    dayMethodResolved = true;
                    for (java.lang.reflect.Method m : mc.level.getClass().getMethods()) {
                        if ((m.getName().equals("isBrightOutside") || m.getName().equals("isDay"))
                                && m.getParameterCount() == 0 && m.getReturnType() == boolean.class) {
                            cachedDayMethod = m;
                            break;
                        }
                    }
                }
                if (cachedDayMethod != null) {
                    boolean isDay = (boolean) cachedDayMethod.invoke(mc.level);
                    if (!isDay) return 1;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private int applyDimensionTint(int accent, ModConfig config) {
        if (!config.dimensionAdaptation || cachedDimMode == 0) return accent;
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;
        if (cachedDimMode == 2) {
            r = (int) (r * 0.4 + 255 * 0.6);
            g = (int) (g * 0.4 + 60 * 0.6);
            b = (int) (b * 0.4 + 10 * 0.6);
        } else if (cachedDimMode == 3) {
            r = (int) (r * 0.4 + 180 * 0.6);
            g = (int) (g * 0.4 + 40 * 0.6);
            b = (int) (b * 0.4 + 240 * 0.6);
        } else if (cachedDimMode == 1) {
            r = (int) (r * 0.6 + 40 * 0.4);
            g = (int) (g * 0.6 + 90 * 0.4);
            b = (int) (b * 0.6 + 230 * 0.4);
        }
        return (r << 16) | (g << 8) | b;
    }

    private void renderDynamicIsland(GuiGraphics context, Font textRenderer, int screenWidth, long elapsed, ModConfig config) {
        int pillWidth = 200;
        int pillHeight = 26;
        int x = (screenWidth - pillWidth) / 2;
        int y = 6;

        int accent = coverArtManager.getDominantColor();
        int tinted = applyDimensionTint(accent, config);
        int r = (tinted >> 16) & 0xFF;
        int g = (tinted >> 8) & 0xFF;
        int b = tinted & 0xFF;

        boolean isUltraMinimal = (config.theme == ModConfig.HudTheme.ULTRA_MINIMAL);
        boolean isVinyl = (config.theme == ModConfig.HudTheme.VINYL_RECORD);
        boolean isCassette = (config.theme == ModConfig.HudTheme.RETRO_CASSETTE);

        // Beat-reactive Ambilight glow around Dynamic Island pill
        if (config.glowEffect && !isUltraMinimal) {
            boolean playingNow = !currentTrack.isPaused();
            float pulse = (playingNow && targetMeterActive)
                    ? (0.28f + smoothBeat * 1.55f)
                    : (playingNow ? cachedGlowPulse : 0.35f);
            int glowAlpha = Math.min(130, (int) (36 * pulse));
            int glowAlphaOuter = Math.min(72, (int) (18 * pulse));

            int gr = r, gg = g, gb = b;
            if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                gr = 0x1D; gg = 0xB9; gb = 0x54;
            } else if (isCassette) {
                gr = 0xE6; gg = 0x7E; gb = 0x22;
            }

            int glowInner = (glowAlpha << 24) | (gr << 16) | (gg << 8) | gb;
            int glowOuter = (glowAlphaOuter << 24) | (gr << 16) | (gg << 8) | gb;
            DrawHelper.fillSafe(context, x - 1, y - 3, x + pillWidth + 1, y + pillHeight + 3, glowOuter);
            DrawHelper.fillSafe(context, x - 3, y + 1, x + pillWidth + 3, y + pillHeight - 1, glowOuter);
            DrawHelper.fillSafe(context, x + 1, y - 2, x + pillWidth - 1, y + pillHeight + 2, glowInner);
            DrawHelper.fillSafe(context, x - 2, y + 2, x + pillWidth + 2, y + pillHeight - 2, glowInner);
        }

        int pillBg = 0xF505070A;
        int pillBorder = (0x66 << 24) | (r << 16) | (g << 8) | b;
        int titleColor = 0xFFFFFFFF;
        int artistColor = 0xFFA0AAB8;
        int playCol = (0xFF << 24) | (r << 16) | (g << 8) | b;

        switch (config.theme) {
            case GLASSMORPHISM:
                pillBg = 0x88121824;
                pillBorder = 0x77FFFFFF;
                playCol = 0xFFFFFFFF;
                break;
            case CYBERPUNK_NEON:
                pillBg = 0xF8030508;
                pillBorder = (0xFF << 24) | (r << 16) | (g << 8) | b;
                titleColor = 0xFF00FFFF;
                artistColor = 0xFFFF007F;
                playCol = 0xFF00FFFF;
                break;
            case MINECRAFT_RPG:
                pillBg = 0xF526180E;
                pillBorder = 0xFF8B5A2B;
                titleColor = 0xFFFFAA00;
                artistColor = 0xFFFFFF55;
                playCol = 0xFFFFAA00;
                break;
            case VINYL_RECORD:
                pillBg = 0xF2101115;
                pillBorder = 0xFF4A4D55;
                titleColor = 0xFFE0E5EC;
                artistColor = 0xFF9098A4;
                playCol = 0xFFE0E5EC;
                break;
            case SPOTIFY_DARK:
                pillBg = 0xF4121212;
                pillBorder = 0xFF282828;
                titleColor = 0xFFFFFFFF;
                artistColor = 0xFFB3B3B3;
                playCol = 0xFF1DB954;
                break;
            case RETRO_CASSETTE:
                pillBg = 0xF61B1714;
                pillBorder = 0xFFD97724;
                titleColor = 0xFFFFF3E0;
                artistColor = 0xFFFFB74D;
                playCol = 0xFFFF9800;
                break;
            case ULTRA_MINIMAL:
                titleColor = 0xFFFFFFFF;
                artistColor = 0xFFD4DCE6;
                playCol = 0xDDFFFFFF;
                break;
            case MODERN_DARK:
            default:
                break;
        }

        if (!isUltraMinimal) {
            DrawHelper.fillSafe(context, x + 3, y, x + pillWidth - 3, y + pillHeight, pillBg);
            DrawHelper.fillSafe(context, x + 1, y + 2, x + pillWidth - 1, y + pillHeight - 2, pillBg);
            DrawHelper.fillSafe(context, x, y + 4, x + pillWidth, y + pillHeight - 4, pillBg);

            if (config.theme == ModConfig.HudTheme.GLASSMORPHISM) {
                DrawHelper.fillSafe(context, x + 5, y + 1, x + pillWidth - 5, y + 2, 0x88FFFFFF);
            } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                DrawHelper.fillSafe(context, x + 2, y + 5, x + 4, y + pillHeight - 5, 0xFF1DB954);
            } else if (isCassette) {
                DrawHelper.fillSafe(context, x + 4, y + 1, x + pillWidth - 4, y + 3, 0x55E67E22);
                DrawHelper.fillSafe(context, x + 3, y + 3, x + 5, y + 5, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + pillWidth - 5, y + 3, x + pillWidth - 3, y + 5, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + 3, y + pillHeight - 5, x + 5, y + pillHeight - 3, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + pillWidth - 5, y + pillHeight - 5, x + pillWidth - 3, y + pillHeight - 3, 0xFF8D847B);
            } else if (config.theme == ModConfig.HudTheme.MODERN_DARK || config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                int innerTint = (0x16 << 24) | (r << 16) | (g << 8) | b;
                DrawHelper.fillSafe(context, x + 3, y + 2, x + pillWidth - 3, y + pillHeight - 2, innerTint);
            }

            DrawHelper.fillSafe(context, x + 3, y, x + pillWidth - 3, y + 1, pillBorder);
            DrawHelper.fillSafe(context, x + 3, y + pillHeight - 1, x + pillWidth - 3, y + pillHeight, pillBorder);
            DrawHelper.fillSafe(context, x, y + 4, x + 1, y + pillHeight - 4, pillBorder);
            DrawHelper.fillSafe(context, x + pillWidth - 1, y + 4, x + pillWidth, y + pillHeight - 4, pillBorder);
        }

        int coverSize = 18;
        int coverX = x + 6;
        int coverY = y + 4;

        if (config.showAlbumArt) {
            if (isVinyl) {
                int radius = coverSize / 2;
                int centerX = coverX + radius;
                int centerY = coverY + radius;

                DrawHelper.fillSafe(context, coverX - 1, coverY - 1, coverX + coverSize + 1, coverY + coverSize + 1, 0xFF0A0A0C);
                DrawHelper.fillSafe(context, coverX, coverY, coverX + coverSize, coverY + coverSize, 0xFF1C1D21);

                boolean coverDrawn = false;
                if (coverArtManager.hasCover()) {
                    coverDrawn = DrawHelper.drawTextureSafe(
                            context, CoverArtManager.COVER_TEXTURE_ID,
                            coverX + 1, coverY + 1, 0.0f, 0.0f, coverSize - 2, coverSize - 2, coverSize - 2, coverSize - 2
                    );
                }
                if (!coverDrawn) {
                    DrawHelper.fillSafe(context, coverX + 1, coverY + 1, coverX + coverSize - 1, coverY + coverSize - 1, 0xCC1E2028);
                    DrawHelper.drawComponentSafe(context, textRenderer, "\u266B", coverX + 5, coverY + 4, accent, true);
                }

                float rad = (float) Math.toRadians(vinylAngle);
                int sx = Math.round((float) Math.cos(rad) * (radius - 2));
                int sy = Math.round((float) Math.sin(rad) * (radius - 2));
                DrawHelper.fillSafe(context, centerX + sx, centerY + sy, centerX + sx + 2, centerY + sy + 2, 0x99FFFFFF);
                DrawHelper.fillSafe(context, centerX - sx - 1, centerY - sy - 1, centerX - sx + 1, centerY - sy + 1, 0x99FFFFFF);
                DrawHelper.fillSafe(context, centerX - 1, centerY - 1, centerX + 1, centerY + 1, 0xFF0A0A0C);
                DrawHelper.fillSafe(context, coverX + coverSize, coverY, coverX + coverSize + 2, coverY + 6, 0xFFB8C0D0);
                DrawHelper.fillSafe(context, coverX + coverSize - 1, coverY + 5, coverX + coverSize + 1, coverY + 7, 0xFFFF3344);
            } else {
                int coverBorderColor = (0x66 << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    coverBorderColor = 0xFF5A5A5A;
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    coverBorderColor = 0xFF2A2A2A;
                } else if (isCassette) {
                    coverBorderColor = 0xFFD97724;
                } else if (isUltraMinimal) {
                    coverBorderColor = 0x55FFFFFF;
                    DrawHelper.fillSafe(context, coverX + 1, coverY + 1, coverX + coverSize + 2, coverY + coverSize + 2, 0x66000000);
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
                    DrawHelper.drawComponentSafe(context, textRenderer, "\u266B", coverX + 5, coverY + 4, accent, true);
                }
            }
        }

        int textX = config.showAlbumArt ? (coverX + coverSize + (isVinyl ? 8 : 6)) : (x + 8);
        int rightX = x + pillWidth - 8;
        int rightReserved = isCassette ? 37 : 26;
        int islandMaxTextW = Math.max(36, (rightX - rightReserved) - textX);

        DrawHelper.drawMarqueeOrTruncate(context, textRenderer, currentTrack.getTitle(), textX, y + 4, islandMaxTextW, titleColor, true, config.marqueeText, lastSongChangeTime);
        DrawHelper.drawMarqueeOrTruncate(context, textRenderer, currentTrack.getAuthor(), textX, y + 14, islandMaxTextW, artistColor, isUltraMinimal, config.marqueeText, lastSongChangeTime);

        long time = System.currentTimeMillis();
        boolean isPlaying = !currentTrack.isPaused();

        if (isCassette) {
            renderCassetteReels(context, rightX - 31, y + 12);
        } else {
            for (int i = 0; i < 3; i++) {
                int barH = computeBeatBarHeight(i, 2, 7, time, isPlaying);
                int barX = rightX - 22 + (i * 4);
                int barY = y + pillHeight - 8 - barH;
                int eqBarColor = (0xEE << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                    eqBarColor = (i % 2 == 0) ? 0xFF00FFFF : 0xFFFF007F;
                } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    eqBarColor = 0xFFFFAA00;
                } else if (isVinyl) {
                    eqBarColor = 0xFF9AA0A6;
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    eqBarColor = 0xFF1DB954;
                } else if (isUltraMinimal) {
                    eqBarColor = 0xCCFFFFFF;
                }
                DrawHelper.fillSafe(context, barX, barY, barX + 2, y + pillHeight - 8, eqBarColor);
            }
        }

        String playIcon = currentTrack.isPaused() ? "\u25B6" : "||";
        int iconOffset = currentTrack.isPaused() ? 1 : 0;
        DrawHelper.drawComponentSafe(context, textRenderer, playIcon, rightX - 7 + iconOffset, y + 8, playCol, isUltraMinimal);

        if (config.showProgressBar) {
            int barX1 = isUltraMinimal ? textX : (x + 6);
            int barX2 = isUltraMinimal ? rightX : (x + pillWidth - 6);
            int barW = Math.max(20, barX2 - barX1);
            int barY = isUltraMinimal ? (y + pillHeight - 1) : (y + pillHeight - 2);
            DrawHelper.fillSafe(context, barX1, barY, barX1 + barW, barY + 1, isUltraMinimal ? 0x44FFFFFF : 0x30FFFFFF);

            double pct = Math.min(Math.max(currentTrack.getProgressPercent(), 0.0), 1.0);
            int filled = (int) Math.round(barW * pct);
            if (filled > 0) {
                int fillCol = (0xFF << 24) | (r << 16) | (g << 8) | b;
                if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                    fillCol = 0xFF00FFFF;
                } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                    fillCol = 0xFFFFAA00;
                } else if (isVinyl) {
                    fillCol = 0xFFE0E0E0;
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    fillCol = 0xFF1DB954;
                } else if (isCassette) {
                    fillCol = 0xFFFF9800;
                }
                DrawHelper.fillSafe(context, barX1, barY, barX1 + filled, barY + 1, fillCol);
            }
        }
    }

    private void renderThemedCard(GuiGraphics context, Font textRenderer, int x, int y, int width, int height, ModConfig config) {
        int accent = coverArtManager.getDominantColor();
        int tinted = applyDimensionTint(accent, config);
        int r = (tinted >> 16) & 0xFF;
        int g = (tinted >> 8) & 0xFF;
        int b = tinted & 0xFF;

        boolean isUltraMinimal = (config.theme == ModConfig.HudTheme.ULTRA_MINIMAL);

        // Feature 1: Dynamic Beat-Reactive RGB / Ambilight Halo Glow (skipped in Ultra Minimal)
        if (config.glowEffect && !isUltraMinimal) {
            boolean playingNow = !currentTrack.isPaused();
            float pulse = (playingNow && targetMeterActive)
                    ? (0.28f + smoothBeat * 1.55f)
                    : (playingNow ? cachedGlowPulse : 0.35f);
            int glowAlpha = Math.min(135, (int) (38 * pulse));
            int glowAlphaOuter = Math.min(76, (int) (20 * pulse));

            int gr = r, gg = g, gb = b;
            if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                gr = 0x1D; gg = 0xB9; gb = 0x54;
            } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                gr = 0xE6; gg = 0x7E; gb = 0x22;
            }

            int ambilightColor = (glowAlpha << 24) | (gr << 16) | (gg << 8) | gb;
            int ambilightOuterColor = (glowAlphaOuter << 24) | (gr << 16) | (gg << 8) | gb;

            DrawHelper.fillSafe(context, x - 4, y - 4, x + width + 4, y + height + 4, ambilightOuterColor);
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
            case SPOTIFY_DARK:
                bgColor = 0xF4121212;
                borderColor = 0xFF282828;
                titleColor = 0xFFFFFFFF;
                artistColor = 0xFFB3B3B3;
                break;
            case RETRO_CASSETTE:
                bgColor = 0xF61B1714;
                borderColor = 0xFFD97724;
                titleColor = 0xFFFFF3E0;
                artistColor = 0xFFFFB74D;
                break;
            case ULTRA_MINIMAL:
                titleColor = 0xFFFFFFFF;
                artistColor = 0xFFD4DCE6;
                break;
            case MODERN_DARK:
            default:
                bgColor = 0xE60E1015;
                borderColor = (0x44 << 24) | (r << 16) | (g << 8) | b;
                break;
        }

        if (!isUltraMinimal) {
            DrawHelper.fillSafe(context, x + 3, y, x + width - 3, y + height, bgColor);
            DrawHelper.fillSafe(context, x, y + 3, x + width, y + height - 3, bgColor);

            if (config.theme == ModConfig.HudTheme.GLASSMORPHISM) {
                DrawHelper.fillSafe(context, x + 3, y + 1, x + width - 3, y + 2, 0x88FFFFFF);
            } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                // Signature Spotify Green vertical accent bar on the left
                DrawHelper.fillSafe(context, x + 1, y + 5, x + 3, y + height - 5, 0xFF1DB954);
            } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                // Retro cassette top label stripe + 4 metallic corner screws
                DrawHelper.fillSafe(context, x + 3, y + 1, x + width - 3, y + 4, 0x55E67E22);
                DrawHelper.fillSafe(context, x + 3, y + 3, x + 5, y + 5, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + width - 5, y + 3, x + width - 3, y + 5, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + 3, y + height - 5, x + 5, y + height - 3, 0xFF8D847B);
                DrawHelper.fillSafe(context, x + width - 5, y + height - 5, x + width - 3, y + height - 3, 0xFF8D847B);
            } else if (config.theme != ModConfig.HudTheme.MINECRAFT_RPG && config.theme != ModConfig.HudTheme.VINYL_RECORD) {
                int glowColor = (0x1A << 24) | (r << 16) | (g << 8) | b;
                DrawHelper.fillSafe(context, x + 3, y + 2, x + width - 3, y + height - 2, glowColor);
            }

            DrawHelper.fillSafe(context, x + 3, y, x + width - 3, y + 1, borderColor);
            DrawHelper.fillSafe(context, x + 3, y + height - 1, x + width - 3, y + height, borderColor);
            DrawHelper.fillSafe(context, x, y + 3, x + 1, y + height - 3, borderColor);
            DrawHelper.fillSafe(context, x + width - 1, y + 3, x + width, y + height - 3, borderColor);
        }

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
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    coverBorderColor = 0xFF2A2A2A;
                } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                    coverBorderColor = 0xFFD97724;
                } else if (isUltraMinimal) {
                    coverBorderColor = 0x55FFFFFF;
                }
                if (isUltraMinimal) {
                    DrawHelper.fillSafe(context, coverX + 1, coverY + 1, coverX + coverSize + 2, coverY + coverSize + 2, 0x66000000);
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

        // Top-right corner live time counter (cached pixel width)
        String timeStr = currentTrack.getFormattedProgress();
        if (!timeStr.equals(cachedTimeStr)) {
            cachedTimeStr = timeStr;
            cachedTimeW = textRenderer.width(timeStr);
        }
        int timeW = cachedTimeW;
        int timeX = x + width - timeW - 8;
        int timeY = y + 5;
        int timeColor = 0x88A0AAB8;
        if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
            timeColor = 0xAA00FFFF;
        } else if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
            timeColor = 0xAAFFAA00;
        } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
            timeColor = 0xCCB3B3B3;
        } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
            timeColor = 0xCCFFB74D;
        } else if (isUltraMinimal) {
            timeColor = 0xCCFFFFFF;
        }
        DrawHelper.drawComponentSafe(context, textRenderer, timeStr, timeX, timeY, timeColor, true);

        int controlsRightX = x + width - 8;
        int badgeX = controlsRightX - 24;
        int eqStartX = (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) ? (badgeX - 36) : (badgeX - 28);

        int titleMaxW = Math.max(40, timeX - textStartX - 6);
        int artistMaxW = isUltraMinimal
                ? Math.max(40, controlsRightX - 16 - textStartX)
                : Math.max(40, eqStartX - textStartX - 6);

        DrawHelper.drawMarqueeOrTruncate(context, textRenderer, currentTrack.getTitle(), textStartX, textCenterY - 10, titleMaxW, titleColor, true, config.marqueeText, lastSongChangeTime);
        DrawHelper.drawMarqueeOrTruncate(context, textRenderer, currentTrack.getAuthor(), textStartX, textCenterY + 2, artistMaxW, artistColor, true, config.marqueeText, lastSongChangeTime);

        int controlsCenterY = y + (height - 8) / 2 + 1;
        boolean isPlaying = !currentTrack.isPaused();

        if (isUltraMinimal) {
            String minIcon = currentTrack.isPaused() ? "\u25B6" : "||";
            DrawHelper.drawComponentSafe(context, textRenderer, minIcon, controlsRightX - 8, textCenterY + 2, 0xCCFFFFFF, true);
        } else {
            DrawHelper.drawComponentSafe(context, textRenderer, ">>", controlsRightX - 10, controlsCenterY - 4, 0x99FFFFFF, false);

            int badgeY = controlsCenterY - 5;
            int badgeBgColor = (0xDD << 24) | (r << 16) | (g << 8) | b;
            int playIconColor = 0xFFFFFFFF;
            if (config.theme == ModConfig.HudTheme.MINECRAFT_RPG) {
                badgeBgColor = 0xFF8B5A2B;
            } else if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
                badgeBgColor = 0xFF2A2D34;
            } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                badgeBgColor = 0xFF1DB954;
                playIconColor = 0xFF0A0A0A;
            } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                badgeBgColor = 0xFFD97724;
                playIconColor = 0xFF1B1714;
            }
            DrawHelper.fillSafe(context, badgeX, badgeY, badgeX + 11, badgeY + 11, badgeBgColor);

            String playIcon = currentTrack.isPaused() ? "\u25B6" : "||";
            int iconOffset = currentTrack.isPaused() ? 3 : 2;
            DrawHelper.drawComponentSafe(context, textRenderer, playIcon, badgeX + iconOffset, badgeY + 2, playIconColor, false);
            DrawHelper.drawComponentSafe(context, textRenderer, "<<", badgeX - 14, controlsCenterY - 4, 0x99FFFFFF, false);

            if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                renderCassetteReels(context, eqStartX, controlsCenterY);
            } else {
                int eqBottomY = controlsCenterY + 6;
                long time = System.currentTimeMillis();
                for (int i = 0; i < 3; i++) {
                    int barH = computeBeatBarHeight(i, 2, 9, time, isPlaying);
                    int barX = eqStartX + (i * 4);
                    int barY = eqBottomY - barH;
                    int eqBarColor = (0xCC << 24) | (r << 16) | (g << 8) | b;
                    if (config.theme == ModConfig.HudTheme.CYBERPUNK_NEON) {
                        eqBarColor = (i % 2 == 0) ? 0xFF00FFFF : 0xFFFF007F;
                    } else if (config.theme == ModConfig.HudTheme.VINYL_RECORD) {
                        eqBarColor = 0xFF9AA0A6;
                    } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                        eqBarColor = 0xFF1DB954;
                    }
                    DrawHelper.fillSafe(context, barX, barY, barX + 2, eqBottomY, eqBarColor);
                }
            }
        }

        if (config.showProgressBar) {
            int barStartX = isUltraMinimal ? textStartX : (x + 6);
            int barWidth = isUltraMinimal ? Math.max(40, (x + width - 8) - textStartX) : (width - 12);
            int barY = isUltraMinimal ? (textCenterY + 14) : (y + height - 5);
            int barHeight = 2;

            DrawHelper.fillSafe(context, barStartX, barY, barStartX + barWidth, barY + barHeight, isUltraMinimal ? 0x44FFFFFF : 0x33FFFFFF);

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
                } else if (config.theme == ModConfig.HudTheme.SPOTIFY_DARK) {
                    fillProgressColor = 0xFF1DB954;
                } else if (config.theme == ModConfig.HudTheme.RETRO_CASSETTE) {
                    fillProgressColor = 0xFFFF9800;
                }
                DrawHelper.fillSafe(context, barStartX, barY, barStartX + progressFilled, barY + barHeight, fillProgressColor);
            }

            if (!isUltraMinimal) {
                int dotX = barStartX + progressFilled;
                int dotY = barY - 1;
                DrawHelper.fillSafe(context, dotX - 1, dotY, dotX + 2, dotY + 4, 0xFFFFFFFF);
                DrawHelper.fillSafe(context, dotX - 2, dotY + 1, dotX + 3, dotY + 3, 0xFFFFFFFF);
            }
        }
    }

    private void renderCassetteReels(GuiGraphics context, int startX, int centerY) {
        // Mini cassette tape window housing with two spinning reels
        int winX1 = startX - 2;
        int winY1 = centerY - 5;
        int winX2 = startX + 20;
        int winY2 = centerY + 6;
        DrawHelper.fillSafe(context, winX1, winY1, winX2, winY2, 0xFF0E0B09);
        DrawHelper.fillSafe(context, winX1, winY1, winX2, winY1 + 1, 0x88D97724);
        DrawHelper.fillSafe(context, winX1, winY2 - 1, winX2, winY2, 0x88D97724);

        // Tape ribbon connecting the two reels
        DrawHelper.fillSafe(context, startX + 3, centerY - 3, startX + 15, centerY - 2, 0xFF5D4037);

        float rad = (float) Math.toRadians(vinylAngle * 1.4f);
        int dx = Math.round((float) Math.cos(rad) * 2.0f);
        int dy = Math.round((float) Math.sin(rad) * 2.0f);

        int[] reelCenters = {startX + 3, startX + 15};
        for (int cx : reelCenters) {
            DrawHelper.fillSafe(context, cx - 3, centerY - 2, cx + 4, centerY + 4, 0xFFD7CCC8);
            DrawHelper.fillSafe(context, cx - 2, centerY - 3, cx + 3, centerY + 5, 0xFFD7CCC8);
            DrawHelper.fillSafe(context, cx - 1, centerY, cx + 2, centerY + 2, 0xFF1B1714);
            // Rotating spoke notch
            DrawHelper.fillSafe(context, cx + dx, centerY + 1 + dy, cx + dx + 1, centerY + 2 + dy, 0xFFE67E22);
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
