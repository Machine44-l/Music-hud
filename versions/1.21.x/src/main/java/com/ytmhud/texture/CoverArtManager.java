package com.ytmhud.texture;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
    public static final Identifier COVER_TEXTURE_ID = Identifier.of("ytmhud", "cover_art");
    private static final int DEFAULT_ACCENT = 0xFFFF4455;

    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "YTMHud-Cover-Loader");
        t.setDaemon(true);
        return t;
    });
    private final AtomicReference<String> activeSongKey = new AtomicReference<>("");
    private volatile String loadedSongKey = "";
    private volatile String loadedCoverUrl = "";
    private volatile String inFlightCoverKey = "";
    private volatile boolean hasValidTexture = false;
    private volatile int dominantColor = DEFAULT_ACCENT;

    private NativeImageBackedTexture currentTexture = null;

    public CoverArtManager() {
    }

    /**
     * Multi-version 1.21.0 - 1.21.11 constructor helper:
     * 1.21.0-1.21.4 takes (NativeImage); 1.21.5-1.21.11 takes (Supplier<String>, NativeImage).
     */
    private static NativeImageBackedTexture createDynamicTexture(NativeImage image) {
        for (Constructor<?> ctor : NativeImageBackedTexture.class.getConstructors()) {
            Class<?>[] params = ctor.getParameterTypes();
            try {
                if (params.length == 1 && params[0] == NativeImage.class) {
                    return (NativeImageBackedTexture) ctor.newInstance(image);
                } else if (params.length == 2 && params[1] == NativeImage.class) {
                    if (params[0] == Supplier.class) {
                        Supplier<String> nameSupplier = () -> "ytmhud_cover";
                        return (NativeImageBackedTexture) ctor.newInstance(nameSupplier, image);
                    } else if (params[0] == String.class) {
                        return (NativeImageBackedTexture) ctor.newInstance("ytmhud_cover", image);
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
        this.inFlightCoverKey = "";
        this.dominantColor = DEFAULT_ACCENT;
    }

    public String getLoadedSongKey() {
        return loadedSongKey;
    }

    public int getDominantColor() {
        return dominantColor;
    }

    public Identifier getCurrentTextureId() {
        return COVER_TEXTURE_ID;
    }

    public void updateCover(String coverUrl, String songKey) {
        if (coverUrl == null || coverUrl.isEmpty() || songKey == null || songKey.isEmpty()) {
            return;
        }

        if (songKey.equals(loadedSongKey) && coverUrl.equals(loadedCoverUrl) && hasValidTexture) {
            return;
        }

        final String requestKey = songKey + "|" + coverUrl;
        if (requestKey.equals(inFlightCoverKey)) {
            return;
        }
        inFlightCoverKey = requestKey;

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
                    byte[] finalBytes = bytes;
                    BufferedImage decodedImg = null;
                    boolean wasCropped = false;
                    try {
                        BufferedImage bImg = ImageIO.read(new ByteArrayInputStream(bytes));
                        if (bImg != null) {
                            BufferedImage cropped = cropSpotifyFrameIfNeeded(bImg);
                            if (cropped != bImg) {
                                bImg = cropped;
                                wasCropped = true;
                            }
                            decodedImg = bImg;

                            if (wasCropped || !isPng(bytes)) {
                                byte[] pngBytes = toStandardPngBytes(bImg);
                                if (pngBytes != null) {
                                    finalBytes = pngBytes;
                                }
                            }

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
                                calcColor = 0xFF000000 | (((int) (totalR / count)) << 16) | (((int) (totalG / count)) << 8) | ((int) (totalB / count));
                            }
                        }
                    } catch (Throwable ignored) {}

                    final int finalColor = calcColor;

                    NativeImage image = null;
                    try {
                        image = NativeImage.read(new ByteArrayInputStream(finalBytes));
                    } catch (Throwable readErr) {
                        if (decodedImg != null) {
                            byte[] fallbackPng = toStandardPngBytes(decodedImg);
                            if (fallbackPng != null) {
                                image = NativeImage.read(new ByteArrayInputStream(fallbackPng));
                            }
                        } else {
                            throw readErr;
                        }
                    }

                    final NativeImage finalImage = image;
                    if (finalImage != null) {
                        MinecraftClient.getInstance().execute(() -> {
                            try {
                                if (currentTexture != null) {
                                    currentTexture.close();
                                }
                                currentTexture = createDynamicTexture(finalImage);
                                if (currentTexture != null) {
                                    currentTexture.upload();
                                    MinecraftClient.getInstance().getTextureManager().registerTexture(COVER_TEXTURE_ID, currentTexture);
                                    loadedSongKey = songKey;
                                    loadedCoverUrl = coverUrl;
                                    dominantColor = finalColor;
                                    hasValidTexture = true;
                                    System.out.println("[YTM-COVER] Cover art registered successfully for: " + songKey);
                                }
                            } catch (Throwable t) {
                                System.out.println("[YTM-COVER] Texture register failed: " + t);
                                hasValidTexture = false;
                            } finally {
                                if (requestKey.equals(inFlightCoverKey)) {
                                    inFlightCoverKey = "";
                                }
                            }
                        });
                    } else if (requestKey.equals(inFlightCoverKey)) {
                        inFlightCoverKey = "";
                    }
                } else if (requestKey.equals(inFlightCoverKey)) {
                    inFlightCoverKey = "";
                }
            } catch (Throwable t) {
                System.out.println("[YTM-COVER] Download failed: " + t);
                hasValidTexture = false;
                if (requestKey.equals(inFlightCoverKey)) {
                    inFlightCoverKey = "";
                }
            }
        });
    }

    public boolean hasCover() {
        return hasValidTexture && currentTexture != null;
    }

    private static BufferedImage cropSpotifyFrameIfNeeded(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 64 || h < 64) return img;

        if (img.getColorModel().hasAlpha()) {
            int aTopLeft = (img.getRGB(1, 1) >>> 24) & 0xFF;
            int aTopRight = (img.getRGB(w - 2, 1) >>> 24) & 0xFF;
            int aBotLeft = (img.getRGB(1, h - 2) >>> 24) & 0xFF;
            int aBotRight = (img.getRGB(w - 2, h - 2) >>> 24) & 0xFF;

            if (aTopLeft < 16 && aTopRight < 16 && aBotLeft < 16 && aBotRight < 16) {
                int sampleY = h / 4;
                int leftX = -1;
                int rightX = -1;
                for (int x = 0; x < w; x++) {
                    int a = (img.getRGB(x, sampleY) >>> 24) & 0xFF;
                    if (a >= 220) {
                        if (leftX < 0) leftX = x;
                        rightX = x;
                    }
                }

                if (leftX > 4 && rightX > leftX && (w - 1 - rightX) > 4) {
                    int midX = (leftX + rightX) / 2;
                    int topY = -1;
                    for (int y = 0; y < h / 3; y++) {
                        if (((img.getRGB(midX, y) >>> 24) & 0xFF) >= 220) {
                            topY = y;
                            break;
                        }
                    }

                    if (topY >= 0) {
                        int bottomY = -1;
                        for (int y = topY + 10; y < h; y++) {
                            int maxRowAlpha = 0;
                            for (int x = leftX; x <= rightX; x += 2) {
                                int a = (img.getRGB(x, y) >>> 24) & 0xFF;
                                if (a > maxRowAlpha) maxRowAlpha = a;
                            }
                            if (maxRowAlpha < 32) {
                                bottomY = y - 1;
                                break;
                            }
                        }
                        while (bottomY > topY && ((img.getRGB(midX, bottomY) >>> 24) & 0xFF) < 220) {
                            bottomY--;
                        }

                        int cropW = rightX - leftX + 1;
                        int cropH = bottomY - topY + 1;
                        if (cropW >= (int) (w * 0.45) && cropH >= (int) (h * 0.45)) {
                            double ratio = (double) cropW / (double) cropH;
                            if (ratio >= 0.85 && ratio <= 1.15) {
                                int size = Math.min(cropW, cropH);
                                int cx = leftX + (cropW - size) / 2;
                                int cy = topY + (cropH - size) / 2;
                                return img.getSubimage(cx, cy, size, size);
                            }
                        }
                    }
                }
            }
        }

        return img;
    }

    private static boolean isPng(byte[] b) {
        return b != null && b.length > 8
                && (b[0] & 0xFF) == 0x89
                && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
    }

    private static byte[] toStandardPngBytes(BufferedImage src) {
        try {
            BufferedImage argb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = argb.createGraphics();
            try {
                g.drawImage(src, 0, 0, null);
            } finally {
                g.dispose();
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            if (ImageIO.write(argb, "png", baos)) {
                return baos.toByteArray();
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
