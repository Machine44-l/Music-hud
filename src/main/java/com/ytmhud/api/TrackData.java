package com.ytmhud.api;

public class TrackData {
    private final boolean hasSong;
    private final boolean isPaused;
    private final String title;
    private final String author;
    private final String album;
    private final String coverUrl;
    private final long durationSeconds;
    private final long progressSeconds;
    private final double progressPercent;

    public TrackData(boolean hasSong, boolean isPaused, String title, String author, 
                     String album, String coverUrl, long durationSeconds, 
                     long progressSeconds, double progressPercent) {
        this.hasSong = hasSong;
        this.isPaused = isPaused;
        this.title = title != null ? title : "";
        this.author = author != null ? author : "";
        this.album = album != null ? album : "";
        this.coverUrl = coverUrl != null ? coverUrl : "";
        this.durationSeconds = durationSeconds;
        this.progressSeconds = progressSeconds;
        this.progressPercent = progressPercent;
    }

    public static TrackData empty() {
        return new TrackData(false, true, "", "", "", "", 0, 0, 0.0);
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
        return progressSeconds;
    }

    public double getProgressPercent() {
        return progressPercent;
    }

    public String getFormattedProgress() {
        return formatTime(progressSeconds) + " / " + formatTime(durationSeconds);
    }

    private static String formatTime(long totalSeconds) {
        if (totalSeconds < 0) totalSeconds = 0;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }
}
