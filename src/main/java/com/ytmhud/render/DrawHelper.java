package com.ytmhud.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

public class DrawHelper {
    private static MethodHandle cachedText6Handle;
    private static MethodHandle cachedText5Handle;
    private static boolean textMethodsResolved = false;

    private static MethodHandle cachedBlit9Handle;
    private static MethodHandle cachedBlit10Handle;
    private static boolean blitMethodsResolved = false;

    private static MethodHandle cachedPoseHandle;
    private static MethodHandle cachedPushHandle;
    private static MethodHandle cachedPopHandle;
    private static MethodHandle cachedScale2Handle;
    private static MethodHandle cachedScale3Handle;
    private static boolean poseMethodsResolved = false;

    // Flat 16-slot render-thread cache for text width, truncation, and marquee strings (zero boxing/GC)
    private static final String MARQUEE_SEP = "   \u2022   ";
    private static final int TEXT_CACHE_SIZE = 16;
    private static final String[] tcText = new String[TEXT_CACHE_SIZE];
    private static final int[] tcMaxW = new int[TEXT_CACHE_SIZE];
    private static final int[] tcFullW = new int[TEXT_CACHE_SIZE];
    private static final int[] tcCyclePx = new int[TEXT_CACHE_SIZE];
    private static final String[] tcTrunc = new String[TEXT_CACHE_SIZE];
    private static final String[] tcMarquee = new String[TEXT_CACHE_SIZE];
    private static int tcCursor = 0;
    private static int cachedSepWidth = -1;

    public static void fillSafe(GuiGraphics context, int x1, int y1, int x2, int y2, int color) {
        try {
            context.fill(x1, y1, x2, y2, color);
        } catch (Throwable ignored) {}
    }

    public static boolean enableScissorSafe(GuiGraphics context, int x1, int y1, int x2, int y2) {
        try {
            context.enableScissor(x1, y1, x2, y2);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void disableScissorSafe(GuiGraphics context) {
        try {
            context.disableScissor();
        } catch (Throwable ignored) {}
    }

    public static boolean pushScaleSafe(GuiGraphics context, float scale) {
        try {
            if (!poseMethodsResolved) {
                resolvePoseMethods(context);
            }
            if (cachedPoseHandle == null || cachedPushHandle == null) {
                return false;
            }
            Object poseObj = cachedPoseHandle.invokeExact(context);
            if (poseObj == null) {
                return false;
            }
            cachedPushHandle.invokeExact(poseObj);
            if (cachedScale2Handle != null) {
                cachedScale2Handle.invokeExact(poseObj, scale, scale);
                return true;
            } else if (cachedScale3Handle != null) {
                cachedScale3Handle.invokeExact(poseObj, scale, scale, 1.0f);
                return true;
            } else {
                if (cachedPopHandle != null) cachedPopHandle.invokeExact(poseObj);
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void popScaleSafe(GuiGraphics context) {
        try {
            if (cachedPoseHandle != null && cachedPopHandle != null) {
                Object poseObj = cachedPoseHandle.invokeExact(context);
                if (poseObj != null) {
                    cachedPopHandle.invokeExact(poseObj);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static synchronized void resolvePoseMethods(GuiGraphics context) {
        if (poseMethodsResolved) return;
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            Method poseMethod = null;
            for (Method m : context.getClass().getMethods()) {
                if ((m.getName().equals("pose") || m.getName().equals("getMatrices")) && m.getParameterCount() == 0) {
                    poseMethod = m;
                    break;
                }
            }
            if (poseMethod != null) {
                poseMethod.setAccessible(true);
                cachedPoseHandle = lookup.unreflect(poseMethod).asType(MethodType.methodType(Object.class, GuiGraphics.class));
                Object poseObj = poseMethod.invoke(context);
                if (poseObj != null) {
                    for (Method pm : poseObj.getClass().getMethods()) {
                        String n = pm.getName();
                        int pc = pm.getParameterCount();
                        if ((n.equals("pushMatrix") || n.equals("pushPose") || n.equals("push")) && pc == 0 && cachedPushHandle == null) {
                            pm.setAccessible(true);
                            cachedPushHandle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class));
                        } else if ((n.equals("popMatrix") || n.equals("popPose") || n.equals("pop")) && pc == 0 && cachedPopHandle == null) {
                            pm.setAccessible(true);
                            cachedPopHandle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class));
                        } else if (n.equals("scale") && pc == 2
                                && pm.getParameterTypes()[0] == float.class
                                && pm.getParameterTypes()[1] == float.class
                                && cachedScale2Handle == null) {
                            pm.setAccessible(true);
                            cachedScale2Handle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class, float.class, float.class));
                        } else if (n.equals("scale") && pc == 3
                                && pm.getParameterTypes()[0] == float.class
                                && pm.getParameterTypes()[1] == float.class
                                && pm.getParameterTypes()[2] == float.class
                                && cachedScale3Handle == null) {
                            pm.setAccessible(true);
                            cachedScale3Handle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class, float.class, float.class, float.class));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        poseMethodsResolved = true;
    }

    public static boolean drawTextureSafe(GuiGraphics context, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight) {
        if (!blitMethodsResolved) {
            resolveBlitMethods(context);
        }

        if (cachedBlit9Handle != null) {
            try {
                float u1 = u / (float) textureWidth;
                float u2 = (u + (float) width) / (float) textureWidth;
                float v1 = v / (float) textureHeight;
                float v2 = (v + (float) height) / (float) textureHeight;
                cachedBlit9Handle.invokeExact(context, texture, x, y, x + width, y + height, u1, u2, v1, v2);
                return true;
            } catch (Throwable ignored) {}
        }

        if (cachedBlit10Handle != null) {
            try {
                cachedBlit10Handle.invokeExact(context, texture, x, y, 0, u, v, width, height, textureWidth, textureHeight);
                return true;
            } catch (Throwable ignored) {}
        }

        return false;
    }

    private static synchronized void resolveBlitMethods(GuiGraphics context) {
        if (blitMethodsResolved) return;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Method m : context.getClass().getMethods()) {
            if (m.getName().equals("blit")) {
                Class<?>[] p = m.getParameterTypes();
                try {
                    if (p.length == 9 && p[1] == int.class && p[5] == float.class && cachedBlit9Handle == null) {
                        m.setAccessible(true);
                        cachedBlit9Handle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, GuiGraphics.class, ResourceLocation.class,
                                int.class, int.class, int.class, int.class,
                                float.class, float.class, float.class, float.class));
                    } else if (p.length == 10 && p[1] == int.class && p[4] == float.class && cachedBlit10Handle == null) {
                        m.setAccessible(true);
                        cachedBlit10Handle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, GuiGraphics.class, ResourceLocation.class,
                                int.class, int.class, int.class, float.class, float.class,
                                int.class, int.class, int.class, int.class));
                    }
                } catch (Throwable ignored) {}
            }
        }
        blitMethodsResolved = true;
    }

