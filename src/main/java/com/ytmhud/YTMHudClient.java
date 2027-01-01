package com.ytmhud;

import com.ytmhud.api.YTMClient;
import com.ytmhud.config.ModConfig;
import com.ytmhud.config.YTMConfigScreen;
import com.ytmhud.input.KeybindHandler;
import com.ytmhud.render.YTMHudRenderer;
import com.ytmhud.texture.CoverArtManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

public class YTMHudClient implements ClientModInitializer {
    public static final String MOD_ID = "ytmusic-hud";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private YTMClient ytmClient;
    private CoverArtManager coverArtManager;
    public static YTMHudRenderer hudRenderer;
    private int pollTickCounter = 0;
    private int bridgeWatchdogCounter = 0;
    private int muteCheckCounter = 0;
    private boolean wasGameMusicMuted = false;
    private static volatile Process bridgeProcess = null;

    @Override
    public void onInitializeClient() {
        LOGGER.info("[Music HUD] Mod starting...");

        ModConfig.load();

        this.ytmClient = new YTMClient();
        this.coverArtManager = new CoverArtManager();
        hudRenderer = new YTMHudRenderer(coverArtManager);

        try {
            KeybindHandler.register(ytmClient);
        } catch (Throwable e) {
            System.err.println("[Music HUD] Keybind registration error: " + e);
            e.printStackTrace();
        }

        // Register HUD element via reflection so we don't need compile-time dependency
        registerHudElement(hudRenderer);

        Thread bridgeThread = new Thread(this::startWindowsBridgeIfNeeded, "YTMHud-Bridge-Launcher");
        bridgeThread.setDaemon(true);
        bridgeThread.start();

        Thread beatThread = new Thread(() -> {
            while (true) {
                try {
                    ModConfig.get().flushIfDirty();
                    if (hudRenderer != null && hudRenderer.needsBeatPolling()) {
                        ytmClient.fetchBeatSnapshot(hudRenderer::updateBeat);
                        Thread.sleep(45);
                    } else {
                        Thread.sleep(250);
                    }
                } catch (InterruptedException e) {
                    break;
                } catch (Throwable ignored) {
                    try { Thread.sleep(250); } catch (InterruptedException e) { break; }
                }
            }
        }, "YTMHud-Beat-Poller");
        beatThread.setDaemon(true);
        beatThread.start();

        // OptionsScreen icine ozel Ayarlar Butonu ekleme
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof OptionsScreen) {
                int btnX = scaledWidth / 2 + 160;
                int btnY = scaledHeight / 6 + 48 - 6;

                Button musicSettingsBtn = Button.builder(
                        Component.literal("\u00a7c\u266B"),
                        btn -> {
                            try {
                                for (Method m : net.minecraft.client.Minecraft.class.getMethods()) {
                                    if ((m.getName().equals("setScreen") || m.getName().equals("setScreenAndShow") || m.getName().equals("method_1507")) && m.getParameterCount() == 1) {
                                        m.invoke(client, new YTMConfigScreen(screen));
                                        break;
                                    }
                                }
                            } catch (Exception e) {
                                LOGGER.error("Failed to open screen", e);
                            }
                        }
                ).bounds(btnX, btnY, 20, 20).build();

                try {
                    for (Method m : net.minecraft.client.gui.screens.Screen.class.getDeclaredMethods()) {
                        if (m.getName().equals("addRenderableWidget")) {
                            m.setAccessible(true);
                            m.invoke(screen, musicSettingsBtn);
                            break;
                        }
                    }
                } catch (Exception e) {
                    LOGGER.error("[Music HUD] Failed to add settings button to OptionsScreen", e);
                }
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            pollTickCounter++;
            if (pollTickCounter >= 10) { // Every 500ms (timeline smoothly interpolated client-side)
                pollTickCounter = 0;
                ytmClient.fetchCurrentTrack(hudRenderer::updateTrack);
            }

            bridgeWatchdogCounter++;
            if (bridgeWatchdogCounter >= 100) { // Every 5s: auto-respawn bridge if closed externally
                bridgeWatchdogCounter = 0;
                if (!ytmClient.isConnected() && (bridgeProcess == null || !bridgeProcess.isAlive())) {
                    Thread respawn = new Thread(this::spawnBridgeProcessIfPresent, "YTMHud-Bridge-Respawn");
                    respawn.setDaemon(true);
                    respawn.start();
                }
            }

            if (ModConfig.get().autoMuteGameMusic && hudRenderer != null && hudRenderer.isExternalMusicActivelyPlaying()) {
                if (!wasGameMusicMuted || (++muteCheckCounter >= 20)) {
                    muteCheckCounter = 0;
                    try {
                        client.getMusicManager().stopPlaying();
                        if (!wasGameMusicMuted) {
                            wasGameMusicMuted = true;
                            client.getSoundManager().stop((net.minecraft.resources.ResourceLocation) null, net.minecraft.sounds.SoundSource.MUSIC);
                        }
                    } catch (Throwable ignored) {}
                }
            } else {
                wasGameMusicMuted = false;
                muteCheckCounter = 0;
            }
        });

        LOGGER.info("[Music HUD] Mod loaded successfully!");
    }

    private void registerHudElement(YTMHudRenderer renderer) {
        try {
            Class<?> identifierClass = Class.forName("net.minecraft.resources.Identifier");
            Object hudId = null;

            try {
                Class<?> rlClass = Class.forName("net.minecraft.resources.ResourceLocation");
                Method parseMethod = rlClass.getMethod("parse", String.class);
                hudId = parseMethod.invoke(null, "ytmhud:hud");
            } catch (Throwable ignored) {}

            if (hudId == null) {
                try {
                    Method ofMethod = identifierClass.getMethod("of", String.class, String.class);
                    hudId = ofMethod.invoke(null, "ytmhud", "hud");
                } catch (Throwable ignored) {}
            }

            if (hudId == null) {
                try {
                    Method parseMethod = identifierClass.getMethod("parse", String.class);
                    hudId = parseMethod.invoke(null, "ytmhud:hud");
                } catch (Throwable ignored) {}
            }

            if (hudId == null) {
                hudId = identifierClass.getConstructor(String.class, String.class).newInstance("ytmhud", "hud");
            }

            Class<?> registryClass = Class.forName("net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry");
            boolean registered = false;
            for (Method m : registryClass.getMethods()) {
                if (m.getName().equals("addLast") && m.getParameterCount() == 2) {
                    m.invoke(null, hudId, renderer);
                    registered = true;
                    break;
                }
            }
            if (!registered) {
                for (Method m : registryClass.getMethods()) {
                    if (m.getName().equals("addFirst") && m.getParameterCount() == 2) {
                        m.invoke(null, hudId, renderer);
                        break;
                    }
                }
            }
        } catch (Throwable e) {}
    }

    private void startWindowsBridgeIfNeeded() {
        String os = System.getProperty("os.name").toLowerCase();
        if (!os.contains("win")) return;

        try {
            // Stop any older ytm-bridge.exe holding port 25588 or locking the .exe file
            ytmClient.sendShutdownSync();
            try {
                new ProcessBuilder("taskkill", "/F", "/IM", "ytm-bridge.exe")
                        .start()
                        .waitFor(1200, java.util.concurrent.TimeUnit.MILLISECONDS);
                Thread.sleep(120);
            } catch (Exception ignored) {}

            Path configDir = FabricLoader.getInstance().getConfigDir();
            Path exePath = configDir.resolve("ytm-bridge.exe");

            try (InputStream in = getClass().getClassLoader().getResourceAsStream("assets/ytmusic-hud/ytm-bridge.exe")) {
                if (in != null) Files.copy(in, exePath, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {}

            spawnBridgeProcessIfPresent();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                if (bridgeProcess != null && bridgeProcess.isAlive()) bridgeProcess.destroyForcibly();
            }));
        } catch (Exception e) {}
    }

    private synchronized void spawnBridgeProcessIfPresent() {
        try {
            if (bridgeProcess != null && bridgeProcess.isAlive()) return;
            Path exePath = FabricLoader.getInstance().getConfigDir().resolve("ytm-bridge.exe");
            if (Files.exists(exePath)) {
                ProcessBuilder pb = new ProcessBuilder(exePath.toAbsolutePath().toString());
                bridgeProcess = pb.start();
            }
        } catch (Exception ignored) {}
    }
}
