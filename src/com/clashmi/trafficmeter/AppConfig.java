package com.clashmi.trafficmeter;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

public final class AppConfig {
    private static final String PREF_NAME = "clash_mi_meter_prefs";

    private static final String KEY_API_URL = "api_url";
    private static final String KEY_SECRET = "api_secret";
    private static final String KEY_INTERVAL_SEC = "interval_sec";
    private static final String KEY_QUOTA_GB = "quota_gb";
    private static final String KEY_AUTO_START = "auto_start";
    private static final String KEY_SHOULD_RUN = "should_run";
    private static final String KEY_RANGE = "selected_range";

    public static final String DEFAULT_API_URL = "http://127.0.0.1:9090";

    private final SharedPreferences prefs;

    public AppConfig(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public String getApiUrl() {
        String raw = prefs.getString(KEY_API_URL, DEFAULT_API_URL);
        if (raw == null || raw.trim().isEmpty()) {
            return DEFAULT_API_URL;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            trimmed = "http://" + trimmed;
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public void setApiUrl(String url) {
        prefs.edit().putString(KEY_API_URL, url == null ? DEFAULT_API_URL : url.trim()).apply();
    }

    public String getSecret() {
        String s = prefs.getString(KEY_SECRET, "");
        return s == null ? "" : s.trim();
    }

    public void setSecret(String secret) {
        prefs.edit().putString(KEY_SECRET, secret == null ? "" : secret.trim()).apply();
    }

    public int getIntervalSeconds() {
        int val = prefs.getInt(KEY_INTERVAL_SEC, 1);
        if (val < 1) return 1;
        if (val > 10) return 10;
        return val;
    }

    public void setIntervalSeconds(int seconds) {
        prefs.edit().putInt(KEY_INTERVAL_SEC, Math.max(1, Math.min(10, seconds))).apply();
    }

    public float getQuotaGb() {
        return Math.max(0f, prefs.getFloat(KEY_QUOTA_GB, 0f));
    }

    public void setQuotaGb(float gb) {
        prefs.edit().putFloat(KEY_QUOTA_GB, Math.max(0f, gb)).apply();
    }

    public boolean isAutoStart() {
        return prefs.getBoolean(KEY_AUTO_START, true);
    }

    public void setAutoStart(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply();
    }

    public boolean shouldRun() {
        return prefs.getBoolean(KEY_SHOULD_RUN, true);
    }

    public void setShouldRun(boolean run) {
        prefs.edit().putBoolean(KEY_SHOULD_RUN, run).apply();
    }

    public String getSelectedRange() {
        String r = prefs.getString(KEY_RANGE, "30d");
        if ("1d".equals(r) || "7d".equals(r) || "30d".equals(r) || "all".equals(r)) {
            return r;
        }
        return "30d";
    }

    public void setSelectedRange(String range) {
        prefs.edit().putString(KEY_RANGE, range).apply();
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        final String[] units = {"B", "KB", "MB", "GB", "TB"};
        double value = bytes;
        int idx = 0;
        while (value >= 1024.0 && idx < units.length - 1) {
            value /= 1024.0;
            idx++;
        }
        if (idx == 0) {
            return String.format(Locale.US, "%d B", bytes);
        }
        if (value >= 100.0) {
            return String.format(Locale.US, "%.1f %s", value, units[idx]);
        }
        return String.format(Locale.US, "%.2f %s", value, units[idx]);
    }

    public static String formatRate(double bytesPerSec) {
        if (bytesPerSec <= 0.5) return "0 B/s";
        return formatBytes((long) bytesPerSec) + "/s";
    }
}
