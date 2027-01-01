package com.ytmhud.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ytmhud.api.TrackData;
import com.ytmhud.config.ModConfig;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DiscordRpcManager {
    // Official Minecraft Discord Application ID
    private static final String CLIENT_ID = "450485984333660181";
    private static final ExecutorService RPC_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "YTMHud-Discord-RPC");
        t.setDaemon(true);
        return t;
    });
    private static final int CURRENT_PID = (int) ProcessHandle.current().pid();

    private static RandomAccessFile ipcPipe = null;
    private static volatile boolean connected = false;
    private static volatile String lastSentTitle = "";
    private static volatile boolean lastSentPaused = false;
    private static volatile long lastSentStartSec = 0;
    private static long lastConnectAttempt = 0;

    private static long lastPresenceUpdate = 0;
    private static final long PRESENCE_UPDATE_INTERVAL_MS = 3000; // Update Discord at most every 3 seconds

    public static void updatePresence(TrackData track) {
        ModConfig config = ModConfig.get();
        if (!config.discordRpc) {
            if (connected) {
                RPC_EXECUTOR.submit(() -> {
                    clearPresenceInternal();
                    closePipe();
                });
            }
            return;
        }
        if (track == null || !track.hasSong()) {
            if (!lastSentTitle.isEmpty() && connected) {
                RPC_EXECUTOR.submit(DiscordRpcManager::clearPresenceInternal);
            }
            return;
        }

        // Fast lock-free pre-check on caller thread: skip executor submission completely if nothing changed!
        if (connected) {
            String title = track.getTitle();
            boolean isPaused = track.isPaused();
            long durationSec = track.getDurationSeconds();
            long progressSec = Math.max(0L, track.getProgressSeconds());
            long calcStartSec = (System.currentTimeMillis() / 1000L) - progressSec;
            boolean stateChanged = !title.equals(lastSentTitle) || isPaused != lastSentPaused;
            boolean seeked = !isPaused && durationSec > 0 && Math.abs(calcStartSec - lastSentStartSec) > 4;
            if (!stateChanged && !seeked) {
                return;
            }
        } else if (System.currentTimeMillis() - lastConnectAttempt < 3000) {
            return;
        }

        final TrackData trackCopy = track;
        RPC_EXECUTOR.submit(() -> updatePresenceInternal(trackCopy));
    }

    private static synchronized void updatePresenceInternal(TrackData track) {
        ModConfig config = ModConfig.get();
        if (!config.discordRpc) {
            if (connected) {
                clearPresenceInternal();
                closePipe();
            }
            return;
        }

        if (!connected) {
            long now = System.currentTimeMillis();
            if (now - lastConnectAttempt < 3000) {
                return;
            }
            lastConnectAttempt = now;
            connect();
        }

        if (!connected || ipcPipe == null) {
            return;
        }

        if (track == null || !track.hasSong()) {
            if (!lastSentTitle.isEmpty()) {
                clearPresenceInternal();
            }
            return;
        }

        String title = track.getTitle();
        String artist = track.getAuthor();
        String album = track.getAlbum();
        boolean isPaused = track.isPaused();
        long durationSec = track.getDurationSeconds();
        long progressSec = Math.max(0L, track.getProgressSeconds());

        long now = System.currentTimeMillis();
        long nowSec = now / 1000L;
        long calcStartSec = nowSec - progressSec;
        long calcEndSec = calcStartSec + durationSec;

        boolean stateChanged = !title.equals(lastSentTitle) || isPaused != lastSentPaused;
        boolean seeked = !isPaused && durationSec > 0 && Math.abs(calcStartSec - lastSentStartSec) > 4;

        if (!stateChanged && !seeked) {
            return;
        }
        if (!stateChanged && (now - lastPresenceUpdate) < PRESENCE_UPDATE_INTERVAL_MS) {
            return;
        }
        lastPresenceUpdate = now;

        try {
            JsonObject activity = new JsonObject();
            // Type 2 = "Listening to ..." with Spotify-style live timeline bar on Discord
            activity.addProperty("type", 2);
            activity.addProperty("details", "\uD83C\uDFB5 " + truncate(title, 120));

            String subLine = artist;
            if (album != null && !album.trim().isEmpty() && !album.trim().equalsIgnoreCase(title.trim())) {
                subLine = artist + " \u2022 " + album.trim();
            }
            if (isPaused) {
                subLine = subLine + " (\u23F8 Paused)";
            }
            activity.addProperty("state", "\uD83D\uDC64 " + truncate(subLine, 120));

            if (!isPaused && durationSec > 0 && calcEndSec > nowSec) {
                JsonObject timestamps = new JsonObject();
                timestamps.addProperty("start", calcStartSec);
                timestamps.addProperty("end", calcEndSec);
                activity.add("timestamps", timestamps);
            }

            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", "grass");
            assets.addProperty("large_text", (album != null && !album.trim().isEmpty()) ? truncate(album.trim(), 120) : "Music HUD");
            activity.add("assets", assets);

            JsonArray buttons = new JsonArray();
            JsonObject discordBtn = new JsonObject();
            discordBtn.addProperty("label", "Discord Server");
            discordBtn.addProperty("url", "https://discord.gg/bPHP9RwSWE");
            buttons.add(discordBtn);
            activity.add("buttons", buttons);

            JsonObject args = new JsonObject();
            args.addProperty("pid", CURRENT_PID);
            args.add("activity", activity);

            JsonObject frame = new JsonObject();
            frame.addProperty("cmd", "SET_ACTIVITY");
            frame.add("args", args);
            frame.addProperty("nonce", UUID.randomUUID().toString());

            sendFrame(1, frame.toString());
            readAck();

            lastSentTitle = title;
            lastSentPaused = isPaused;
            lastSentStartSec = calcStartSec;
        } catch (Exception e) {
            closePipe();
        }
    }

    public static void clearPresence() {
        if (!connected && lastSentTitle.isEmpty()) return;
        RPC_EXECUTOR.submit(DiscordRpcManager::clearPresenceInternal);
    }

    private static synchronized void clearPresenceInternal() {
        if (!connected || ipcPipe == null) return;
        try {
            JsonObject args = new JsonObject();
            args.addProperty("pid", CURRENT_PID);

            JsonObject frame = new JsonObject();
            frame.addProperty("cmd", "SET_ACTIVITY");
            frame.add("args", args);
            frame.addProperty("nonce", UUID.randomUUID().toString());

            sendFrame(1, frame.toString());
            readAck();
            lastSentTitle = "";
        } catch (Exception e) {
            closePipe();
        }
    }

    private static void connect() {
        for (int i = 0; i < 10; i++) {
            String pipeName = "\\\\.\\pipe\\discord-ipc-" + i;
            try {
                File file = new File(pipeName);
                if (file.exists() || System.getProperty("os.name").toLowerCase().contains("win")) {
                    ipcPipe = new RandomAccessFile(pipeName, "rw");
                    
                    // Handshake frame (opcode 0)
                    JsonObject handshake = new JsonObject();
                    handshake.addProperty("v", 1);
                    handshake.addProperty("client_id", CLIENT_ID);

                    sendFrame(0, handshake.toString());

                    // Read handshake response
                    byte[] header = new byte[8];
                    ipcPipe.readFully(header);
                    ByteBuffer buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                    int op = buf.getInt();
                    int len = buf.getInt();

                    if (len > 0) {
                        byte[] body = new byte[len];
                        ipcPipe.readFully(body);
                    }

                    connected = true;
                    System.out.println("[Music HUD] Discord IPC connected on pipe: " + pipeName);
                    return;
                }
            } catch (Exception ignored) {
                closePipe();
            }
        }
    }

    private static void sendFrame(int opcode, String json) throws Exception {
        if (ipcPipe == null) return;
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + bytes.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(opcode);
        buf.putInt(bytes.length);
        buf.put(bytes);
        ipcPipe.write(buf.array());
    }

    private static void readAck() {
        try {
            if (ipcPipe != null) {
                byte[] header = new byte[8];
                ipcPipe.readFully(header);
                ByteBuffer buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                int op = buf.getInt();
                int len = buf.getInt();
                if (len > 0) {
                    byte[] body = new byte[len];
                    ipcPipe.readFully(body);
                }
            }
        } catch (Exception ignored) {}
    }

    public static synchronized void closePipe() {
        connected = false;
        if (ipcPipe != null) {
            try {
                ipcPipe.close();
            } catch (Exception ignored) {}
            ipcPipe = null;
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max - 3) + "...";
    }
}
