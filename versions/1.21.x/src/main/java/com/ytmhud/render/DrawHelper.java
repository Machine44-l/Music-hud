package com.ytmhud.render;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.function.Function;

/**
 * Multi-version 1.21.0 - 1.21.11 DrawHelper.
 * Uses adapted MethodHandles (zero varargs/boxing overhead) so binary changes across 1.21.2
 * (RenderLayer Function) and 1.21.6+ (method_70845, void drawText, Matrix3x2fStack) run at near-native speed.
 */
public class DrawHelper {
    private static MethodHandle cachedTextStringHandle;
    private static MethodHandle cachedTextComponentHandle;
    private static boolean textMethodsResolved = false;

    private static MethodHandle cachedTex9Handle;
    private static MethodHandle cachedTex10OldHandle;
    private static MethodHandle cachedTex10FuncHandle;
    private static Function<Identifier, ?> cachedGuiTexturedFunc;
    private static boolean texMethodsResolved = false;

    private static MethodHandle cachedMatricesHandle;
    private static MethodHandle cachedPushHandle;
    private static MethodHandle cachedPopHandle;
    private static MethodHandle cachedScale2Handle;
    private static MethodHandle cachedScale3Handle;
    private static boolean poseMethodsResolved = false;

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

    public static void fillSafe(DrawContext context, int x1, int y1, int x2, int y2, int color) {
        try {
            context.fill(x1, y1, x2, y2, color);
        } catch (Throwable ignored) {}
    }

