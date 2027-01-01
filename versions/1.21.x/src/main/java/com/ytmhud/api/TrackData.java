package com.ytmhud.api;

public class TrackData {
    private final boolean hasSong;
    private final boolean isPaused;
    private final String title;
    private final String author;
    private final String album;
    private final String coverUrl;
    private final long durationSeconds;
    private final double progressSeconds;
    private final double progressPercent;
    private final int volumePercent;
    private final boolean isMuted;
    private final float audioPeak;
    private final long receivedAtMs;

    // Zero-allocation formatted time cache
    private long cachedFormattedSec = -1L;
    private String cachedFormattedStr = "00:00 / 00:00";

    public TrackData(boolean hasSong, boolean isPaused, String title, String author, 
                     String album, String coverUrl, long durationSeconds, 
                     long progressSeconds, double progressPercent) {
        this(hasSong, isPaused, title, author, album, coverUrl, durationSeconds, (double) progressSeconds, progressPercent, -1, false, 0.0f);
    }

    public TrackData(boolean hasSong, boolean isPaused, String title, String author,
                     String album, String coverUrl, long durationSeconds,
                     long progressSeconds, double progressPercent, int volumePercent, boolean isMuted) {
        this(hasSong, isPaused, title, author, album, coverUrl, durationSeconds, (double) progressSeconds, progressPercent, volumePercent, isMuted, 0.0f);
    }

    public TrackData(boolean hasSong, boolean isPaused, String title, String author,
                     String album, String coverUrl, long durationSeconds,
                     double progressSeconds, double progressPercent, int volumePercent, boolean isMuted, float audioPeak) {
        this.hasSong = hasSong;
        this.isPaused = isPaused;
        this.title = title != null ? title : "";
        this.author = author != null ? author : "";
        this.album = album != null ? album : "";
        this.coverUrl = coverUrl != null ? coverUrl : "";
        this.durationSeconds = durationSeconds;
        this.progressSeconds = progressSeconds;
        this.progressPercent = progressPercent;
        this.volumePercent = volumePercent;
        this.isMuted = isMuted;
        this.audioPeak = Math.max(0.0f, Math.min(1.0f, audioPeak));
        this.receivedAtMs = System.currentTimeMillis();
    }

    public static TrackData empty() {
        return new TrackData(false, true, "", "", "", "", 0, 0, 0.0, -1, false, 0.0f);
    }

    public static TrackData emptyWithVolume(int volumePercent, boolean isMuted) {
        return new TrackData(false, true, "", "", "", "", 0, 0, 0.0, volumePercent, isMuted, 0.0f);
    }

    public boolean hasSong() {
        return hasSong;
    }

    public boolean isPaused() {
        return isPaused;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public String getAlbum() {
        return album;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public long getProgressSeconds() {
        return (long) getLiveProgressSeconds();
    }

    /**
     * Smooth client-side timeline interpolation between 500ms /state polls
     * so progress bar and synced lyrics stay silky-smooth with 60% fewer HTTP calls.
     */
    public double getLiveProgressSeconds() {
        double p = this.progressSeconds;
        if (hasSong && !isPaused) {
            double delta = (System.currentTimeMillis() - receivedAtMs) / 1000.0;
            if (delta > 0.0 && delta < 3.0) {
                p += delta;
            }
        }
        if (durationSeconds > 0 && p > durationSeconds) {
            p = durationSeconds;
        }
        return p < 0.0 ? 0.0 : p;
    }

    public double getProgressPercent() {
        if (durationSeconds > 0) {
            return Math.min(1.0, Math.max(0.0, getLiveProgressSeconds() / (double) durationSeconds));
        }
        return progressPercent;
    }

    public int getVolumePercent() {
        return volumePercent;
    }

    public boolean isMuted() {
        return isMuted;
    }

    public float getAudioPeak() {
        return audioPeak;
    }

    public String getFormattedProgress() {
        long sec = (long) getLiveProgressSeconds();
        if (sec == cachedFormattedSec) {
            return cachedFormattedStr;
        }
        cachedFormattedSec = sec;
        cachedFormattedStr = formatTimePair(sec, durationSeconds);
        return cachedFormattedStr;
    }

    private static String formatTimePair(long curSec, long durSec) {
        if (curSec < 0) curSec = 0;
        if (durSec < 0) durSec = 0;
        StringBuilder sb = new StringBuilder(13);
        appendTwoDigitTime(sb, curSec);
        sb.append(" / ");
        appendTwoDigitTime(sb, durSec);
        return sb.toString();
    }

    private static void appendTwoDigitTime(StringBuilder sb, long totalSeconds) {
        long m = totalSeconds / 60;
        long s = totalSeconds % 60;
        if (m < 10) sb.append('0');
        sb.append(m).append(':');
        if (s < 10) sb.append('0');
        sb.append(s);
    }
}
