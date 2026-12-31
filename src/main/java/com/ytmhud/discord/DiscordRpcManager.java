package com.ytmhud.discord;

import com.google.gson.JsonObject;
import com.ytmhud.api.TrackData;
import com.ytmhud.config.ModConfig;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class DiscordRpcManager {
    // Official Minecraft Discord Application ID
    private static final String CLIENT_ID = "450485984333660181";
    private static RandomAccessFile ipcPipe = null;
    private static boolean connected = false;
    private static String lastSentTitle = "";
    private static boolean lastSentPaused = false;
    private static long lastConnectAttempt = 0;
    // Minecraft session start time – shows elapsed play time on Discord
    private static final long GAME_START_TIME = System.currentTimeMillis() / 1000L;

    private static long lastPresenceUpdate = 0;
    private static final long PRESENCE_UPDATE_INTERVAL_MS = 3000; // Update Discord at most every 3 seconds

    public static void updatePresence(TrackData track) {
        // Run Discord IPC fully off the game thread to avoid any blocking
        final TrackData trackCopy = track;
        Thread rpcThread = new Thread(() -> updatePresenceInternal(trackCopy), "YTMHud-Discord-RPC");
        rpcThread.setDaemon(true);
        rpcThread.start();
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
        boolean isPaused = track.isPaused();

        // Only update Discord if something actually changed, and throttle to max once per 3s
        long now = System.currentTimeMillis();
        boolean stateChanged = !title.equals(lastSentTitle) || isPaused != lastSentPaused;
        if (!stateChanged && (now - lastPresenceUpdate) < PRESENCE_UPDATE_INTERVAL_MS) {
            return;
        }
        lastPresenceUpdate = now;

        try {
            JsonObject activity = new JsonObject();
            activity.addProperty("details", "\uD83C\uDFB5 " + truncate(title, 120));
            activity.addProperty("state", "\uD83D\uDC64 " + truncate(artist, 120) + (isPaused ? " (Duraklatildi)" : ""));

            // Show Minecraft session elapsed time (how long MC has been open)
            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", GAME_START_TIME);
            activity.add("timestamps", timestamps);

            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", "grass");
            assets.addProperty("large_text", "Minecraft");
            activity.add("assets", assets);

            JsonObject args = new JsonObject();
            args.addProperty("pid", (int) ProcessHandle.current().pid());
            args.add("activity", activity);

            JsonObject frame = new JsonObject();
            frame.addProperty("cmd", "SET_ACTIVITY");
            frame.add("args", args);
            frame.addProperty("nonce", UUID.randomUUID().toString());

            sendFrame(1, frame.toString());
            readAck();

            lastSentTitle = title;
            lastSentPaused = isPaused;
        } catch (Exception e) {
            closePipe();
        }
    }

    public static void clearPresence() {
        Thread t = new Thread(() -> clearPresenceInternal(), "YTMHud-Discord-Clear");
        t.setDaemon(true);
        t.start();
    }

    private static synchronized void clearPresenceInternal() {
        if (!connected || ipcPipe == null) return;
        try {
            JsonObject args = new JsonObject();
            args.addProperty("pid", (int) ProcessHandle.current().pid());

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
