package com.ytmhud.input;

import com.ytmhud.api.YTMClient;
import com.ytmhud.config.ModConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class KeybindHandler {
    private static KeyMapping playPauseKey;
    private static KeyMapping nextTrackKey;
    private static KeyMapping prevTrackKey;
    private static KeyMapping toggleHudKey;

    public static void register(YTMClient client) {
        try {
            Object category = createCategory();

            playPauseKey = createKeyBinding("key.ytmusic_hud.play_pause", GLFW.GLFW_KEY_UNKNOWN, category);
            nextTrackKey = createKeyBinding("key.ytmusic_hud.next_track", GLFW.GLFW_KEY_UNKNOWN, category);
            prevTrackKey = createKeyBinding("key.ytmusic_hud.prev_track", GLFW.GLFW_KEY_UNKNOWN, category);
            toggleHudKey = createKeyBinding("key.ytmusic_hud.toggle_hud", GLFW.GLFW_KEY_UNKNOWN, category);

            if (playPauseKey != null) KeyBindingHelper.registerKeyBinding(playPauseKey);
            if (nextTrackKey != null) KeyBindingHelper.registerKeyBinding(nextTrackKey);
            if (prevTrackKey != null) KeyBindingHelper.registerKeyBinding(prevTrackKey);
            if (toggleHudKey != null) KeyBindingHelper.registerKeyBinding(toggleHudKey);

            System.out.println("[Music HUD] 4 Keybindings registered successfully");

            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (mc.player == null) return;

                if (playPauseKey != null && wasKeyPressed(playPauseKey)) {
                    client.sendCommand("playPause");
                }
                if (nextTrackKey != null && wasKeyPressed(nextTrackKey)) {
                    client.sendCommand("next");
                }
                if (prevTrackKey != null && wasKeyPressed(prevTrackKey)) {
                    client.sendCommand("previous");
                }
                if (toggleHudKey != null && wasKeyPressed(toggleHudKey)) {
                    ModConfig config = ModConfig.get();
                    config.enabled = !config.enabled;
                    config.save();
                }
            });
        } catch (Throwable t) {
            System.err.println("[Music HUD] Keybind registration error: " + t);
            t.printStackTrace();
        }
    }

    private static Object createCategory() {
        try {
            for (Class<?> inner : KeyMapping.class.getDeclaredClasses()) {
                for (Method m : inner.getMethods()) {
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 1 && m.getParameterTypes()[0] == ResourceLocation.class) {
                        ResourceLocation id = ResourceLocation.parse("ytmusic_hud:keybinds");
                        return m.invoke(null, id);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "Music HUD";
    }

    private static KeyMapping createKeyBinding(String translationKey, int code, Object categoryObj) {
        for (Constructor<?> c : KeyMapping.class.getConstructors()) {
            Class<?>[] params = c.getParameterTypes();
            try {
                // (String, InputUtil.Type, int, Category)
                if (params.length == 4 && params[0] == String.class && params[2] == int.class) {
                    Object inputType = params[1].getEnumConstants() != null && params[1].getEnumConstants().length > 0
                            ? params[1].getEnumConstants()[0]
                            : null;
                    if (inputType != null && params[3].isInstance(categoryObj)) {
                        return (KeyMapping) c.newInstance(translationKey, inputType, code, categoryObj);
                    }
                }
                // (String, int, String) or (String, int, Category)
                if (params.length == 3 && params[0] == String.class && params[1] == int.class) {
                    if (params[2].isInstance(categoryObj)) {
                        return (KeyMapping) c.newInstance(translationKey, code, categoryObj);
                    } else if (params[2] == String.class) {
                        return (KeyMapping) c.newInstance(translationKey, code, "Music HUD");
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean wasKeyPressed(KeyMapping key) {
        try {
            if (key.isUnbound()) return false;
            return key.consumeClick();
        } catch (Throwable t) {
            try {
                for (Method m : key.getClass().getMethods()) {
                    if (m.getName().equals("consumeClick") || m.getName().equals("method_1434")) {
                        return (boolean) m.invoke(key);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