    public static boolean enableScissorSafe(DrawContext context, int x1, int y1, int x2, int y2) {
        try {
            context.enableScissor(x1, y1, x2, y2);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void disableScissorSafe(DrawContext context) {
        try {
            context.disableScissor();
        } catch (Throwable ignored) {}
    }

    public static boolean pushScaleSafe(DrawContext context, float scale) {
        try {
            if (!poseMethodsResolved) {
                resolvePoseMethods(context);
            }
            if (cachedMatricesHandle == null || cachedPushHandle == null) {
                return false;
            }
            Object poseObj = cachedMatricesHandle.invokeExact(context);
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

    public static void popScaleSafe(DrawContext context) {
        try {
            if (cachedMatricesHandle != null && cachedPopHandle != null) {
                Object poseObj = cachedMatricesHandle.invokeExact(context);
                if (poseObj != null) {
                    cachedPopHandle.invokeExact(poseObj);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static synchronized void resolvePoseMethods(DrawContext context) {
        if (poseMethodsResolved) return;
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            Method matricesMethod = null;
            for (Method m : context.getClass().getMethods()) {
                String n = m.getName();
                if ((n.equals("method_51448") || n.equals("getMatrices") || n.equals("pose")) && m.getParameterCount() == 0) {
                    matricesMethod = m;
                    break;
                }
            }
            if (matricesMethod != null) {
                matricesMethod.setAccessible(true);
                cachedMatricesHandle = lookup.unreflect(matricesMethod).asType(MethodType.methodType(Object.class, DrawContext.class));
                Object poseObj = matricesMethod.invoke(context);
                if (poseObj != null) {
                    for (Method pm : poseObj.getClass().getMethods()) {
                        String n = pm.getName();
                        int pc = pm.getParameterCount();
                        if ((n.equals("pushMatrix") || n.equals("method_22903") || n.equals("push") || n.equals("pushPose")) && pc == 0 && cachedPushHandle == null) {
                            pm.setAccessible(true);
                            cachedPushHandle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class));
                        } else if ((n.equals("popMatrix") || n.equals("method_22909") || n.equals("pop") || n.equals("popPose")) && pc == 0 && cachedPopHandle == null) {
                            pm.setAccessible(true);
                            cachedPopHandle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class));
                        } else if (pc == 2
                                && pm.getParameterTypes()[0] == float.class
                                && pm.getParameterTypes()[1] == float.class
                                && n.equals("scale") && cachedScale2Handle == null) {
                            pm.setAccessible(true);
                            cachedScale2Handle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class, float.class, float.class));
                        } else if (pc == 3
                                && pm.getParameterTypes()[0] == float.class
                                && pm.getParameterTypes()[1] == float.class
                                && pm.getParameterTypes()[2] == float.class
                                && (n.equals("method_22905") || n.equals("scale")) && cachedScale3Handle == null) {
                            pm.setAccessible(true);
                            cachedScale3Handle = lookup.unreflect(pm).asType(MethodType.methodType(void.class, Object.class, float.class, float.class, float.class));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        poseMethodsResolved = true;
    }

    public static boolean drawTextureSafe(DrawContext context, Identifier texture, int x, int y, float u, float v,
                                          int width, int height, int textureWidth, int textureHeight) {
        if (!texMethodsResolved) {
            resolveTexMethods(context);
        }

        // 1. 1.21.6 - 1.21.11: method_70845(Identifier, int x1, int y1, int x2, int y2, float u1, float u2, float v1, float v2)
        if (cachedTex9Handle != null) {
            try {
                float u1 = u / (float) textureWidth;
                float u2 = (u + (float) width) / (float) textureWidth;
                float v1 = v / (float) textureHeight;
                float v2 = (v + (float) height) / (float) textureHeight;
                cachedTex9Handle.invokeExact(context, texture, x, y, x + width, y + height, u1, u2, v1, v2);
                return true;
            } catch (Throwable ignored) {}
        }

        // 2. 1.21.2 - 1.21.5: method_25290(Function<Identifier, RenderLayer>, Identifier, int x, int y, float u, float v, int w, int h, int tw, int th)
        if (cachedTex10FuncHandle != null && cachedGuiTexturedFunc != null) {
            try {
                cachedTex10FuncHandle.invokeExact(context, cachedGuiTexturedFunc, texture, x, y, u, v, width, height, textureWidth, textureHeight);
                return true;
            } catch (Throwable ignored) {}
        }

        // 3. 1.21.0 - 1.21.1: method_25290(Identifier, int x, int y, int z, float u, float v, int w, int h, int tw, int th)
        if (cachedTex10OldHandle != null) {
            try {
                cachedTex10OldHandle.invokeExact(context, texture, x, y, 0, u, v, width, height, textureWidth, textureHeight);
                return true;
            } catch (Throwable ignored) {}
        }

        return false;
    }

    private static synchronized void resolveTexMethods(DrawContext context) {
        if (texMethodsResolved) return;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Method m : context.getClass().getMethods()) {
            String n = m.getName();
            Class<?>[] p = m.getParameterTypes();
            try {
                if (p.length == 9 && p[0] == Identifier.class && p[1] == int.class && p[2] == int.class
                        && p[3] == int.class && p[4] == int.class && p[5] == float.class) {
                    if (n.equals("method_70845") || cachedTex9Handle == null) {
                        m.setAccessible(true);
                        cachedTex9Handle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, DrawContext.class, Identifier.class,
                                int.class, int.class, int.class, int.class,
                                float.class, float.class, float.class, float.class));
                    }
                } else if (p.length == 10 && p[0] == Function.class && p[1] == Identifier.class
                        && p[2] == int.class && p[3] == int.class && p[4] == float.class) {
                    if (n.equals("method_25290") || n.equals("drawTexture") || cachedTex10FuncHandle == null) {
                        m.setAccessible(true);
                        cachedTex10FuncHandle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, DrawContext.class, Function.class, Identifier.class,
                                int.class, int.class, float.class, float.class,
                                int.class, int.class, int.class, int.class));
                    }
                } else if (p.length == 10 && p[0] == Identifier.class && p[1] == int.class
                        && p[2] == int.class && p[3] == int.class && p[4] == float.class) {
                    if (n.equals("method_25290") || n.equals("drawTexture") || cachedTex10OldHandle == null) {
                        m.setAccessible(true);
                        cachedTex10OldHandle = lookup.unreflect(m).asType(MethodType.methodType(
                                void.class, DrawContext.class, Identifier.class,
                                int.class, int.class, int.class, float.class, float.class,
                                int.class, int.class, int.class, int.class));
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (cachedTex10FuncHandle != null) {
            try {
                for (Method rm : RenderLayer.class.getMethods()) {
                    if (java.lang.reflect.Modifier.isStatic(rm.getModifiers())
                            && rm.getParameterCount() == 1
                            && rm.getParameterTypes()[0] == Identifier.class
                            && (rm.getName().equals("method_62277") || rm.getName().equals("getGuiTextured"))) {
                        final Method target = rm;
                        cachedGuiTexturedFunc = id -> {
                            try {
                                return target.invoke(null, id);
                            } catch (Throwable e) {
                                return null;
                            }
                        };
                        break;
                    }
                }
            } catch (Throwable ignored) {}
        }

        texMethodsResolved = true;
    }

    public static void drawComponentSafe(DrawContext context, TextRenderer renderer, String text, int x, int y, int color, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        try {
            if (!textMethodsResolved) {
                resolveTextMethods(context);
            }
            if (cachedTextStringHandle != null) {
                cachedTextStringHandle.invokeExact(context, renderer, text, x, y, color, shadow);
                return;
            }
            if (cachedTextComponentHandle != null) {
                cachedTextComponentHandle.invokeExact(context, renderer, (Text) Text.literal(text), x, y, color, shadow);
            }
        } catch (Throwable ignored) {}
    }

    private static synchronized void resolveTextMethods(DrawContext context) {
        if (textMethodsResolved) return;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Method m : context.getClass().getMethods()) {
            String n = m.getName();
            if (n.equals("drawText") || n.equals("method_51433") || n.equals("method_51439")
                    || n.equals("method_51435") || n.equals("method_25303") || n.equals("method_27535")) {
                Class<?>[] p = m.getParameterTypes();
                try {
                    if (p.length == 6 && p[0] == TextRenderer.class
                            && p[2] == int.class && p[3] == int.class && p[4] == int.class && p[5] == boolean.class) {
                        if (p[1] == String.class && cachedTextStringHandle == null) {
                            m.setAccessible(true);
                            cachedTextStringHandle = lookup.unreflect(m).asType(MethodType.methodType(
                                    void.class, DrawContext.class, TextRenderer.class, String.class,
                                    int.class, int.class, int.class, boolean.class));
                        } else if (p[1].isAssignableFrom(Text.class) && cachedTextComponentHandle == null) {
                            m.setAccessible(true);
                            cachedTextComponentHandle = lookup.unreflect(m).asType(MethodType.methodType(
                                    void.class, DrawContext.class, TextRenderer.class, Text.class,
                                    int.class, int.class, int.class, boolean.class));
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        textMethodsResolved = true;
    }

    private static int lookupOrCacheText(TextRenderer font, String text, int maxWidth) {
        for (int i = 0; i < TEXT_CACHE_SIZE; i++) {
            if (tcMaxW[i] == maxWidth && text.equals(tcText[i])) {
                return i;
            }
        }
        int slot = tcCursor;
        tcCursor = (tcCursor + 1) & (TEXT_CACHE_SIZE - 1);
        int fullW = font.getWidth(text);
        tcText[slot] = text;
        tcMaxW[slot] = maxWidth;
        tcFullW[slot] = fullW;
        if (fullW > maxWidth) {
            if (cachedSepWidth < 0) cachedSepWidth = font.getWidth(MARQUEE_SEP);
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

    public static void drawMarqueeOrTruncate(DrawContext context, TextRenderer font, String text, int x, int y, int maxWidth,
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

    public static String truncateToPixelWidth(TextRenderer font, String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (font.getWidth(text) <= maxWidth) return text;
        String ellipsis = "...";
        int target = Math.max(0, maxWidth - font.getWidth(ellipsis));
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (font.getWidth(text.substring(0, mid)) <= target) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo) + ellipsis;
    }
}
