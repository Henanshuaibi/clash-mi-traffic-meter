package com.clashmi.trafficmeter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class ClashApiClient {
    private ClashApiClient() {}

    public static JSONObject fetchConnections(String baseUrl, String secret, int timeoutMs) throws Exception {
        String normalized = baseUrl.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        URL url = new URL(normalized + "/connections");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setUseCaches(false);
        conn.setRequestProperty("Accept", "application/json");
        if (secret != null && !secret.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + secret.trim());
        }

        try {
            int code = conn.getResponseCode();
            if (code == 401 || code == 403) {
                throw new IOException("鉴权失败 (HTTP " + code + ")，请检查 Secret 是否与 Clash Mi 一致");
            }
            if (code != 200) {
                throw new IOException("HTTP " + code + " " + conn.getResponseMessage());
            }
            InputStream in = conn.getInputStream();
            StringBuilder sb = new StringBuilder(16384);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                char[] buf = new char[4096];
                int n;
                while ((n = reader.read(buf)) != -1) {
                    sb.append(buf, 0, n);
                }
            }
            return new JSONObject(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    public static final class TestResult {
        public final boolean ok;
        public final long latencyMs;
        public final int activeConnections;
        public final String message;

        public TestResult(boolean ok, long latencyMs, int activeConnections, String message) {
            this.ok = ok;
            this.latencyMs = latencyMs;
            this.activeConnections = activeConnections;
            this.message = message;
        }
    }

    public static TestResult testConnection(String baseUrl, String secret) {
        long start = System.currentTimeMillis();
        try {
            JSONObject obj = fetchConnections(baseUrl, secret, 3500);
            long latency = System.currentTimeMillis() - start;
            JSONArray conns = obj.optJSONArray("connections");
            int count = conns == null ? 0 : conns.length();
            long up = obj.optLong("uploadTotal", 0);
            long down = obj.optLong("downloadTotal", 0);
            String msg = "连接成功！延迟 " + latency + " ms\n当前活跃连接: " + count
                    + "\n内核本次累计: ↑ " + AppConfig.formatBytes(up) + " / ↓ " + AppConfig.formatBytes(down);
            return new TestResult(true, latency, count, msg);
        } catch (Exception e) {
            String detail = e.getMessage();
            if (detail == null || detail.isEmpty()) {
                detail = e.getClass().getSimpleName();
            }
            return new TestResult(false, System.currentTimeMillis() - start, 0,
                    "连接失败：" + detail + "\n\n请检查：\n1. Clash Mi 是否已开启连接\n2. 配置里是否有 external-controller: 127.0.0.1:9090\n3. 端口和 Secret 是否填写正确");
        }
    }
}
