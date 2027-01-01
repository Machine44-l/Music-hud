package com.ytmhud.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class YTMClient {
    public interface BeatConsumer {
        void onBeat(boolean active, float beat, float eq0, float eq1, float eq2);
    }

    private static final String BRIDGE_URL = "http://127.0.0.1:25588/state";
    private static final String BRIDGE_BEAT_URL = "http://127.0.0.1:25588/beat";
    private static final String BRIDGE_COMMAND_URL = "http://127.0.0.1:25588/command?cmd=";

    // Pre-built immutable requests: zero URI/Builder allocations on hot loops
    private static final HttpRequest STATE_REQUEST = HttpRequest.newBuilder()
            .uri(URI.create(BRIDGE_URL))
            .timeout(Duration.ofMillis(1200))
            .GET()
            .build();
    private static final HttpRequest BEAT_REQUEST = HttpRequest.newBuilder()
            .uri(URI.create(BRIDGE_BEAT_URL))
            .timeout(Duration.ofMillis(250))
            .GET()
            .build();
    private static final HttpRequest SHUTDOWN_REQUEST = HttpRequest.newBuilder()
            .uri(URI.create(BRIDGE_COMMAND_URL + "shutdown"))
            .timeout(Duration.ofMillis(300))
            .GET()
            .build();

    private final HttpClient httpClient;
    private final AtomicBoolean stateInFlight = new AtomicBoolean(false);
    private final AtomicBoolean beatInFlight = new AtomicBoolean(false);
    private final AtomicInteger consecutiveStateFailures = new AtomicInteger(0);
    private volatile boolean isConnected = false;

    public YTMClient() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(600))
                .build();
    }

    public void fetchCurrentTrack(Consumer<TrackData> onResult) {
        if (!stateInFlight.compareAndSet(false, true)) {
            return;
        }
        httpClient.sendAsync(STATE_REQUEST, HttpResponse.BodyHandlers.ofString())
                .whenComplete((res, ex) -> {
                    stateInFlight.set(false);
                    if (ex == null && res != null && res.statusCode() == 200) {
                        consecutiveStateFailures.set(0);
                        this.isConnected = true;
                        onResult.accept(parseBridgeData(res.body()));
                    } else {
                        int fails = consecutiveStateFailures.incrementAndGet();
                        if (fails >= 6) {
                            this.isConnected = false;
                            onResult.accept(TrackData.empty());
                        }
                    }
                });
    }

    public void fetchBeatSnapshot(BeatConsumer onBeat) {
        if (onBeat == null || !beatInFlight.compareAndSet(false, true)) {
            return;
        }
        httpClient.sendAsync(BEAT_REQUEST, HttpResponse.BodyHandlers.ofString())
                .whenComplete((res, ex) -> {
                    beatInFlight.set(false);
                    if (ex == null && res != null && res.statusCode() == 200) {
                        parseBeatFast(res.body(), onBeat);
                    }
                });
    }

    /**
     * Zero-Gson parser for {"active":true,"b":0.299,"e0":0.394,"e1":0.387,"e2":0.339 }
     * Eliminates JsonObject/LinkedTreeMap allocations ~22 times/sec.
     */
    private static void parseBeatFast(String body, BeatConsumer onBeat) {
        if (body == null || body.length() < 15) return;
        try {
            boolean active = body.contains("\"active\":true");
            float b = extractJsonFloat(body, "\"b\":");
            float e0 = extractJsonFloat(body, "\"e0\":");
            float e1 = extractJsonFloat(body, "\"e1\":");
            float e2 = extractJsonFloat(body, "\"e2\":");
            onBeat.onBeat(active, b, e0, e1, e2);
        } catch (Exception ignored) {}
    }

    private static float extractJsonFloat(String json, String key) {
        int idx = json.indexOf(key);
        if (idx < 0) return 0.0f;
        int start = idx + key.length();
        int len = json.length();
        while (start < len && json.charAt(start) == ' ') start++;
        int end = start;
        while (end < len) {
            char c = json.charAt(end);
            if ((c >= '0' && c <= '9') || c == '.' || c == '-') end++;
            else break;
        }
        if (end <= start) return 0.0f;
        return Float.parseFloat(json.substring(start, end));
    }

    public void sendShutdownSync() {
        try {
            httpClient.send(SHUTDOWN_REQUEST, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {}
    }

    public void sendCommand(String command) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BRIDGE_COMMAND_URL + command))
                .timeout(Duration.ofMillis(800))
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .exceptionally(ex -> null);
    }

    public void sendVolumeCommand(String command, BiConsumer<Integer, Boolean> onVolumeUpdated) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BRIDGE_COMMAND_URL + command))
                .timeout(Duration.ofMillis(800))
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenAccept(res -> {
                    if (res.statusCode() == 200 && onVolumeUpdated != null) {
                        try {
                            JsonObject root = JsonParser.parseString(res.body()).getAsJsonObject();
                            int vol = root.has("volume") ? root.get("volume").getAsInt() : -1;
                            boolean muted = root.has("isMuted") && root.get("isMuted").getAsBoolean();
                            onVolumeUpdated.accept(vol, muted);
                        } catch (Exception ignored) {
                            onVolumeUpdated.accept(-1, false);
                        }
                    }
                })
                .exceptionally(ex -> null);
    }

    public void sendSearchAndPlay(String query) {
        sendSearchAndPlay(query, "auto");
    }

    public void sendSearchAndPlay(String query, String platform) {
        try {
            String encodedQuery = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
            String encodedPlat = java.net.URLEncoder.encode(platform != null ? platform : "auto", java.nio.charset.StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BRIDGE_COMMAND_URL + "searchPlay&platform=" + encodedPlat + "&query=" + encodedQuery))
                    .timeout(Duration.ofMillis(800))
                    .GET()
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .exceptionally(ex -> null);
        } catch (Exception ignored) {}
    }

    public boolean isConnected() {
        return isConnected;
    }

    private TrackData parseBridgeData(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            int volume = root.has("volume") ? root.get("volume").getAsInt() : -1;
            boolean isMuted = root.has("isMuted") && root.get("isMuted").getAsBoolean();

            boolean hasSong = root.has("hasSong") && root.get("hasSong").getAsBoolean();
            if (!hasSong) {
                return TrackData.emptyWithVolume(volume, isMuted);
            }

            boolean isPaused = root.has("isPaused") && root.get("isPaused").getAsBoolean();
            String title = root.has("title") ? root.get("title").getAsString() : "";
            String author = root.has("author") ? root.get("author").getAsString() : "";
            String album = root.has("album") ? root.get("album").getAsString() : "";
            String cover = root.has("coverUrl") ? root.get("coverUrl").getAsString() : "";
            long duration = root.has("duration") ? root.get("duration").getAsLong() : 0;
            double progressSeconds = root.has("progressSeconds") ? root.get("progressSeconds").getAsDouble() : 0.0;
            double progressPercent = root.has("progressPercent") ? root.get("progressPercent").getAsDouble() : 0.0;
            float audioPeak = root.has("audioPeak") ? root.get("audioPeak").getAsFloat() : 0.0f;

            return new TrackData(true, isPaused, title, author, album, cover, duration, progressSeconds, progressPercent, volume, isMuted, audioPeak);
        } catch (Exception e) {
            return TrackData.empty();
        }
    }
}
