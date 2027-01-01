package com.ytmhud.input;

import com.ytmhud.YTMHudClient;
import com.ytmhud.api.YTMClient;
import com.ytmhud.config.ModConfig;
import com.ytmhud.gui.YTMSearchScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class KeybindHandler {
    private static KeyMapping playPauseKey;
    private static KeyMapping nextTrackKey;
    private static KeyMapping prevTrackKey;
    private static KeyMapping toggleHudKey;
    private static KeyMapping volumeUpKey;
    private static KeyMapping volumeDownKey;
    private static KeyMapping volumeMuteKey;
    private static KeyMapping searchSongKey;
    private static boolean keysSanitized = false;

    public static void register(YTMClient client) {
        try {
            Object category = createCategory();
            int unknownKey = getUnknownKeyCode();

            playPauseKey = createKeyBinding("key.ytmusic_hud.play_pause", unknownKey, category);
            nextTrackKey = createKeyBinding("key.ytmusic_hud.next_track", unknownKey, category);
            prevTrackKey = createKeyBinding("key.ytmusic_hud.prev_track", unknownKey, category);
            toggleHudKey = createKeyBinding("key.ytmusic_hud.toggle_hud", unknownKey, category);
            volumeUpKey = createKeyBinding("key.ytmusic_hud.volume_up", unknownKey, category);
            volumeDownKey = createKeyBinding("key.ytmusic_hud.volume_down", unknownKey, category);
            volumeMuteKey = createKeyBinding("key.ytmusic_hud.volume_mute", unknownKey, category);
            searchSongKey = createKeyBinding("key.ytmusic_hud.search_song", unknownKey, category);

            int count = 0;
            if (registerKeySafe(playPauseKey)) count++;
            if (registerKeySafe(nextTrackKey)) count++;
            if (registerKeySafe(prevTrackKey)) count++;
            if (registerKeySafe(toggleHudKey)) count++;
            if (registerKeySafe(volumeUpKey)) count++;
            if (registerKeySafe(volumeDownKey)) count++;
            if (registerKeySafe(volumeMuteKey)) count++;
            if (registerKeySafe(searchSongKey)) count++;

            System.out.println("[Music HUD] " + count + " Keybindings registered successfully");

            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (!keysSanitized) {
                    keysSanitized = true;
                    sanitizeStaleSdlKeys(mc, unknownKey);
                }

                if (mc.player == null) return;

                if (playPauseKey != null && wasKeyPressed(playPauseKey)) {
                    client.sendCommand("playPause");
                    if (YTMHudClient.hudRenderer != null) YTMHudClient.hudRenderer.wakeHud();
                }
                if (nextTrackKey != null && wasKeyPressed(nextTrackKey)) {
                    client.sendCommand("next");
                    if (YTMHudClient.hudRenderer != null) YTMHudClient.hudRenderer.wakeHud();
                }
                if (prevTrackKey != null && wasKeyPressed(prevTrackKey)) {
                    client.sendCommand("previous");
                    if (YTMHudClient.hudRenderer != null) YTMHudClient.hudRenderer.wakeHud();
                }
                if (toggleHudKey != null && wasKeyPressed(toggleHudKey)) {
                    ModConfig config = ModConfig.get();
                    config.enabled = !config.enabled;
                    config.save();
                    if (config.enabled && YTMHudClient.hudRenderer != null) {
                        YTMHudClient.hudRenderer.wakeHud();
                    }
                }
                if (volumeUpKey != null && wasKeyPressed(volumeUpKey)) {
                    triggerVolumeCommand(client, "volumeUp");
                }
                if (volumeDownKey != null && wasKeyPressed(volumeDownKey)) {
                    triggerVolumeCommand(client, "volumeDown");
                }
                if (volumeMuteKey != null && wasKeyPressed(volumeMuteKey)) {
                    triggerVolumeCommand(client, "volumeMute");
                }
                if (searchSongKey != null && wasKeyPressed(searchSongKey)) {
                    openSearchScreenSafe(mc, client);
                }
            });
        } catch (Throwable t) {
            System.err.println("[Music HUD] Keybind registration error: " + t);
            t.printStackTrace();
        }
    }

    /**
     * Supports both Fabric API 26.2+ (KeyMappingHelper.registerKeyMapping)
     * and Fabric API 1.21.x (KeyBindingHelper.registerKeyBinding) without
     * direct compile-time class linkage that would throw NoClassDefFoundError.
     */
    private static boolean registerKeySafe(KeyMapping key) {
        if (key == null) return false;

        // 1. Fabric API 26.2+: net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
        try {
            Class<?> helper26 = Class.forName("net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper");
            for (Method m : helper26.getMethods()) {
                if ((m.getName().equals("registerKeyMapping") || m.getName().equals("registerKeyBinding"))
                        && m.getParameterCount() == 1) {
                    m.invoke(null, key);
                    return true;
                }
            }
        } catch (Throwable ignored) {}

        // 2. Older Fabric API: net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
        try {
            Class<?> helperOld = Class.forName("net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper");
            for (Method m : helperOld.getMethods()) {
                if ((m.getName().equals("registerKeyBinding") || m.getName().equals("registerKeyMapping"))
                        && m.getParameterCount() == 1) {
                    m.invoke(null, key);
                    return true;
                }
            }
        } catch (Throwable ignored) {}

        return false;
    }

    /**
     * If a player's options.txt carried over "key.keyboard.-1" from 26.2 (GLFW) into 26.3+ (SDL3,
     * where UNKNOWN is 0), reset any negative key codes to InputConstants.UNKNOWN on startup so
     * SDL_GetKeyboardState().get(-1) never throws IndexOutOfBoundsException.
     */
    private static void sanitizeStaleSdlKeys(net.minecraft.client.Minecraft mc, int unknownCode) {
        if (unknownCode < 0) return; // GLFW versions use -1 natively
        try {
            Class<?> icClass = Class.forName("com.mojang.blaze3d.platform.InputConstants");
            Object unknownKeyObj = icClass.getField("UNKNOWN").get(null);
            if (unknownKeyObj == null) return;

            java.lang.reflect.Field keyField = null;
            for (java.lang.reflect.Field f : KeyMapping.class.getDeclaredFields()) {
                if (f.getType().isInstance(unknownKeyObj)) {
                    f.setAccessible(true);
                    keyField = f;
                    break;
                }
            }
            if (keyField == null) return;

            Method getVal = unknownKeyObj.getClass().getMethod("getValue");
            Method setKeyMethod = KeyMapping.class.getMethod("setKey", unknownKeyObj.getClass());

            KeyMapping[] all = {
                    playPauseKey, nextTrackKey, prevTrackKey, toggleHudKey,
                    volumeUpKey, volumeDownKey, volumeMuteKey, searchSongKey
            };
            boolean changed = false;
            for (KeyMapping km : all) {
                if (km == null) continue;
                Object bound = keyField.get(km);
                if (bound != null && ((int) getVal.invoke(bound)) < 0) {
                    setKeyMethod.invoke(km, unknownKeyObj);
                    changed = true;
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                if (mc != null && mc.options != null) {
                    mc.options.save();
                }
                System.out.println("[Music HUD] Migrated legacy -1 keybinds in options.txt to SDL UNKNOWN");
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Minecraft 26.2 uses GLFW (-1 = UNKNOWN), while 26.3+ switched to SDL3 (0 = UNKNOWN).
     * Reading InputConstants.UNKNOWN.getValue() dynamically prevents IndexOutOfBoundsException in SDL.
     */
    private static int getUnknownKeyCode() {
        try {
            Class<?> icClass = Class.forName("com.mojang.blaze3d.platform.InputConstants");
            Object unknownKey = icClass.getField("UNKNOWN").get(null);
            if (unknownKey != null) {
                Method getVal = unknownKey.getClass().getMethod("getValue");
                return (int) getVal.invoke(unknownKey);
            }
        } catch (Throwable ignored) {}
        return GLFW.GLFW_KEY_UNKNOWN;
    }

    private static void openSearchScreenSafe(net.minecraft.client.Minecraft mc, YTMClient client) {
        try {
            YTMSearchScreen searchScreen = new YTMSearchScreen(client);
            for (Method m : mc.getClass().getMethods()) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class) {
                    if (m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) {
                        m.invoke(mc, searchScreen);
                        break;
                    }
                }
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    private static void triggerVolumeCommand(YTMClient client, String cmd) {
        if (YTMHudClient.hudRenderer != null) {
            YTMHudClient.hudRenderer.onVolumeKeyTriggered(cmd);
        }
        client.sendVolumeCommand(cmd, (vol, muted) -> {
            if (YTMHudClient.hudRenderer != null) {
                YTMHudClient.hudRenderer.showVolumeToast(vol, muted);
            }
        });
    }

    private static Object createCategory() {
        try {
            for (Class<?> inner : KeyMapping.class.getDeclaredClasses()) {
                for (Method m : inner.getMethods()) {
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers())
                            && m.getName().equals("register")
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == ResourceLocation.class) {
                        ResourceLocation id = ResourceLocation.parse("ytmusic_hud:keybinds");
                        return m.invoke(null, id);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "key.category.ytmusic_hud.keybinds";
    }

    private static KeyMapping createKeyBinding(String translationKey, int code, Object categoryObj) {
        for (Constructor<?> c : KeyMapping.class.getConstructors()) {
            Class<?>[] params = c.getParameterTypes();
            try {
                // Prefer (String, int, Category) / (String, int, String) – always defaults to KEYSYM
                if (params.length == 3 && params[0] == String.class && params[1] == int.class) {
                    if (params[2].isInstance(categoryObj)) {
                        return (KeyMapping) c.newInstance(translationKey, code, categoryObj);
                    } else if (params[2] == String.class) {
                        return (KeyMapping) c.newInstance(translationKey, code, "key.category.ytmusic_hud.keybinds");
                    }
                }
            } catch (Throwable ignored) {}
        }
        for (Constructor<?> c : KeyMapping.class.getConstructors()) {
            Class<?>[] params = c.getParameterTypes();
            try {
                // Fallback: (String, InputConstants.Type, int, Category)
                if (params.length == 4 && params[0] == String.class && params[2] == int.class) {
                    Object inputType = params[1].getEnumConstants() != null && params[1].getEnumConstants().length > 0
                            ? params[1].getEnumConstants()[0]
                            : null;
                    if (inputType != null && params[3].isInstance(categoryObj)) {
                        return (KeyMapping) c.newInstance(translationKey, inputType, code, categoryObj);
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
