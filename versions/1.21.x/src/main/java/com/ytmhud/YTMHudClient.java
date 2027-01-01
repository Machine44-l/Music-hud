package com.ytmhud;

import com.ytmhud.api.YTMClient;
import com.ytmhud.config.ModConfig;
import com.ytmhud.config.YTMConfigScreen;
import com.ytmhud.input.KeybindHandler;
import com.ytmhud.render.YTMHudRenderer;
import com.ytmhud.texture.CoverArtManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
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

        HudRenderCallback.EVENT.register(hudRenderer);

        try {
            KeybindHandler.register(ytmClient);
        } catch (Throwable e) {
            System.err.println("[Music HUD] Keybind registration error: " + e);
            e.printStackTrace();
        }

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

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof OptionsScreen) {
                try {
                    List<ClickableWidget> buttons = Screens.getButtons(screen);
                    buttons.removeIf(w -> w.getMessage() != null && w.getMessage().getString().contains("\u266B"));

                    int btnX = scaledWidth / 2 + 160;
                    int btnY = scaledHeight / 6 + 48 - 6;

                    ButtonWidget musicSettingsBtn = ButtonWidget.builder(
                            Text.literal("\u00a7c\u266B"),
                            btn -> client.setScreen(new YTMConfigScreen(screen))
                    ).dimensions(btnX, btnY, 20, 20).build();

                    buttons.add(musicSettingsBtn);
                } catch (Throwable e) {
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
            if (bridgeWatchdogCounter >= 100) {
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
                        client.getMusicTracker().stop();
                        if (!wasGameMusicMuted) {
                            wasGameMusicMuted = true;
                            client.getSoundManager().stopSounds(null, SoundCategory.MUSIC);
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

    private void startWindowsBridgeIfNeeded() {
        String os = System.getProperty("os.name").toLowerCase();
        if (!os.contains("win")) return;

        try {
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
        } catch (Exception ignored) {}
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
