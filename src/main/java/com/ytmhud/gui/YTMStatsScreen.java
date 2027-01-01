package com.ytmhud.gui;

import com.ytmhud.config.ModConfig;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

public class YTMStatsScreen extends Screen {
    private static MethodHandle superExtract1Arg = null;
    private static boolean superExtract1Resolved = false;

    private final Screen parent;
    private final ModConfig config;

    public YTMStatsScreen(Screen parent) {
        super(Component.translatable("ytmhud.stats_screen.title"));
        this.parent = parent;
        this.config = ModConfig.get();
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int boxY2 = Math.min(this.height - 28, (this.height + 178) / 2);

        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.stats_screen.back"),
                btn -> onClose()
        ).bounds(centerX - 75, boxY2 + 6, 150, 18).build());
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

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        renderStatsCard(context);
        super.render(context, mouseX, mouseY, delta);
    }

    public void extractRenderState(GuiGraphics context) {
        renderStatsCard(context);
        try {
            if (!superExtract1Resolved) {
                superExtract1Resolved = true;
                superExtract1Arg = MethodHandles.lookup().findSpecial(
                        Screen.class, "extractRenderState",
                        MethodType.methodType(void.class, GuiGraphics.class),
                        YTMStatsScreen.class
                );
            }
            if (superExtract1Arg != null) {
                superExtract1Arg.invoke(this, context);
            }
        } catch (Throwable ignored) {}
    }

    private void renderStatsCard(GuiGraphics context) {
        int centerX = this.width / 2;
        int boxW = Math.min(340, this.width - 20);
        int boxH = Math.min(176, this.height - 44);
        int boxX1 = centerX - boxW / 2;
        int boxY1 = Math.max(14, (this.height - boxH - 18) / 2);
        int boxX2 = boxX1 + boxW;
        int boxY2 = boxY1 + boxH;

        // Outer modal card
        DrawHelper.fillSafe(context, boxX1 - 2, boxY1 - 2, boxX2 + 2, boxY2 + 2, 0x44000000);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX2, boxY2, 0xF20D1017);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX2, boxY1 + 2, 0xFFFFAA00);
        DrawHelper.fillSafe(context, boxX1, boxY2 - 1, boxX2, boxY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX1 + 1, boxY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, boxX2 - 1, boxY1, boxX2, boxY2, 0x44FFFFFF);

        Font font = Minecraft.getInstance().font;
        String header = Component.translatable("ytmhud.stats_screen.title").getString();
        DrawHelper.drawComponentSafe(context, font, header, centerX - font.width(header) / 2, boxY1 + 7, 0xFFFFAA00, true);

        String summary = Component.translatable("ytmhud.stats.time", getLocalizedTotalTime(), config.songsPlayedCount).getString();
        DrawHelper.drawComponentSafe(context, font, summary, centerX - font.width(summary) / 2, boxY1 + 20, 0xFFD0D8E2, false);

        DrawHelper.fillSafe(context, boxX1 + 8, boxY1 + 33, boxX2 - 8, boxY1 + 34, 0x33FFFFFF);

        int colGap = 10;
        int colW = (boxW - 20 - colGap) / 2;
        int leftColX = boxX1 + 10;
        int rightColX = leftColX + colW + colGap;
        int listStartY = boxY1 + 40;

        // Vertical divider
        DrawHelper.fillSafe(context, leftColX + colW + colGap / 2, boxY1 + 38, leftColX + colW + colGap / 2 + 1, boxY2 - 8, 0x26FFFFFF);

        // Left Column: Top 5 Artists
        String top5Header = Component.translatable("ytmhud.stats_screen.top_artists").getString();
        DrawHelper.drawComponentSafe(context, font, top5Header, leftColX, listStartY, 0xFF55FF55, true);

        List<Map.Entry<String, Integer>> topList = config.getTopArtistsSorted(5);
        if (topList.isEmpty()) {
            String none = Component.translatable("ytmhud.stats.none").getString();
            DrawHelper.drawComponentSafe(context, font, none, leftColX, listStartY + 16, 0xFF778090, false);
        } else {
            for (int i = 0; i < topList.size(); i++) {
                Map.Entry<String, Integer> entry = topList.get(i);
                int rankColor = (i == 0) ? 0xFFFFD700 : (i == 1 ? 0xFFE0E6ED : (i == 2 ? 0xFFDF8F49 : 0xFFAAB4C2));
                String countBadge = " (" + entry.getValue() + ")";
                String prefix = "#" + (i + 1) + " ";
                int maxArtistW = Math.max(30, colW - font.width(prefix) - font.width(countBadge) - 2);
                String cleanArtist = DrawHelper.truncateToPixelWidth(font, entry.getKey(), maxArtistW);
                int rowY = listStartY + 15 + (i * 18);
                DrawHelper.drawComponentSafe(context, font, prefix + cleanArtist + "\u00a77" + countBadge, leftColX, rowY, rankColor, i == 0);
            }
        }

        // Right Column: Recent Played Songs
        String recentHeader = Component.translatable("ytmhud.stats_screen.recent_songs").getString();
        DrawHelper.drawComponentSafe(context, font, recentHeader, rightColX, listStartY, 0xFF55FFFF, true);

        List<String> recent = config.recentSongs;
        int maxRows = Math.max(1, (boxY2 - (listStartY + 16)) / 14);
        if (recent == null || recent.isEmpty()) {
            String none = Component.translatable("ytmhud.stats.none").getString();
            DrawHelper.drawComponentSafe(context, font, none, rightColX, listStartY + 16, 0xFF778090, false);
        } else {
            int count = Math.min(maxRows, recent.size());
            for (int i = 0; i < count; i++) {
                String item = "\u2022 " + recent.get(i);
                String fitted = DrawHelper.truncateToPixelWidth(font, item, colW - 2);
                int rowY = listStartY + 15 + (i * 14);
                DrawHelper.drawComponentSafe(context, font, fitted, rightColX, rowY, (i == 0) ? 0xFFFFFFFF : 0xFFB0BAC6, false);
            }
        }
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            try {
                for (Method m : mc.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class) {
                        if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                            m.invoke(mc, this.parent);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }
}
