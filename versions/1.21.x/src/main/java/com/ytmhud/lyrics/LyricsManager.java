package com.ytmhud.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LyricsManager {
    private static class LyricLine implements Comparable<LyricLine> {
        final double timeSeconds;
        final String text;

        LyricLine(double timeSeconds, String text) {
            this.timeSeconds = timeSeconds;
            this.text = text;
        }

        @Override
        public int compareTo(LyricLine o) {
            return Double.compare(this.timeSeconds, o.timeSeconds);
        }
    }

    private static final String[] EMPTY_PAIR = {"", ""};
    private static final Pattern LRC_PATTERN = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\](.*)");
    private static final Pattern CLEAN_TERM_PATTERN = Pattern.compile("\\(.*?\\)|\\[.*?\\]|(?i)\\bft\\.?\\b.*|(?i)\\bfeat\\.?\\b.*|(?i)\\bve\\b.*");

    private final HttpClient httpClient;
    private final ExecutorService fetchExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "YTMHud-Lyrics-Fetcher");
        t.setDaemon(true);
        return t;
    });
    private volatile String currentSongKey = "";
    private volatile List<LyricLine> currentLyrics = Collections.emptyList();
    private volatile int lyricsVersion = 0;

    // Render-thread cache (no allocations on repeat frames)
    private int cachedVersion = -1;
    private int cachedActiveIdx = -2;
    private String[] cachedPair = EMPTY_PAIR;

    public LyricsManager() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .build();
    }

    public void updateSong(String title, String artist) {
        if (title == null || title.isEmpty()) {
            clear();
            return;
        }

        String songKey = title.trim() + "_" + (artist != null ? artist.trim() : "");
        if (songKey.equals(currentSongKey)) {
            return;
        }

        this.currentSongKey = songKey;
        this.currentLyrics = Collections.emptyList();
        this.lyricsVersion++;

        fetchExecutor.submit(() -> fetchLyrics(title, artist, songKey));
    }

    public void clear() {
        this.currentSongKey = "";
        this.currentLyrics = Collections.emptyList();
        this.lyricsVersion++;
    }

    public String getCurrentLyric(double progressSeconds) {
        return getCurrentAndNextLyric(progressSeconds)[0];
    }

    /**
     * Lock-free, binary-searched, zero-allocation on steady frames.
     */
    public String[] getCurrentAndNextLyric(double progressSeconds) {
        List<LyricLine> lyrics = this.currentLyrics;
        if (lyrics.isEmpty()) {
            return EMPTY_PAIR;
        }

        int ver = this.lyricsVersion;
        double target = progressSeconds + 0.3;
        int n = lyrics.size();

        // Fast-path check around last active index (O(1) on 99.9% of frames!)
        int activeIdx;
        if (ver == cachedVersion && cachedActiveIdx >= 0 && cachedActiveIdx < n
                && lyrics.get(cachedActiveIdx).timeSeconds <= target
                && (cachedActiveIdx + 1 >= n || lyrics.get(cachedActiveIdx + 1).timeSeconds > target)) {
            return cachedPair;
        }

        // Binary search for last line with timeSeconds <= target
        int lo = 0, hi = n - 1;
        activeIdx = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lyrics.get(mid).timeSeconds <= target) {
                activeIdx = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }

        if (ver == cachedVersion && activeIdx == cachedActiveIdx) {
            return cachedPair;
        }

        cachedVersion = ver;
        cachedActiveIdx = activeIdx;
        if (activeIdx < 0) {
            if (progressSeconds < lyrics.get(0).timeSeconds) {
                cachedPair = new String[]{"\u266A ... \u266A", lyrics.get(0).text};
            } else {
                cachedPair = EMPTY_PAIR;
            }
        } else {
            String active = lyrics.get(activeIdx).text;
            String next = (activeIdx + 1 < n) ? lyrics.get(activeIdx + 1).text : "";
            cachedPair = new String[]{active, next};
        }
        return cachedPair;
    }

    private void fetchLyrics(String title, String artist, String expectedSongKey) {
        try {
            String cleanTitle = cleanSearchTerm(title);
            String cleanArtist = cleanSearchTerm(artist);

            // 1. Direct fetch with clean terms
            if (tryFetchDirect(cleanTitle, cleanArtist, expectedSongKey)) return;

            // 2. Search fetch with clean terms
            if (trySearch(cleanArtist + " " + cleanTitle, expectedSongKey)) return;

            // 3. Fallback: try raw title and artist if clean terms differed
            if (!cleanTitle.equalsIgnoreCase(title.trim()) || !cleanArtist.equalsIgnoreCase(artist.trim())) {
                if (tryFetchDirect(title.trim(), artist.trim(), expectedSongKey)) return;
                if (trySearch(artist.trim() + " " + title.trim(), expectedSongKey)) return;
            }
        } catch (Exception ignored) {}
    }

    private boolean tryFetchDirect(String trackName, String artistName, String expectedSongKey) {
        try {
            String encTitle = URLEncoder.encode(trackName, StandardCharsets.UTF_8);
            String encArtist = URLEncoder.encode(artistName, StandardCharsets.UTF_8);

            String directUrl = "https://lrclib.net/api/get?track_name=" + encTitle + "&artist_name=" + encArtist;
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(directUrl))
                    .header("User-Agent", "YTMHud-Minecraft-Mod/1.0")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                JsonObject json = JsonParser.parseString(res.body()).getAsJsonObject();
                if (json.has("syncedLyrics") && !json.get("syncedLyrics").isJsonNull()) {
                    parseSyncedLyrics(json.get("syncedLyrics").getAsString(), expectedSongKey);
                    return true;
                } else if (json.has("plainLyrics") && !json.get("plainLyrics").isJsonNull()) {
                    double dur = json.has("duration") && !json.get("duration").isJsonNull() ? json.get("duration").getAsDouble() : 180.0;
                    parsePlainLyrics(json.get("plainLyrics").getAsString(), expectedSongKey, dur);
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean trySearch(String query, String expectedSongKey) {
        try {
            String encQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
            String searchUrl = "https://lrclib.net/api/search?q=" + encQuery;

            HttpRequest searchReq = HttpRequest.newBuilder()
                    .uri(URI.create(searchUrl))
                    .header("User-Agent", "YTMHud-Minecraft-Mod/1.0")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> searchRes = httpClient.send(searchReq, HttpResponse.BodyHandlers.ofString());
            if (searchRes.statusCode() == 200) {
                JsonArray arr = JsonParser.parseString(searchRes.body()).getAsJsonArray();
                // Pass 1: synced lyrics
                for (JsonElement el : arr) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("syncedLyrics") && !obj.get("syncedLyrics").isJsonNull()) {
                        parseSyncedLyrics(obj.get("syncedLyrics").getAsString(), expectedSongKey);
                        return true;
                    }
                }
                // Pass 2: plain lyrics fallback
                for (JsonElement el : arr) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("plainLyrics") && !obj.get("plainLyrics").isJsonNull()) {
                        double dur = obj.has("duration") && !obj.get("duration").isJsonNull() ? obj.get("duration").getAsDouble() : 180.0;
                        parsePlainLyrics(obj.get("plainLyrics").getAsString(), expectedSongKey, dur);
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void parseSyncedLyrics(String lrcText, String expectedSongKey) {
        if (!expectedSongKey.equals(this.currentSongKey)) return;

        List<LyricLine> parsed = new ArrayList<>();
        String[] lines = lrcText.split("\n");
        for (String line : lines) {
            Matcher m = LRC_PATTERN.matcher(line.trim());
            if (m.matches()) {
                try {
                    int minutes = Integer.parseInt(m.group(1));
                    double seconds = Double.parseDouble(m.group(2));
                    double totalSec = (minutes * 60.0) + seconds;
                    String text = m.group(3).trim();
                    if (!text.isEmpty()) {
                        parsed.add(new LyricLine(totalSec, text));
                    }
                } catch (Exception ignored) {}
            }
        }

        Collections.sort(parsed);
        if (expectedSongKey.equals(this.currentSongKey)) {
            this.currentLyrics = Collections.unmodifiableList(parsed);
            this.lyricsVersion++;
        }
    }

    private void parsePlainLyrics(String plainText, String expectedSongKey, double durationSeconds) {
        if (!expectedSongKey.equals(this.currentSongKey)) return;

        List<LyricLine> parsed = new ArrayList<>();
        String[] lines = plainText.split("\r?\n");
        List<String> validLines = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                validLines.add(trimmed);
            }
        }

        if (validLines.isEmpty()) return;

        double totalDur = durationSeconds > 10 ? durationSeconds : 180.0;
        double step = Math.max(2.5, (totalDur - 4.0) / validLines.size());
        double currentTime = 2.0;
        for (String line : validLines) {
            parsed.add(new LyricLine(currentTime, line));
            currentTime += step;
        }

        if (expectedSongKey.equals(this.currentSongKey)) {
            this.currentLyrics = Collections.unmodifiableList(parsed);
            this.lyricsVersion++;
        }
    }

    private static String cleanSearchTerm(String text) {
        if (text == null) return "";
        return CLEAN_TERM_PATTERN.matcher(text).replaceAll("").trim();
    }
}