    public static void drawComponentSafe(GuiGraphics context, Font renderer, String text, int x, int y, int color, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        try {
            if (!textMethodsResolved) {
                resolveTextMethods(context);
            }
            if (cachedText6Handle != null) {
                cachedText6Handle.invokeExact(context, renderer, text, x, y, color, shadow);
                return;
            }
            if (cachedText5Handle != null) {
                cachedText5Handle.invokeExact(context, renderer, text, x, y, color);
            }
        } catch (Throwable ignored) {}
    }

    private static synchronized void resolveTextMethods(GuiGraphics context) {
        if (textMethodsResolved) return;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Method m : context.getClass().getMethods()) {
            if (m.getName().equals("text") || m.getName().equals("drawString")) {
                Class<?>[] p = m.getParameterTypes();
                try {
                    if (p.length == 6 && p[0] == Font.class && p[1] == String.class
                            && p[2] == int.class && p[3] == int.class && p[4] == int.class && p[5] == boolean.class
                            && cachedText6Handle == null) {
                        m.setAccessible(true);
                        cachedText6Handle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, GuiGraphics.class, Font.class, String.class,
                                int.class, int.class, int.class, boolean.class));
                    } else if (p.length == 5 && p[0] == Font.class && p[1] == String.class
                            && p[2] == int.class && p[3] == int.class && p[4] == int.class
                            && cachedText5Handle == null) {
                        m.setAccessible(true);
                        cachedText5Handle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, GuiGraphics.class, Font.class, String.class,
                                int.class, int.class, int.class));
                    }
                } catch (Throwable ignored) {}
            }
        }
        textMethodsResolved = true;
    }

    private static int lookupOrCacheText(Font font, String text, int maxWidth) {
        for (int i = 0; i < TEXT_CACHE_SIZE; i++) {
            if (tcMaxW[i] == maxWidth && text.equals(tcText[i])) {
                return i;
            }
        }
        int slot = tcCursor;
        tcCursor = (tcCursor + 1) & (TEXT_CACHE_SIZE - 1);
        int fullW = font.width(text);
        tcText[slot] = text;
        tcMaxW[slot] = maxWidth;
        tcFullW[slot] = fullW;
        if (fullW > maxWidth) {
            if (cachedSepWidth < 0) cachedSepWidth = font.width(MARQUEE_SEP);
            tcTrunc[slot] = truncateToPixelWidth(font, text, maxWidth);
            tcMarquee[slot] = text + MARQUEE_SEP + text;
            tcCyclePx[slot] = fullW + cachedSepWidth;
        } else {
            tcTrunc[slot] = text;
            tcMarquee[slot] = text;
            tcCyclePx[slot] = 0;
        }
        return slot;
    }

    public static void drawMarqueeOrTruncate(GuiGraphics context, Font font, String text, int x, int y, int maxWidth,
                                             int color, boolean shadow, boolean marqueeEnabled, long baseTimeMs) {
        if (text == null || text.isEmpty() || maxWidth <= 8) return;

        int slot = lookupOrCacheText(font, text, maxWidth);
        if (tcFullW[slot] <= maxWidth) {
            drawComponentSafe(context, font, text, x, y, color, shadow);
            return;
        }

        if (!marqueeEnabled) {
            drawComponentSafe(context, font, tcTrunc[slot], x, y, color, shadow);
            return;
        }

        int cyclePx = tcCyclePx[slot];
        long pauseMs = 1500L;
        long scrollDurationMs = Math.max(1L, (cyclePx * 1000L) / 28L);
        long totalCycleMs = pauseMs + scrollDurationMs;
        long elapsedInCycle = Math.floorMod(System.currentTimeMillis() - baseTimeMs, totalCycleMs);
        int scrollPx = (elapsedInCycle < pauseMs) ? 0 : (int) (((elapsedInCycle - pauseMs) * 28L) / 1000L);

        if (enableScissorSafe(context, x, y - 1, x + maxWidth, y + 10)) {
            try {
                drawComponentSafe(context, font, tcMarquee[slot], x - scrollPx, y, color, shadow);
            } finally {
                disableScissorSafe(context);
            }
        } else {
            drawComponentSafe(context, font, tcTrunc[slot], x, y, color, shadow);
        }
    }

    public static String truncateToPixelWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (font.width(text) <= maxWidth) return text;
        String ellipsis = "...";
        int target = Math.max(0, maxWidth - font.width(ellipsis));
        // Binary search length: O(log N) instead of O(N) substring loop
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (font.width(text.substring(0, mid)) <= target) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo) + ellipsis;
    }
}
