package com.ytmhud.texture;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public class CoverArtManager {
    public static final ResourceLocation COVER_TEXTURE_ID = ResourceLocation.parse("ytmhud:cover_art");
    private static final int DEFAULT_ACCENT = 0xFFFF4455;

    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final AtomicReference<String> activeSongKey = new AtomicReference<>("");
    private volatile String loadedSongKey = "";
    private volatile String loadedCoverUrl = "";
    private volatile boolean hasValidTexture = false;
    private volatile int dominantColor = DEFAULT_ACCENT;

    private DynamicTexture currentTexture = null;

    public CoverArtManager() {
    }

    private static DynamicTexture createDynamicTexture(NativeImage image) {
        Constructor<?>[] constructors = DynamicTexture.class.getConstructors();
        for (Constructor<?> ctor : constructors) {
            Class<?>[] params = ctor.getParameterTypes();
            try {
                if (params.length == 1 && params[0] == NativeImage.class) {
                    return (DynamicTexture) ctor.newInstance(image);
                } else if (params.length == 2 && params[1] == NativeImage.class) {
                    if (params[0] == Supplier.class) {
                        Supplier<String> nameSupplier = () -> "ytmhud_cover";
                        return (DynamicTexture) ctor.newInstance(nameSupplier, image);
                    } else if (params[0] == String.class) {
                        return (DynamicTexture) ctor.newInstance("ytmhud_cover", image);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public void clearCover() {
        this.hasValidTexture = false;
        this.loadedSongKey = "";
        this.loadedCoverUrl = "";
        this.dominantColor = DEFAULT_ACCENT;
    }

    public String getLoadedSongKey() {
        return loadedSongKey;
    }

    public int getDominantColor() {
        return dominantColor;
    }

    public ResourceLocation getCurrentTextureId() {
        return COVER_TEXTURE_ID;
    }

    public void updateCover(String coverUrl, String songKey) {
        if (coverUrl == null || coverUrl.isEmpty() || songKey == null || songKey.isEmpty()) {
            return;
        }

        if (songKey.equals(loadedSongKey) && coverUrl.equals(loadedCoverUrl) && hasValidTexture) {
            return;
        }

        activeSongKey.set(songKey);

        downloadExecutor.submit(() -> {
            try {
                byte[] bytes = null;
                if (coverUrl.startsWith("file://")) {
                    String path = coverUrl.substring(7);
                    File f = new File(path);
                    for (int i = 0; i < 10 && (!f.exists() || f.length() < 100); i++) {
                        Thread.sleep(100);
                    }
                    if (f.exists() && f.length() >= 100) {
                        try (FileInputStream fis = new FileInputStream(f)) {
                            bytes = fis.readAllBytes();
                        }
                    }
                } else {
                    HttpURLConnection con = (HttpURLConnection) URI.create(coverUrl).toURL().openConnection();
                    con.setRequestProperty("User-Agent", "Mozilla/5.0");
                    con.setConnectTimeout(3000);
                    con.setReadTimeout(3000);
                    con.connect();
                    try (InputStream in = con.getInputStream()) {
                        bytes = in.readAllBytes();
                    }
                }

                if (bytes != null && bytes.length > 100) {
                    int calcColor = DEFAULT_ACCENT;
                    try {
                        BufferedImage bImg = ImageIO.read(new ByteArrayInputStream(bytes));
                        if (bImg != null) {
                            long totalR = 0, totalG = 0, totalB = 0;
                            int count = 0;
                            int w = bImg.getWidth();
                            int h = bImg.getHeight();
                            int step = Math.max(1, w / 16);

                            for (int x = 0; x < w; x += step) {
                                for (int y = 0; y < h; y += step) {
                                    int rgb = bImg.getRGB(x, y);
                                    int r = (rgb >> 16) & 0xFF;
                                    int g = (rgb >> 8) & 0xFF;
                                    int b = rgb & 0xFF;
                                    if (r > 30 || g > 30 || b > 30) {
                                        totalR += r;
                                        totalG += g;
                                        totalB += b;
                                        count++;
                                    }
                                }
                            }
                            if (count > 0) {
                                calcColor = 0xFF000000 | (((int)(totalR / count)) << 16) | (((int)(totalG / count)) << 8) | ((int)(totalB / count));
                            }
                        }
                    } catch (Throwable ignored) {}

                    final int finalColor = calcColor;

                    NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
                    if (image != null) {
                        Minecraft.getInstance().execute(() -> {
                            try {
                                if (currentTexture != null) {
                                    currentTexture.close();
                                }
                                currentTexture = createDynamicTexture(image);
                                if (currentTexture != null) {
                                    currentTexture.upload();
                                    Minecraft.getInstance().getTextureManager().register(COVER_TEXTURE_ID, currentTexture);
                                    loadedSongKey = songKey;
                                    loadedCoverUrl = coverUrl;
                                    dominantColor = finalColor;
                                    hasValidTexture = true;
                                    System.out.println("[YTM-COVER] Cover art registered successfully for: " + songKey);
                                }
                            } catch (Throwable t) {
                                System.out.println("[YTM-COVER] Texture register failed: " + t);
                                hasValidTexture = false;
                            }
                        });
                    }
                }
            } catch (Throwable t) {
                System.out.println("[YTM-COVER] Download failed: " + t);
                hasValidTexture = false;
            }
        });
    }

    public boolean hasCover() {
        return hasValidTexture && currentTexture != null;
    }
}
