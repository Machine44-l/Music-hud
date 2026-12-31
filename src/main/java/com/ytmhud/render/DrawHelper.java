package com.ytmhud.render;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import java.lang.reflect.Method;

public class DrawHelper {

    public static void fillSafe(GuiGraphics context, int x1, int y1, int x2, int y2, int color) {
        try { context.fill(x1, y1, x2, y2, color); } catch (Throwable e) {
            System.err.println("[Music HUD] fill error: " + e.getMessage());
        }
    }

    public static boolean drawTextureSafe(GuiGraphics context, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight) {
        int x1 = x;
        int y1 = y;
        int x2 = x + width;
        int y2 = y + height;
        float u1 = u / (float)textureWidth;
        float u2 = (u + (float)width) / (float)textureWidth;
        float v1 = v / (float)textureHeight;
        float v2 = (v + (float)height) / (float)textureHeight;

        // Try blit(Identifier, int, int, int, int, float, float, float, float)
        for (Method m : context.getClass().getMethods()) {
            if (m.getName().equals("blit")) {
                Class<?>[] p = m.getParameterTypes();
                // blit(Identifier, int x1, int y1, int x2, int y2, float u1, float u2, float v1, float v2)
                if (p.length == 9 && p[1] == int.class && p[5] == float.class) {
                    try {
                        m.invoke(context, texture, x1, y1, x2, y2, u1, u2, v1, v2);
                        return true;
                    } catch (Throwable e) {
                        System.err.println("[Music HUD] blit(9) error: " + e.getMessage());
                    }
                }
            }
        }

        // Try blit with 10 params
        for (Method m : context.getClass().getMethods()) {
            if (m.getName().equals("blit")) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 10) {
                    try {
                        m.invoke(context, texture, x, y, 0, u, v, width, height, textureWidth, textureHeight);
                        return true;
                    } catch (Throwable e) {
                        System.err.println("[Music HUD] blit(10) error: " + e.getMessage());
                    }
                }
            }
        }

        return false;
    }
    
    public static void drawComponentSafe(GuiGraphics context, net.minecraft.client.gui.Font renderer, String text, int x, int y, int color, boolean shadow) {
        try {
            // 26.2 uses method name "text" instead of "drawString"
            for (Method m : context.getClass().getMethods()) {
                if (m.getName().equals("text") || m.getName().equals("drawString")) {
                    Class<?>[] p = m.getParameterTypes();
                    // Looking for: text(Font, String, int, int, int, boolean) - 6 params
                    if (p.length == 6 && p[0] == net.minecraft.client.gui.Font.class && p[1] == String.class
                            && p[2] == int.class && p[3] == int.class && p[4] == int.class && p[5] == boolean.class) {
                        m.invoke(context, renderer, text, x, y, color, shadow);
                        return;
                    }
                }
            }

            // Try 5-param version: text(Font, String, int, int, int)
            for (Method m : context.getClass().getMethods()) {
                if (m.getName().equals("text") || m.getName().equals("drawString")) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 5 && p[0] == net.minecraft.client.gui.Font.class && p[1] == String.class) {
                        m.invoke(context, renderer, text, x, y, color);
                        return;
                    }
                }
            }

            System.err.println("[Music HUD] No text/drawString method found! Available methods on " + context.getClass().getName() + ":");
            for (Method m : context.getClass().getMethods()) {
                if (m.getName().contains("text") || m.getName().contains("draw") || m.getName().contains("String")) {
                    System.err.println("[Music HUD]   " + m.getName() + " params=" + java.util.Arrays.toString(m.getParameterTypes()));
                }
            }
        } catch (Throwable e) {
            System.err.println("[Music HUD] drawComponentSafe error: " + e.getMessage());
        }
    }
}
