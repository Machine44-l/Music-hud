package com.ytmhud.gui;

import com.ytmhud.api.YTMClient;
import com.ytmhud.render.DrawHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

public class YTMSearchScreen extends Screen {
    private static Method cachedWindowHandleMethod;
    private static boolean windowHandleResolved = false;
    private static MethodHandle superExtract1Arg = null;
    private static boolean superExtract1Resolved = false;

    private final YTMClient ytmClient;
    private EditBox searchField;
    private long openedAtMs;
    private boolean wasEnterPressed = true;

    public YTMSearchScreen(YTMClient ytmClient) {
        super(Component.translatable("ytmhud.search.title"));
        this.ytmClient = ytmClient;
    }

    @Override
    protected void init() {
        this.openedAtMs = System.currentTimeMillis();
        this.wasEnterPressed = isEnterKeyDown();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        searchField = new EditBox(Minecraft.getInstance().font, centerX - 136, centerY - 12, 272, 20, Component.translatable("ytmhud.search.hint"));
        searchField.setMaxLength(120);
        try {
            searchField.setHint(Component.translatable("ytmhud.search.hint"));
        } catch (Throwable ignored) {}
        searchField.setFocused(true);
        this.addRenderableWidget(searchField);
        this.setInitialFocus(searchField);

        // Tek buton: ne aciksa onda ara ("auto")
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.search.play"),
                btn -> performSearch()
        ).bounds(centerX - 136, centerY + 14, 133, 18).build());

        // Kapat
        this.addRenderableWidget(Button.builder(
                Component.translatable("ytmhud.search.close"),
                btn -> this.onClose()
        ).bounds(centerX + 3, centerY + 14, 133, 18).build());
    }

    private void performSearch() {
        String query = searchField != null ? searchField.getValue() : "";
        if (query != null && !query.trim().isEmpty()) {
            ytmClient.sendSearchAndPlay(query.trim(), "auto");
            this.onClose();
        }
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (handleEnterAndDrawCard(context)) return;
        super.render(context, mouseX, mouseY, delta);
        drawHeaderText(context);
    }

    public void extractRenderState(GuiGraphics context) {
        if (handleEnterAndDrawCard(context)) return;
        try {
            if (!superExtract1Resolved) {
                superExtract1Resolved = true;
                superExtract1Arg = MethodHandles.lookup().findSpecial(
                        Screen.class, "extractRenderState",
                        MethodType.methodType(void.class, GuiGraphics.class),
                        YTMSearchScreen.class
                );
            }
            if (superExtract1Arg != null) {
                superExtract1Arg.invoke(this, context);
            }
        } catch (Throwable ignored) {}
        drawHeaderText(context);
    }

    private boolean handleEnterAndDrawCard(GuiGraphics context) {
        boolean enterDown = isEnterKeyDown();
        if (enterDown && !wasEnterPressed && (System.currentTimeMillis() - openedAtMs) > 120L) {
            wasEnterPressed = true;
            performSearch();
            return true;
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
        return false;
    }

    private void drawHeaderText(GuiGraphics context) {
        int centerX = this.width / 2;
        int centerY = this.height / 2;
        Font font = Minecraft.getInstance().font;
        String titleStr = Component.translatable("ytmhud.search.title").getString();
        String subStr = Component.translatable("ytmhud.search.subtitle").getString();
        DrawHelper.drawComponentSafe(context, font, titleStr, centerX - (font.width(titleStr) / 2), centerY - 38, 0xFFFFFFFF, true);
        DrawHelper.drawComponentSafe(context, font, subStr, centerX - (font.width(subStr) / 2), centerY - 25, 0xFFA0AAB8, false);
    }

    private static boolean isEnterKeyDown() {
        // 1. Try Minecraft's cross-version InputConstants (works on both GLFW 26.2 and SDL3 26.3)
        try {
            Class<?> icClass = Class.forName("com.mojang.blaze3d.platform.InputConstants");
            int returnCode = icClass.getField("KEY_RETURN").getInt(null);
            Object window = Minecraft.getInstance().getWindow();
            for (Method m : icClass.getMethods()) {
                if (m.getName().equals("isKeyDown")) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 1 && p[0] == int.class) {
                        return (boolean) m.invoke(null, returnCode);
                    } else if (p.length == 2 && p[0].isInstance(window) && p[1] == int.class) {
                        return (boolean) m.invoke(null, window, returnCode);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. Legacy GLFW fallback
        try {
            Object window = Minecraft.getInstance().getWindow();
            if (!windowHandleResolved) {
                for (Method m : window.getClass().getMethods()) {
                    if ((m.getName().equals("handle") || m.getName().equals("getWindow"))
                            && m.getParameterCount() == 0 && m.getReturnType() == long.class) {
                        cachedWindowHandleMethod = m;
                        break;
                    }
                }
                windowHandleResolved = true;
            }
            if (cachedWindowHandleMethod != null) {
                long handle = (long) cachedWindowHandleMethod.invoke(window);
                if (handle != 0L) {
                    return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_ENTER) == GLFW.GLFW_PRESS
                            || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_KP_ENTER) == GLFW.GLFW_PRESS;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            try {
                for (Method m : mc.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class) {
                        if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                            m.invoke(mc, new Object[]{null});
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
