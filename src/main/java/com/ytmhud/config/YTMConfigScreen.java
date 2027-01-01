package com.ytmhud.config;

import com.ytmhud.gui.YTMStatsScreen;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

public class YTMConfigScreen extends Screen {
    public static volatile boolean isConfigOpen = false;
    private static final float[] SCALE_PRESETS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f};
    private static MethodHandle superExtract1Arg = null;
    private static boolean superExtract1Resolved = false;

    private final Screen parent;
    private final ModConfig config;
    private EditBox xField;
    private EditBox yField;

    public YTMConfigScreen(Screen parent) {
        super(Component.translatable("ytmhud.config.title"));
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
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)),
                btn -> {
                    config.enabled = !config.enabled;
                    btn.setMessage(Component.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)));
                    config.save();
                }
        ).bounds(leftX, startY, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)),
                btn -> {
                    config.position = getNextPosition(config.position);
                    btn.setMessage(Component.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)));
                    config.save();
                }
        ).bounds(rightX, startY, btnWidth, btnHeight).build());

        // Row 1: Theme | HUD Scale
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.theme", getThemeComponent(config.theme)),
                btn -> {
                    config.theme = getNextTheme(config.theme);
                    btn.setMessage(Component.translatable("ytmhud.config.theme", getThemeComponent(config.theme)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.scale", formatScale(config.hudScale)),
                btn -> {
                    config.hudScale = getNextScale(config.hudScale);
                    btn.setMessage(Component.translatable("ytmhud.config.scale", formatScale(config.hudScale)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep, btnWidth, btnHeight).build());

        // Row 2: Dynamic Island | Volume Bar
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)),
                btn -> {
                    config.dynamicIsland = !config.dynamicIsland;
                    btn.setMessage(Component.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 2, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.volume_bar", getStatusComponent(config.showVolumeBar)),
                btn -> {
                    config.showVolumeBar = !config.showVolumeBar;
                    btn.setMessage(Component.translatable("ytmhud.config.volume_bar", getStatusComponent(config.showVolumeBar)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep * 2, btnWidth, btnHeight).build());

        // Row 3: Lyrics | 2-Line Lyrics
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)),
                btn -> {
                    config.showLyrics = !config.showLyrics;
                    btn.setMessage(Component.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 3, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.two_line_lyrics", getStatusComponent(config.twoLineLyrics)),
                btn -> {
                    config.twoLineLyrics = !config.twoLineLyrics;
                    btn.setMessage(Component.translatable("ytmhud.config.two_line_lyrics", getStatusComponent(config.twoLineLyrics)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep * 3, btnWidth, btnHeight).build());

        // Row 4: Album Art | Marquee Text
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)),
                btn -> {
                    config.showAlbumArt = !config.showAlbumArt;
                    btn.setMessage(Component.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 4, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.marquee", getStatusComponent(config.marqueeText)),
                btn -> {
                    config.marqueeText = !config.marqueeText;
                    btn.setMessage(Component.translatable("ytmhud.config.marquee", getStatusComponent(config.marqueeText)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep * 4, btnWidth, btnHeight).build());

        // Row 5: Smart Mute Game Music | Discord RPC
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.mute_mc_music", getStatusComponent(config.autoMuteGameMusic)),
                btn -> {
                    config.autoMuteGameMusic = !config.autoMuteGameMusic;
                    btn.setMessage(Component.translatable("ytmhud.config.mute_mc_music", getStatusComponent(config.autoMuteGameMusic)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 5, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)),
                btn -> {
                    config.discordRpc = !config.discordRpc;
                    btn.setMessage(Component.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep * 5, btnWidth, btnHeight).build());

        // Row 6: RGB Glow | Cinematic Animation
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)),
                btn -> {
                    config.glowEffect = !config.glowEffect;
                    btn.setMessage(Component.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 6, btnWidth, btnHeight).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)),
                btn -> {
                    config.cinematicAnimation = !config.cinematicAnimation;
                    btn.setMessage(Component.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)));
                    config.save();
                }
        ).bounds(rightX, startY + rowStep * 6, btnWidth, btnHeight).build());

        // Row 7: Dimension Adaptation (full width)
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)),
                btn -> {
                    config.dimensionAdaptation = !config.dimensionAdaptation;
                    btn.setMessage(Component.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)));
                    config.save();
                }
        ).bounds(leftX, startY + rowStep * 7, btnWidth * 2 + 10, btnHeight).build());

        // Row 8: X Field + Y Field + Reset Position
        int coordY = startY + rowStep * 8 + 1;
        xField = new EditBox(Minecraft.getInstance().font, leftX + 15, coordY, 66, btnHeight, Component.literal("X"));
        xField.setValue(String.valueOf(config.offsetX));
        xField.setResponder(val -> {
            try {
                config.offsetX = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addRenderableWidget(xField);

        yField = new EditBox(Minecraft.getInstance().font, leftX + 102, coordY, 66, btnHeight, Component.literal("Y"));
        yField.setValue(String.valueOf(config.offsetY));
        yField.setResponder(val -> {
            try {
                config.offsetY = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addRenderableWidget(yField);

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.reset_pos"),
                btn -> {
                    config.offsetX = 10;
                    config.offsetY = 10;
                    xField.setValue("10");
                    yField.setValue("10");
                    config.save();
                }
        ).bounds(centerX + 21, coordY, 134, btnHeight).build());

        // Details button inside top-right corner of the Statistics box
        int statsY = coordY + 22;
        if (statsY + 34 <= this.height - 24) {
            this.addRenderableWidget(Button.builder(
                    Component.translatable("ytmhud.config.stats_btn"),
                    btn -> openScreenSafe(new YTMStatsScreen(this))
            ).bounds(centerX + 155 - 74, statsY + 3, 70, 14).build());
        }

        // Footer: Done & Save (centered)
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.done"),
                btn -> closeToParent()
        ).bounds(centerX - 100, this.height - 22, 200, 18).build());
    }

    private static String formatScale(float scale) {
        if (Math.abs(scale * 10.0f - Math.round(scale * 10.0f)) < 0.05f) {
            return String.format(java.util.Locale.ROOT, "%.1fx", scale);
        }
        return String.format(java.util.Locale.ROOT, "%.2fx", scale);
    }

    private static float getNextScale(float current) {
        for (int i = 0; i < SCALE_PRESETS.length; i++) {
            if (Math.abs(current - SCALE_PRESETS[i]) < 0.05f) {
                return SCALE_PRESETS[(i + 1) % SCALE_PRESETS.length];
            }
        }
        return 1.0f;
    }

    private Component getStatusComponent(boolean active) {
        return Component.translatable(active ? "ytmhud.config.on" : "ytmhud.config.off");
    }

    private Component getPositionComponent(ModConfig.HudPosition pos) {
        if (pos == null) return Component.translatable("ytmhud.pos.top_left");
        switch (pos) {
            case TOP_RIGHT: return Component.translatable("ytmhud.pos.top_right");
            case BOTTOM_LEFT: return Component.translatable("ytmhud.pos.bottom_left");
            case BOTTOM_RIGHT: return Component.translatable("ytmhud.pos.bottom_right");
            case TOP_LEFT:
            default: return Component.translatable("ytmhud.pos.top_left");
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

    private Component getThemeComponent(ModConfig.HudTheme theme) {
        if (theme == null) return Component.translatable("ytmhud.theme.modern_dark");
        switch (theme) {
            case GLASSMORPHISM: return Component.translatable("ytmhud.theme.glassmorphism");
            case CYBERPUNK_NEON: return Component.translatable("ytmhud.theme.cyberpunk_neon");
            case MINECRAFT_RPG: return Component.translatable("ytmhud.theme.minecraft_rpg");
            case VINYL_RECORD: return Component.translatable("ytmhud.theme.vinyl_record");
            case SPOTIFY_DARK: return Component.translatable("ytmhud.theme.spotify_dark");
            case RETRO_CASSETTE: return Component.translatable("ytmhud.theme.retro_cassette");
            case ULTRA_MINIMAL: return Component.translatable("ytmhud.theme.ultra_minimal");
            case MODERN_DARK:
            default: return Component.translatable("ytmhud.theme.modern_dark");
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
        String hLabel = Component.translatable("ytmhud.stats.hours").getString();
        String mLabel = Component.translatable("ytmhud.stats.minutes").getString();
        if (hours > 0) {
            return hours + " " + hLabel + " " + minutes + " " + mLabel;
        }
        return minutes + " " + mLabel;
    }

    private String getLocalizedTopArtist() {
        if (config.topArtists == null || config.topArtists.isEmpty()) {
            return Component.translatable("ytmhud.stats.none").getString();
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
            return Component.translatable("ytmhud.stats.none").getString();
        }
        String countStr = Component.translatable("ytmhud.stats.songs_count", Math.max(1, max)).getString();
        return best + " " + countStr;
    }

    // Minecraft 26.2 / 26.3 entrypoint (remapped to extractRenderState(GuiGraphicsExtractor,int,int,float))
    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        renderOverlayPanels(context);
        super.render(context, mouseX, mouseY, delta);
    }

    // Minecraft 26.4+ entrypoint (single-argument extractRenderState(GuiGraphicsExtractor))
    public void extractRenderState(GuiGraphics context) {
        renderOverlayPanels(context);
        invokeSuperExtract1Arg(context);
    }

    private void invokeSuperExtract1Arg(GuiGraphics context) {
        try {
            if (!superExtract1Resolved) {
                superExtract1Resolved = true;
                superExtract1Arg = MethodHandles.lookup().findSpecial(
                        Screen.class, "extractRenderState",
                        MethodType.methodType(void.class, GuiGraphics.class),
                        YTMConfigScreen.class
                );
            }
            if (superExtract1Arg != null) {
                superExtract1Arg.invoke(this, context);
            }
        } catch (Throwable ignored) {}
    }

    private void renderOverlayPanels(GuiGraphics context) {
        net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
        String titleStr = this.title.getString();
        DrawHelper.drawComponentSafe(context, font, titleStr, (this.width - font.width(titleStr)) / 2, 5, 0xFFFFFFFF, true);

        int centerX = this.width / 2;
        int btnWidth = 150;
        int startY = computeStartY();
        int leftX = centerX - btnWidth - 5;
        int coordY = startY + 20 * 8 + 1;

        DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, "\u00a7eX:", leftX, coordY + 5, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, "\u00a7eY:", leftX + 87, coordY + 5, 0xFFFFFFFF, true);

        int statsY = coordY + 22;
        int statsBoxH = 34;
        if (statsY + statsBoxH <= this.height - 24) {
            int statsBoxW = 310;
            int statsBoxX = centerX - (statsBoxW / 2);

            DrawHelper.fillSafe(context, statsBoxX - 1, statsY - 1, statsBoxX + statsBoxW + 1, statsY + statsBoxH + 1, 0x44FFFFFF);
            DrawHelper.fillSafe(context, statsBoxX, statsY, statsBoxX + statsBoxW, statsY + statsBoxH, 0xDD0D0F14);

            Component statsTitle = Component.translatable("ytmhud.stats.title");
            Component statsTime = Component.translatable("ytmhud.stats.time", getLocalizedTotalTime(), config.songsPlayedCount);
            Component statsArtist = Component.translatable("ytmhud.stats.top_artist", getLocalizedTopArtist());

            DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, statsTitle.getString(), statsBoxX + 6, statsY + 3, 0xFFFFAA00, true);
            DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, statsTime.getString(), statsBoxX + 6, statsY + 13, 0xFFAAAAAA, false);
            DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, statsArtist.getString(), statsBoxX + 6, statsY + 23, 0xFFAAAAAA, false);
        }
    }

    private void closeToParent() {
        isConfigOpen = false;
        config.save();
        openScreenSafe(this.parent);
    }

    private void openScreenSafe(Screen target) {
        if (this.minecraft != null) {
            try {
                for (java.lang.reflect.Method m : this.minecraft.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class) {
                        if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                            m.invoke(this.minecraft, target);
                            break;
                        }
                    }
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void onClose() {
        closeToParent();
    }

    @Override
    public void removed() {
        isConfigOpen = false;
        super.removed();
    }
}
