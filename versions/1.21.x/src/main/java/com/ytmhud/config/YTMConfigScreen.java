package com.ytmhud.config;

import com.ytmhud.gui.YTMStatsScreen;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.Locale;
import java.util.Map;

public class YTMConfigScreen extends Screen {
    public static volatile boolean isConfigOpen = false;
    private static final float[] SCALE_PRESETS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f};

    private final Screen parent;
    private final ModConfig config;
    private TextFieldWidget xField;
    private TextFieldWidget yField;
    private ButtonWidget statsDetailsBtn;

    public YTMConfigScreen(Screen parent) {
        super(Text.translatable("ytmhud.config.title"));
        this.parent = parent;
        this.config = ModConfig.get();
        if (this.config.position == null) this.config.position = ModConfig.HudPosition.TOP_LEFT;
        if (this.config.theme == null) this.config.theme = ModConfig.HudTheme.MODERN_DARK;
        if (this.config.hudScale < 0.45f || this.config.hudScale > 2.5f) this.config.hudScale = 1.0f;
        this.config.autoHide = false;
    }

    private int computeStartY() {
        return Math.max(18, (this.height - 238) / 2);
    }

    @Override
    protected void init() {
        isConfigOpen = true;
        int centerX = this.width / 2;
        int startY = computeStartY();
        int btnWidth = 150;
        int btnHeight = 18;
        int rowStep = 20;
        int leftX = centerX - btnWidth - 5;
        int rightX = centerX + 5;

        // Row 0: HUD Status | HUD Position
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)),
                btn -> {
                    config.enabled = !config.enabled;
                    btn.setMessage(Text.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)));
                    config.save();
                }
        ).dimensions(leftX, startY, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)),
                btn -> {
                    config.position = getNextPosition(config.position);
                    btn.setMessage(Text.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)));
                    config.save();
                }
        ).dimensions(rightX, startY, btnWidth, btnHeight).build());

        // Row 1: Theme | HUD Scale
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.theme", getThemeComponent(config.theme)),
                btn -> {
                    config.theme = getNextTheme(config.theme);
                    btn.setMessage(Text.translatable("ytmhud.config.theme", getThemeComponent(config.theme)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.scale", formatScale(config.hudScale)),
                btn -> {
                    config.hudScale = getNextScale(config.hudScale);
                    btn.setMessage(Text.translatable("ytmhud.config.scale", formatScale(config.hudScale)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep, btnWidth, btnHeight).build());

        // Row 2: Dynamic Island | Volume Bar
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)),
                btn -> {
                    config.dynamicIsland = !config.dynamicIsland;
                    btn.setMessage(Text.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 2, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.volume_bar", getStatusComponent(config.showVolumeBar)),
                btn -> {
                    config.showVolumeBar = !config.showVolumeBar;
                    btn.setMessage(Text.translatable("ytmhud.config.volume_bar", getStatusComponent(config.showVolumeBar)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep * 2, btnWidth, btnHeight).build());

        // Row 3: Lyrics | 2-Line Lyrics
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)),
                btn -> {
                    config.showLyrics = !config.showLyrics;
                    btn.setMessage(Text.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 3, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.two_line_lyrics", getStatusComponent(config.twoLineLyrics)),
                btn -> {
                    config.twoLineLyrics = !config.twoLineLyrics;
                    btn.setMessage(Text.translatable("ytmhud.config.two_line_lyrics", getStatusComponent(config.twoLineLyrics)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep * 3, btnWidth, btnHeight).build());

        // Row 4: Album Art | Marquee Text
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)),
                btn -> {
                    config.showAlbumArt = !config.showAlbumArt;
                    btn.setMessage(Text.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 4, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.marquee", getStatusComponent(config.marqueeText)),
                btn -> {
                    config.marqueeText = !config.marqueeText;
                    btn.setMessage(Text.translatable("ytmhud.config.marquee", getStatusComponent(config.marqueeText)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep * 4, btnWidth, btnHeight).build());

        // Row 5: Smart Mute Game Music | Discord RPC
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.mute_mc_music", getStatusComponent(config.autoMuteGameMusic)),
                btn -> {
                    config.autoMuteGameMusic = !config.autoMuteGameMusic;
                    btn.setMessage(Text.translatable("ytmhud.config.mute_mc_music", getStatusComponent(config.autoMuteGameMusic)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 5, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)),
                btn -> {
                    config.discordRpc = !config.discordRpc;
                    btn.setMessage(Text.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep * 5, btnWidth, btnHeight).build());

        // Row 6: RGB Glow | Cinematic Animation
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)),
                btn -> {
                    config.glowEffect = !config.glowEffect;
                    btn.setMessage(Text.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 6, btnWidth, btnHeight).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)),
                btn -> {
                    config.cinematicAnimation = !config.cinematicAnimation;
                    btn.setMessage(Text.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)));
                    config.save();
                }
        ).dimensions(rightX, startY + rowStep * 6, btnWidth, btnHeight).build());

        // Row 7: Dimension Adaptation (full width)
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)),
                btn -> {
                    config.dimensionAdaptation = !config.dimensionAdaptation;
                    btn.setMessage(Text.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)));
                    config.save();
                }
        ).dimensions(leftX, startY + rowStep * 7, btnWidth * 2 + 10, btnHeight).build());

        // Row 8: X + Y + Reset Position
        int coordY = startY + rowStep * 8 + 1;
        xField = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, leftX + 15, coordY, 66, btnHeight, Text.literal("X"));
        xField.setText(String.valueOf(config.offsetX));
        xField.setChangedListener(val -> {
            try {
                config.offsetX = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addDrawableChild(xField);

        yField = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, leftX + 102, coordY, 66, btnHeight, Text.literal("Y"));
        yField.setText(String.valueOf(config.offsetY));
        yField.setChangedListener(val -> {
            try {
                config.offsetY = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addDrawableChild(yField);

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.reset_pos"),
                btn -> {
                    config.offsetX = 10;
                    config.offsetY = 10;
                    xField.setText("10");
                    yField.setText("10");
                    config.save();
                }
        ).dimensions(centerX + 21, coordY, 134, btnHeight).build());

        // Details button inside top-right corner of the Statistics box
        statsDetailsBtn = null;
        int statsY = coordY + 22;
        if (statsY + 34 <= this.height - 24) {
            statsDetailsBtn = ButtonWidget.builder(
                    Text.translatable("ytmhud.config.stats_btn"),
                    btn -> {
                        if (this.client != null) {
                            this.client.setScreen(new YTMStatsScreen(this));
                        }
                    }
            ).dimensions(centerX + 155 - 74, statsY + 3, 70, 14).build();
            this.addDrawableChild(statsDetailsBtn);
        }

        // Footer: Done & Save (centered)
        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.config.done"),
                btn -> closeToParent()
        ).dimensions(centerX - 100, this.height - 22, 200, 18).build());
    }

    private static String formatScale(float scale) {
        if (Math.abs(scale * 10.0f - Math.round(scale * 10.0f)) < 0.05f) {
            return String.format(Locale.ROOT, "%.1fx", scale);
        }
        return String.format(Locale.ROOT, "%.2fx", scale);
    }

    private static float getNextScale(float current) {
        for (int i = 0; i < SCALE_PRESETS.length; i++) {
            if (Math.abs(current - SCALE_PRESETS[i]) < 0.05f) {
                return SCALE_PRESETS[(i + 1) % SCALE_PRESETS.length];
            }
        }
        return 1.0f;
    }

    private Text getStatusComponent(boolean active) {
        return Text.translatable(active ? "ytmhud.config.on" : "ytmhud.config.off");
    }

    private Text getPositionComponent(ModConfig.HudPosition pos) {
        if (pos == null) return Text.translatable("ytmhud.pos.top_left");
        switch (pos) {
            case TOP_RIGHT: return Text.translatable("ytmhud.pos.top_right");
            case BOTTOM_LEFT: return Text.translatable("ytmhud.pos.bottom_left");
            case BOTTOM_RIGHT: return Text.translatable("ytmhud.pos.bottom_right");
            case TOP_LEFT:
            default: return Text.translatable("ytmhud.pos.top_left");
        }
    }

    private ModConfig.HudPosition getNextPosition(ModConfig.HudPosition current) {
        if (current == null) return ModConfig.HudPosition.TOP_LEFT;
        switch (current) {
            case TOP_LEFT: return ModConfig.HudPosition.TOP_RIGHT;
            case TOP_RIGHT: return ModConfig.HudPosition.BOTTOM_RIGHT;
            case BOTTOM_RIGHT: return ModConfig.HudPosition.BOTTOM_LEFT;
            case BOTTOM_LEFT:
            default: return ModConfig.HudPosition.TOP_LEFT;
        }
    }

    private Text getThemeComponent(ModConfig.HudTheme theme) {
        if (theme == null) return Text.translatable("ytmhud.theme.modern_dark");
        switch (theme) {
            case GLASSMORPHISM: return Text.translatable("ytmhud.theme.glassmorphism");
            case CYBERPUNK_NEON: return Text.translatable("ytmhud.theme.cyberpunk_neon");
            case MINECRAFT_RPG: return Text.translatable("ytmhud.theme.minecraft_rpg");
            case VINYL_RECORD: return Text.translatable("ytmhud.theme.vinyl_record");
            case SPOTIFY_DARK: return Text.translatable("ytmhud.theme.spotify_dark");
            case RETRO_CASSETTE: return Text.translatable("ytmhud.theme.retro_cassette");
            case ULTRA_MINIMAL: return Text.translatable("ytmhud.theme.ultra_minimal");
            case MODERN_DARK:
            default: return Text.translatable("ytmhud.theme.modern_dark");
        }
    }

    private ModConfig.HudTheme getNextTheme(ModConfig.HudTheme current) {
        if (current == null) return ModConfig.HudTheme.MODERN_DARK;
        switch (current) {
            case MODERN_DARK: return ModConfig.HudTheme.GLASSMORPHISM;
            case GLASSMORPHISM: return ModConfig.HudTheme.CYBERPUNK_NEON;
            case CYBERPUNK_NEON: return ModConfig.HudTheme.MINECRAFT_RPG;
            case MINECRAFT_RPG: return ModConfig.HudTheme.VINYL_RECORD;
            case VINYL_RECORD: return ModConfig.HudTheme.SPOTIFY_DARK;
            case SPOTIFY_DARK: return ModConfig.HudTheme.RETRO_CASSETTE;
            case RETRO_CASSETTE: return ModConfig.HudTheme.ULTRA_MINIMAL;
            case ULTRA_MINIMAL:
            default: return ModConfig.HudTheme.MODERN_DARK;
        }
    }

    private String getLocalizedTotalTime() {
        long hours = config.totalListeningSeconds / 3600;
        long minutes = (config.totalListeningSeconds % 3600) / 60;
        String hLabel = Text.translatable("ytmhud.stats.hours").getString();
        String mLabel = Text.translatable("ytmhud.stats.minutes").getString();
        if (hours > 0) {
            return hours + " " + hLabel + " " + minutes + " " + mLabel;
        }
        return minutes + " " + mLabel;
    }

    private String getLocalizedTopArtist() {
        if (config.topArtists == null || config.topArtists.isEmpty()) {
            return Text.translatable("ytmhud.stats.none").getString();
        }
        String best = null;
        int max = 0;
        for (Map.Entry<String, Integer> e : config.topArtists.entrySet()) {
            if (best == null || e.getValue() > max) {
                max = e.getValue();
                best = e.getKey();
            }
        }
        if (best == null) {
            return Text.translatable("ytmhud.stats.none").getString();
        }
        String countStr = Text.translatable("ytmhud.stats.songs_count", Math.max(1, max)).getString();
        return best + " " + countStr;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        String titleStr = this.title.getString();
        DrawHelper.drawComponentSafe(context, font, titleStr, (this.width - font.getWidth(titleStr)) / 2, 5, 0xFFFFFFFF, true);

        int centerX = this.width / 2;
        int btnWidth = 150;
        int startY = computeStartY();
        int leftX = centerX - btnWidth - 5;
        int coordY = startY + 20 * 8 + 1;

        DrawHelper.drawComponentSafe(context, font, "\u00a7eX:", leftX, coordY + 5, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, font, "\u00a7eY:", leftX + 87, coordY + 5, 0xFFFFFFFF, true);

        int statsY = coordY + 22;
        int statsBoxH = 34;
        if (statsY + statsBoxH <= this.height - 24) {
            int statsBoxW = 310;
            int statsBoxX = centerX - (statsBoxW / 2);

            DrawHelper.fillSafe(context, statsBoxX - 1, statsY - 1, statsBoxX + statsBoxW + 1, statsY + statsBoxH + 1, 0x44FFFFFF);
            DrawHelper.fillSafe(context, statsBoxX, statsY, statsBoxX + statsBoxW, statsY + statsBoxH, 0xDD0D0F14);

            Text statsTitle = Text.translatable("ytmhud.stats.title");
            Text statsTime = Text.translatable("ytmhud.stats.time", getLocalizedTotalTime(), config.songsPlayedCount);
            Text statsArtist = Text.translatable("ytmhud.stats.top_artist", getLocalizedTopArtist());

            DrawHelper.drawComponentSafe(context, font, statsTitle.getString(), statsBoxX + 6, statsY + 3, 0xFFFFAA00, true);
            DrawHelper.drawComponentSafe(context, font, statsTime.getString(), statsBoxX + 6, statsY + 13, 0xFFAAAAAA, false);
            DrawHelper.drawComponentSafe(context, font, statsArtist.getString(), statsBoxX + 6, statsY + 23, 0xFFAAAAAA, false);

            if (statsDetailsBtn != null) {
                statsDetailsBtn.render(context, mouseX, mouseY, delta);
            }
        }
    }

    private void closeToParent() {
        isConfigOpen = false;
        config.save();
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    public void close() {
        closeToParent();
    }

    @Override
    public void removed() {
        isConfigOpen = false;
        super.removed();
    }
}
