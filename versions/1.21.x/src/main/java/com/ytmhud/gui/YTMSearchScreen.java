package com.ytmhud.gui;

import com.ytmhud.api.YTMClient;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class YTMSearchScreen extends Screen {
    private final YTMClient ytmClient;
    private TextFieldWidget searchField;
    private long openedAtMs;
    private boolean wasEnterPressed = true;

    public YTMSearchScreen(YTMClient ytmClient) {
        super(Text.translatable("ytmhud.search.title"));
        this.ytmClient = ytmClient;
    }

    @Override
    protected void init() {
        this.openedAtMs = System.currentTimeMillis();
        this.wasEnterPressed = isEnterKeyDown();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        searchField = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, centerX - 136, centerY - 12, 272, 20, Text.translatable("ytmhud.search.hint"));
        searchField.setMaxLength(120);
        try {
            searchField.setPlaceholder(Text.translatable("ytmhud.search.hint"));
        } catch (Throwable ignored) {}
        searchField.setFocused(true);
        this.addDrawableChild(searchField);
        this.setInitialFocus(searchField);

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.search.play"),
                btn -> performSearch()
        ).dimensions(centerX - 136, centerY + 14, 133, 18).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("ytmhud.search.close"),
                btn -> this.close()
        ).dimensions(centerX + 3, centerY + 14, 133, 18).build());
    }

    private void performSearch() {
        String query = searchField != null ? searchField.getText() : "";
        if (query != null && !query.trim().isEmpty()) {
            ytmClient.sendSearchAndPlay(query.trim(), "auto");
            this.close();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Avoid overriding keyPressed(int,int,int), which changed to KeyInput in 1.21.9 - 1.21.11
        boolean enterDown = isEnterKeyDown();
        if (enterDown && !wasEnterPressed && (System.currentTimeMillis() - openedAtMs) > 120L) {
            wasEnterPressed = true;
            performSearch();
            return;
        }
        wasEnterPressed = enterDown;

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int cardX1 = centerX - 150;
        int cardY1 = centerY - 48;
        int cardX2 = centerX + 150;
        int cardY2 = centerY + 42;

        DrawHelper.fillSafe(context, cardX1 - 2, cardY1 - 2, cardX2 + 2, cardY2 + 2, 0x44000000);
        DrawHelper.fillSafe(context, cardX1, cardY1, cardX2, cardY2, 0xF210131A);
        DrawHelper.fillSafe(context, cardX1, cardY1, cardX2, cardY1 + 2, 0xFF1DB954);
        DrawHelper.fillSafe(context, cardX1, cardY2 - 1, cardX2, cardY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, cardX1, cardY1, cardX1 + 1, cardY2, 0x44FFFFFF);
        DrawHelper.fillSafe(context, cardX2 - 1, cardY1, cardX2, cardY2, 0x44FFFFFF);

        super.render(context, mouseX, mouseY, delta);

        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        String titleStr = Text.translatable("ytmhud.search.title").getString();
        String subStr = Text.translatable("ytmhud.search.subtitle").getString();
        DrawHelper.drawComponentSafe(context, font, titleStr, centerX - (font.getWidth(titleStr) / 2), centerY - 38, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, font, subStr, centerX - (font.getWidth(subStr) / 2), centerY - 25, 0xFFA0AAB8, false);
    }

    private static boolean isEnterKeyDown() {
        try {
            long handle = MinecraftClient.getInstance().getWindow().getHandle();
            if (handle != 0L) {
                return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_ENTER) == GLFW.GLFW_PRESS
                        || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_KP_ENTER) == GLFW.GLFW_PRESS;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(null);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
