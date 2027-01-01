package com.ytmhud.input;

import com.ytmhud.YTMHudClient;
import com.ytmhud.api.YTMClient;
import com.ytmhud.config.ModConfig;
import com.ytmhud.gui.YTMSearchScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class KeybindHandler {
    private static KeyBinding playPauseKey;
    private static KeyBinding nextTrackKey;
    private static KeyBinding prevTrackKey;
    private static KeyBinding toggleHudKey;
    private static KeyBinding volumeUpKey;
    private static KeyBinding volumeDownKey;
    private static KeyBinding volumeMuteKey;
    private static KeyBinding searchSongKey;

    public static void register(YTMClient client) {
        try {
            Object category = createCategory();

            playPauseKey = createKeyBinding("key.ytmusic_hud.play_pause", GLFW.GLFW_KEY_UNKNOWN, category);
            nextTrackKey = createKeyBinding("key.ytmusic_hud.next_track", GLFW.GLFW_KEY_UNKNOWN, category);
            prevTrackKey = createKeyBinding("key.ytmusic_hud.prev_track", GLFW.GLFW_KEY_UNKNOWN, category);
            toggleHudKey = createKeyBinding("key.ytmusic_hud.toggle_hud", GLFW.GLFW_KEY_UNKNOWN, category);
            volumeUpKey = createKeyBinding("key.ytmusic_hud.volume_up", GLFW.GLFW_KEY_UNKNOWN, category);
            volumeDownKey = createKeyBinding("key.ytmusic_hud.volume_down", GLFW.GLFW_KEY_UNKNOWN, category);
            volumeMuteKey = createKeyBinding("key.ytmusic_hud.volume_mute", GLFW.GLFW_KEY_UNKNOWN, category);
            searchSongKey = createKeyBinding("key.ytmusic_hud.search_song", GLFW.GLFW_KEY_UNKNOWN, category);

            int count = 0;
            if (playPauseKey != null) { KeyBindingHelper.registerKeyBinding(playPauseKey); count++; }
            if (nextTrackKey != null) { KeyBindingHelper.registerKeyBinding(nextTrackKey); count++; }
            if (prevTrackKey != null) { KeyBindingHelper.registerKeyBinding(prevTrackKey); count++; }
            if (toggleHudKey != null) { KeyBindingHelper.registerKeyBinding(toggleHudKey); count++; }
            if (volumeUpKey != null) { KeyBindingHelper.registerKeyBinding(volumeUpKey); count++; }
            if (volumeDownKey != null) { KeyBindingHelper.registerKeyBinding(volumeDownKey); count++; }
            if (volumeMuteKey != null) { KeyBindingHelper.registerKeyBinding(volumeMuteKey); count++; }
            if (searchSongKey != null) { KeyBindingHelper.registerKeyBinding(searchSongKey); count++; }

            System.out.println("[Music HUD] " + count + " Keybindings registered successfully");

            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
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
                    mc.setScreen(new YTMSearchScreen(client));
                }
            });
        } catch (Throwable t) {
            System.err.println("[Music HUD] Keybind registration error: " + t);
            t.printStackTrace();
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

    /**
     * 1.21.9 - 1.21.11 replaced String category with KeyBinding$Category.create(Identifier);
     * 1.21.0 - 1.21.8 uses String translation key "key.category.ytmusic_hud.keybinds".
     */
    private static Object createCategory() {
        try {
            for (Class<?> inner : KeyBinding.class.getDeclaredClasses()) {
                for (Method m : inner.getMethods()) {
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == Identifier.class) {
                        Identifier id = Identifier.of("ytmusic_hud", "keybinds");
                        return m.invoke(null, id);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "key.category.ytmusic_hud.keybinds";
    }

    private static KeyBinding createKeyBinding(String translationKey, int code, Object categoryObj) {
        for (Constructor<?> c : KeyBinding.class.getConstructors()) {
            Class<?>[] params = c.getParameterTypes();
            try {
                if (params.length == 3 && params[0] == String.class && params[1] == int.class) {
                    if (params[2].isInstance(categoryObj)) {
                        return (KeyBinding) c.newInstance(translationKey, code, categoryObj);
                    } else if (params[2] == String.class) {
                        return (KeyBinding) c.newInstance(translationKey, code, "key.category.ytmusic_hud.keybinds");
                    }
                }
            } catch (Throwable ignored) {}
        }
        for (Constructor<?> c : KeyBinding.class.getConstructors()) {
            Class<?>[] params = c.getParameterTypes();
            try {
                if (params.length == 4 && params[0] == String.class && params[2] == int.class) {
                    Object inputType = params[1].getEnumConstants() != null && params[1].getEnumConstants().length > 0
                            ? params[1].getEnumConstants()[0]
                            : null;
                    if (inputType != null && params[3].isInstance(categoryObj)) {
                        return (KeyBinding) c.newInstance(translationKey, inputType, code, categoryObj);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean wasKeyPressed(KeyBinding key) {
        try {
            if (key.isUnbound()) return false;
            return key.wasPressed();
        } catch (Throwable t) {
            try {
                for (Method m : key.getClass().getMethods()) {
                    if (m.getName().equals("wasPressed") || m.getName().equals("method_1436") || m.getName().equals("method_1434")) {
                        return (boolean) m.invoke(key);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
