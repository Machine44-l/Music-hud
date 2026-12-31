package com.ytmhud.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;

public class YTMClient {
    private static final String BRIDGE_URL = "http://127.0.0.1:25588/state";
    private static final String BRIDGE_COMMAND_URL = "http://127.0.0.1:25588/command?cmd=";

    private final HttpClient httpClient;
    private boolean isConnected = false;

    public YTMClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(600))
                .build();
    }

    public void fetchCurrentTrack(Consumer<TrackData> onResult) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BRIDGE_URL))
                .timeout(Duration.ofMillis(800))
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenAccept(res -> {
                    if (res.statusCode() == 200) {
                        this.isConnected = true;
                        onResult.accept(parseBridgeData(res.body()));
                    } else {
                        this.isConnected = false;
                        onResult.accept(TrackData.empty());
                    }
                })
                .exceptionally(ex -> {
                    this.isConnected = false;
                    onResult.accept(TrackData.empty());
                    return null;
                });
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

    public void sendSearchAndPlay(String query) {
        try {
            String encoded = java.net.URLEncoder.encode(query, "UTF-8");
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:25588/searchAndPlay?q=" + encoded))
                    .timeout(Duration.ofMillis(800))
                    .GET()
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {}
    }

    public boolean isConnected() {
        return isConnected;
    }

    private TrackData parseBridgeData(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            boolean hasSong = root.has("hasSong") && root.get("hasSong").getAsBoolean();
            if (!hasSong) {
                return TrackData.empty();
            }

            boolean isPaused = root.has("isPaused") && root.get("isPaused").getAsBoolean();
            String title = root.has("title") ? root.get("title").getAsString() : "";
            String author = root.has("author") ? root.get("author").getAsString() : "";
            String album = root.has("album") ? root.get("album").getAsString() : "";
            String cover = root.has("coverUrl") ? root.get("coverUrl").getAsString() : "";
            long duration = root.has("duration") ? root.get("duration").getAsLong() : 0;
            long progressSeconds = root.has("progressSeconds") ? root.get("progressSeconds").getAsLong() : 0;
            double progressPercent = root.has("progressPercent") ? root.get("progressPercent").getAsDouble() : 0.0;

            return new TrackData(true, isPaused, title, author, album, cover, duration, progressSeconds, progressPercent);
        } catch (Exception e) {
            return TrackData.empty();
        }
    }
}
