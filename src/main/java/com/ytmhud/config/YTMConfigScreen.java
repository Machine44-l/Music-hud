package com.ytmhud.config;

import com.ytmhud.render.DrawHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public class YTMConfigScreen extends Screen {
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
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int startY = this.height / 5 - 15;
        int btnWidth = 150;
        int btnHeight = 20;

        // 1. HUD Durumu
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)),
                btn -> {
                    config.enabled = !config.enabled;
                    btn.setMessage(Component.translatable("ytmhud.config.hud_status", getStatusComponent(config.enabled)));
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY, btnWidth, btnHeight).build());

        // 2. HUD Konumu
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)),
                btn -> {
                    config.position = getNextPosition(config.position);
                    btn.setMessage(Component.translatable("ytmhud.config.hud_position", getPositionComponent(config.position)));
                    config.save();
                }
        ).bounds(centerX + 5, startY, btnWidth, btnHeight).build());

        // 3. Tema Secimi
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.theme", getThemeComponent(config.theme)),
                btn -> {
                    config.theme = getNextTheme(config.theme);
                    btn.setMessage(Component.translatable("ytmhud.config.theme", getThemeComponent(config.theme)));
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY + 24, btnWidth, btnHeight).build());

        // 4. Dinamik Ada
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)),
                btn -> {
                    config.dynamicIsland = !config.dynamicIsland;
                    btn.setMessage(Component.translatable("ytmhud.config.dynamic_island", getStatusComponent(config.dynamicIsland)));
                    config.save();
                }
        ).bounds(centerX + 5, startY + 24, btnWidth, btnHeight).build());

        // 5. Sarki Sozleri (Karaoke)
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)),
                btn -> {
                    config.showLyrics = !config.showLyrics;
                    btn.setMessage(Component.translatable("ytmhud.config.lyrics", getStatusComponent(config.showLyrics)));
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY + 48, btnWidth, btnHeight).build());

        // 6. Album Kapagi
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)),
                btn -> {
                    config.showAlbumArt = !config.showAlbumArt;
                    btn.setMessage(Component.translatable("ytmhud.config.album_art", getStatusComponent(config.showAlbumArt)));
                    config.save();
                }
        ).bounds(centerX + 5, startY + 48, btnWidth, btnHeight).build());

        // 7. RGB Ambilight Isik Halkasi
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)),
                btn -> {
                    config.glowEffect = !config.glowEffect;
                    btn.setMessage(Component.translatable("ytmhud.config.glow", getStatusComponent(config.glowEffect)));
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY + 72, btnWidth, btnHeight).build());

        // 8. Sinematik Gecis Animasyonu
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)),
                btn -> {
                    config.cinematicAnimation = !config.cinematicAnimation;
                    btn.setMessage(Component.translatable("ytmhud.config.animation", getStatusComponent(config.cinematicAnimation)));
                    config.save();
                }
        ).bounds(centerX + 5, startY + 72, btnWidth, btnHeight).build());

        // 9. X Koordinat Yazma Alani
        xField = new EditBox(net.minecraft.client.Minecraft.getInstance().font, centerX - btnWidth - 5 + 25, startY + 98, 120, 18, Component.literal("X"));
        xField.setValue(String.valueOf(config.offsetX));
        xField.setResponder(val -> {
            try {
                config.offsetX = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addRenderableWidget(xField);

        // 10. Y Koordinat Yazma Alani
        yField = new EditBox(net.minecraft.client.Minecraft.getInstance().font, centerX + 5 + 25, startY + 98, 120, 18, Component.literal("Y"));
        yField.setValue(String.valueOf(config.offsetY));
        yField.setResponder(val -> {
            try {
                config.offsetY = Integer.parseInt(val.trim());
                config.save();
            } catch (NumberFormatException ignored) {}
        });
        this.addRenderableWidget(yField);

        // 11. Discord RPC Durumu
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)),
                btn -> {
                    config.discordRpc = !config.discordRpc;
                    btn.setMessage(Component.translatable("ytmhud.config.discord", getStatusComponent(config.discordRpc)));
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY + 120, btnWidth, btnHeight).build());

        // 12. Boyut/Atmosfer Renk Uyumu (Nether/End)
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)),
                btn -> {
                    config.dimensionAdaptation = !config.dimensionAdaptation;
                    btn.setMessage(Component.translatable("ytmhud.config.dimension", getStatusComponent(config.dimensionAdaptation)));
                    config.save();
                }
        ).bounds(centerX + 5, startY + 120, btnWidth, btnHeight).build());

        // 13. Konumu Sifirla
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.reset_pos"),
                btn -> {
                    config.offsetX = 10;
                    config.offsetY = 10;
                    xField.setValue("10");
                    yField.setValue("10");
                    config.save();
                }
        ).bounds(centerX - btnWidth - 5, startY + 144, btnWidth * 2 + 10, btnHeight).build());

        // Tamam / Geri Don
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.config.done"),
                btn -> {
                    config.save();
        if (this.minecraft != null) {
            try {
                for (java.lang.reflect.Method m : this.minecraft.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == net.minecraft.client.gui.screens.Screen.class) {
                        if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                            m.invoke(this.minecraft, this.parent);
                            break;
                        }
                    }
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }
                }
        ).bounds(centerX - 100, this.height - 24, 200, 20).build());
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
            case VINYL_RECORD:
            default: return ModConfig.HudTheme.MODERN_DARK;
        }
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredString(net.minecraft.client.Minecraft.getInstance().font, this.title, this.width / 2, 6, 0xFFFFFFFF);

        int centerX = this.width / 2;
        int btnWidth = 150;
        int startY = this.height / 5 - 15;

        // X: ve Y: etiketleri
        DrawHelper.drawComponentSafe(context, net.minecraft.client.Minecraft.getInstance().font, "\u00a7eX:", centerX - btnWidth - 5, startY + 102, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, net.minecraft.client.Minecraft.getInstance().font, "\u00a7eY:", centerX + 5, startY + 102, 0xFFFFFFFF, true);

        // Feature 6: Dashboard Statistics Panel
        int statsY = startY + 168;
        int statsBoxW = 310;
        int statsBoxH = 36;
        int statsBoxX = centerX - (statsBoxW / 2);

        DrawHelper.fillSafe(context, statsBoxX - 1, statsY - 1, statsBoxX + statsBoxW + 1, statsY + statsBoxH + 1, 0x44FFFFFF);
        DrawHelper.fillSafe(context, statsBoxX, statsY, statsBoxX + statsBoxW, statsY + statsBoxH, 0xDD0D0F14);

        Component statsTitle = Component.translatable("ytmhud.stats.title");
        Component statsTime = Component.translatable("ytmhud.stats.time", config.getFormattedTotalTime(), config.songsPlayedCount);
        Component statsArtist = Component.translatable("ytmhud.stats.top_artist", config.getTopArtist());

        DrawHelper.drawComponentSafe(context, net.minecraft.client.Minecraft.getInstance().font, statsTitle.getString(), statsBoxX + 6, statsY + 4, 0xFFFFAA00, true);
        DrawHelper.drawComponentSafe(context, net.minecraft.client.Minecraft.getInstance().font, statsTime.getString(), statsBoxX + 6, statsY + 14, 0xFFAAAAAA, false);
        DrawHelper.drawComponentSafe(context, net.minecraft.client.Minecraft.getInstance().font, statsArtist.getString(), statsBoxX + 6, statsY + 24, 0xFFAAAAAA, false);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            try {
                for (java.lang.reflect.Method m : this.minecraft.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == net.minecraft.client.gui.screens.Screen.class) {
                        if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                            m.invoke(this.minecraft, this.parent);
                            break;
                        }
                    }
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }
    }
}
