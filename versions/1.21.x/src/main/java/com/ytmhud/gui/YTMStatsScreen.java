package com.ytmhud.gui;

import com.ytmhud.config.ModConfig;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;

public class YTMStatsScreen extends Screen {
    private final Screen parent;
    private final ModConfig config;

    public YTMStatsScreen(Screen parent) {
        super(Text.translatable("ytmhud.stats_screen.title"));
        this.parent = parent;
        this.config = ModConfig.get();
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int boxH = Math.min(176, this.height - 44);
        int boxY1 = Math.max(14, (this.height - boxH - 18) / 2);
        int boxY2 = boxY1 + boxH;

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.stats_screen.back"),
                btn -> close()
        ).dimensions(centerX - 75, boxY2 + 6, 150, 18).build());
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

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int boxW = Math.min(340, this.width - 20);
        int boxH = Math.min(176, this.height - 44);
        int boxX1 = centerX - boxW / 2;
        int boxY1 = Math.max(14, (this.height - boxH - 18) / 2);
        int boxX2 = boxX1 + boxW;
        int boxY2 = boxY1 + boxH;

        DrawHelper.fillSafe(context, boxX1 - 2, boxY1 - 2, boxX2 + 2, boxY2 + 2, 0x44000000);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX2, boxY2, 0xF20D1017);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX2, boxY1 + 2, 0xFFFFAA00);
        DrawHelper.fillSafe(context, boxX1, boxY2 - 1, boxX2, boxY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, boxX1, boxY1, boxX1 + 1, boxY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, boxX2 - 1, boxY1, boxX2, boxY2, 0x44FFFFFF);

        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        String header = Text.translatable("ytmhud.stats_screen.title").getString();
        DrawHelper.drawComponentSafe(context, font, header, centerX - font.getWidth(header) / 2, boxY1 + 7, 0xFFFFAA00, true);

        String summary = Text.translatable("ytmhud.stats.time", getLocalizedTotalTime(), config.songsPlayedCount).getString();
        DrawHelper.drawComponentSafe(context, font, summary, centerX - font.getWidth(summary) / 2, boxY1 + 20, 0xFFD0D8E2, false);

        DrawHelper.fillSafe(context, boxX1 + 8, boxY1 + 33, boxX2 - 8, boxY1 + 34, 0x33FFFFFF);

        int colGap = 10;
        int colW = (boxW - 20 - colGap) / 2;
        int leftColX = boxX1 + 10;
        int rightColX = leftColX + colW + colGap;
        int listStartY = boxY1 + 40;

        DrawHelper.fillSafe(context, leftColX + colW + colGap / 2, boxY1 + 38, leftColX + colW + colGap / 2 + 1, boxY2 - 8, 0x26FFFFFF);

        // Left Column: Top 5 Artists
        String top5Header = Text.translatable("ytmhud.stats_screen.top_artists").getString();
        DrawHelper.drawComponentSafe(context, font, top5Header, leftColX, listStartY, 0xFF55FF55, true);

        List<Map.Entry<String, Integer>> topList = config.getTopArtistsSorted(5);
        if (topList.isEmpty()) {
            String none = Text.translatable("ytmhud.stats.none").getString();
            DrawHelper.drawComponentSafe(context, font, none, leftColX, listStartY + 16, 0xFF778090, false);
        } else {
            for (int i = 0; i < topList.size(); i++) {
                Map.Entry<String, Integer> entry = topList.get(i);
                int rankColor = (i == 0) ? 0xFFFFD700 : (i == 1 ? 0xFFE0E6ED : (i == 2 ? 0xFFDF8F49 : 0xFFAAB4C2));
                String countBadge = " (" + entry.getValue() + ")";
                String prefix = "#" + (i + 1) + " ";
                int maxArtistW = Math.max(30, colW - font.getWidth(prefix) - font.getWidth(countBadge) - 2);
                String cleanArtist = DrawHelper.truncateToPixelWidth(font, entry.getKey(), maxArtistW);
                int rowY = listStartY + 15 + (i * 18);
                DrawHelper.drawComponentSafe(context, font, prefix + cleanArtist + "\u00a77" + countBadge, leftColX, rowY, rankColor, i == 0);
            }
        }

        // Right Column: Recently Played
        String recentHeader = Text.translatable("ytmhud.stats_screen.recent_songs").getString();
        DrawHelper.drawComponentSafe(context, font, recentHeader, rightColX, listStartY, 0xFF55FFFF, true);

        List<String> recent = config.recentSongs;
        int maxRows = Math.max(1, (boxY2 - (listStartY + 16)) / 14);
        if (recent == null || recent.isEmpty()) {
            String none = Text.translatable("ytmhud.stats.none").getString();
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
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }
}
