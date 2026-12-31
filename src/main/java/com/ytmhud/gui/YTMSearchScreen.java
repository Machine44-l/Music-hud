package com.ytmhud.gui;

import com.ytmhud.api.YTMClient;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public class YTMSearchScreen extends Screen {
    private final YTMClient ytmClient;
    private EditBox searchField;

    public YTMSearchScreen(YTMClient ytmClient) {
        super(Component.literal("Music HUD Sarki Ara"));
        this.ytmClient = ytmClient;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        searchField = new EditBox(Minecraft.getInstance().font, centerX - 140, centerY - 15, 280, 24, Component.literal("Sarki veya Sanatci Ara..."));
        searchField.setMaxLength(100);
        searchField.setFocused(true);
        this.addRenderableWidget(searchField);
        this.setInitialFocus(searchField);

        // Ara & Cal Butonu
        this.addRenderableWidget(Button.builder(
                Component.literal("\u00a7a\u25B6 Sarkiyi Baslat"),
                btn -> performSearch()
        ).bounds(centerX - 140, centerY + 18, 135, 20).build());

        // Iptal Butonu
        this.addRenderableWidget(Button.builder(
                Component.literal("Kapat"),
                btn -> this.onClose()
        ).bounds(centerX + 5, centerY + 18, 135, 20).build());
    }

    private void performSearch() {
        String query = searchField != null ? searchField.getValue() : "";
        if (query != null && !query.trim().isEmpty()) {
            ytmClient.sendSearchAndPlay(query.trim());
            this.onClose();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) { // Enter or Numpad Enter
            performSearch();
            return true;
        }
        if (keyCode == 256) { // ESC
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        // Dark translucent overlay without calling version-incompatible renderBackground
        DrawHelper.fillSafe(context, 0, 0, this.width, this.height, 0xAA000000);
        
        super.render(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, "\u00a7c\u266B \u00a7fMusic HUD Sarki Ara & Cal", centerX - 120, centerY - 42, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, Minecraft.getInstance().font, "\u00a77Aramak istediginiz sarki veya sanatciyi yazip Enter'a basin", centerX - 140, centerY - 28, 0xFFA0AAB8, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
