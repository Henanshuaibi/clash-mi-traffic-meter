package com.clashmi.trafficmeter;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TrafficDbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "clash_mi_traffic.db";
    private static final int DB_VERSION = 1;
    private static volatile TrafficDbHelper instance;

    private final Object lock = new Object();

    // In-memory delta tracking (re-baselined on service start or core restart)
    private boolean hasBaseline = false;
    private long lastGlobalUp = 0;
    private long lastGlobalDown = 0;
    private long lastSampleTs = 0;
    private Map<String, long[]> activeConns = new HashMap<>();

    // Live runtime metrics for UI/notification
    private volatile boolean connected = false;
    private volatile boolean running = false;
    private volatile String lastError = "";
    private volatile int liveConnections = 0;
    private volatile double liveUpBps = 0.0;
    private volatile double liveDownBps = 0.0;
    private volatile long lastSeenTs = 0;

    public static TrafficDbHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (TrafficDbHelper.class) {
                if (instance == null) {
                    instance = new TrafficDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private TrafficDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS daily_totals (" +
                "day TEXT PRIMARY KEY," +
                "upload INTEGER NOT NULL DEFAULT 0," +
                "download INTEGER NOT NULL DEFAULT 0," +
                "proxy_upload INTEGER NOT NULL DEFAULT 0," +
                "proxy_download INTEGER NOT NULL DEFAULT 0," +
                "direct_upload INTEGER NOT NULL DEFAULT 0," +
                "direct_download INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS daily_chains (" +
                "day TEXT NOT NULL," +
                "chain TEXT NOT NULL," +
                "upload INTEGER NOT NULL DEFAULT 0," +
                "download INTEGER NOT NULL DEFAULT 0," +
                "PRIMARY KEY (day, chain))");
        db.execSQL("CREATE TABLE IF NOT EXISTS daily_hosts (" +
                "day TEXT NOT NULL," +
                "host TEXT NOT NULL," +
                "upload INTEGER NOT NULL DEFAULT 0," +
                "download INTEGER NOT NULL DEFAULT 0," +
                "PRIMARY KEY (day, host))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future migrations
    }

    public void setRunningState(boolean isRunning) {
        synchronized (lock) {
            this.running = isRunning;
            if (!isRunning) {
                this.connected = false;
                this.liveUpBps = 0.0;
                this.liveDownBps = 0.0;
                this.hasBaseline = false;
                this.activeConns.clear();
            }
        }
    }

    public void setError(String msg) {
        synchronized (lock) {
            this.connected = false;
            this.lastError = msg == null ? "连接失败" : msg;
            this.liveUpBps = 0.0;
            this.liveDownBps = 0.0;
        }
    }

    private static String todayString() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static String dateOffsetString(int deltaDays) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, deltaDays);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    public void ingestSnapshot(JSONObject payload) {
        long nowMs = System.currentTimeMillis();
        String day = todayString();
        long globalUp = Math.max(0L, payload.optLong("uploadTotal", 0L));
        long globalDown = Math.max(0L, payload.optLong("downloadTotal", 0L));
        JSONArray conns = payload.optJSONArray("connections");
        int connCount = conns == null ? 0 : conns.length();

        synchronized (lock) {
            // First poll: baseline currently active connections so we don't double-count history on reopen
            if (!hasBaseline) {
                Map<String, long[]> baseMap = new HashMap<>();
                if (conns != null) {
                    for (int i = 0; i < conns.length(); i++) {
                        JSONObject c = conns.optJSONObject(i);
                        if (c == null) continue;
                        String cid = c.optString("id", "");
                        if (cid.isEmpty()) continue;
                        baseMap.put(cid, new long[]{
                                Math.max(0L, c.optLong("upload", 0L)),
                                Math.max(0L, c.optLong("download", 0L))
                        });
                    }
                }
                this.activeConns = baseMap;
                this.lastGlobalUp = globalUp;
                this.lastGlobalDown = globalDown;
                this.lastSampleTs = nowMs;
                this.hasBaseline = true;
                this.connected = true;
                this.lastError = "";
                this.liveConnections = connCount;
                this.lastSeenTs = nowMs;
                return;
            }

            boolean restarted = (globalUp < lastGlobalUp) || (globalDown < lastGlobalDown);
            long globalDeltaUp = restarted ? globalUp : (globalUp - lastGlobalUp);
            long globalDeltaDown = restarted ? globalDown : (globalDown - lastGlobalDown);
            if (restarted) {
                activeConns.clear();
            }

            long trackedUp = 0;
            long trackedDown = 0;
            long proxyUp = 0;
            long proxyDown = 0;
            long directUp = 0;
            long directDown = 0;

            Map<String, long[]> chainDeltas = new HashMap<>();
            Map<String, long[]> hostDeltas = new HashMap<>();
            Map<String, long[]> nextActive = new HashMap<>();

            if (conns != null) {
                for (int i = 0; i < conns.length(); i++) {
                    JSONObject c = conns.optJSONObject(i);
                    if (c == null) continue;
                    String cid = c.optString("id", "");
                    if (cid.isEmpty()) continue;
                    long curUp = Math.max(0L, c.optLong("upload", 0L));
                    long curDown = Math.max(0L, c.optLong("download", 0L));

                    long[] prev = activeConns.get(cid);
                    long dUp;
                    long dDown;
                    if (prev == null || restarted) {
                        dUp = curUp;
                        dDown = curDown;
                    } else {
                        dUp = curUp >= prev[0] ? (curUp - prev[0]) : curUp;
                        dDown = curDown >= prev[1] ? (curDown - prev[1]) : curDown;
                    }
                    nextActive.put(cid, new long[]{curUp, curDown});

                    if (dUp == 0 && dDown == 0) continue;

                    JSONArray chains = c.optJSONArray("chains");
                    String chainLabel;
                    boolean isDirect = false;
                    if (chains != null && chains.length() > 0) {
                        String first = chains.optString(0, "");
                        if ("DIRECT".equalsIgnoreCase(first)) {
                            isDirect = true;
                        }
                        StringBuilder sb = new StringBuilder();
                        for (int j = 0; j < chains.length(); j++) {
                            if (j > 0) sb.append(" → ");
                            sb.append(chains.optString(j, "UNKNOWN"));
                        }
                        chainLabel = sb.toString();
                    } else {
                        chainLabel = "UNKNOWN";
                    }

                    JSONObject meta = c.optJSONObject("metadata");
                    String host = "unknown";
                    if (meta != null) {
                        String h = meta.optString("host", "");
                        if (h.isEmpty()) {
                            h = meta.optString("destinationIP", "unknown");
                        }
                        if (!h.isEmpty()) {
                            host = h;
                        }
                    }

                    trackedUp += dUp;
                    trackedDown += dDown;
                    if (isDirect) {
                        directUp += dUp;
                        directDown += dDown;
                    } else {
                        proxyUp += dUp;
                        proxyDown += dDown;
                    }
                    addDelta(chainDeltas, chainLabel, dUp, dDown);
                    addDelta(hostDeltas, host, dUp, dDown);
                }
            }

            // Reconcile against Mihomo's global counter so sub-second connections are never missed
            long totalUp = Math.max(globalDeltaUp, trackedUp);
            long totalDown = Math.max(globalDeltaDown, trackedDown);
            long remUp = Math.max(0L, totalUp - trackedUp);
            long remDown = Math.max(0L, totalDown - trackedDown);
            if (remUp > 0 || remDown > 0) {
                addDelta(chainDeltas, "(短连接/未捕获)", remUp, remDown);
                proxyUp += remUp;
                proxyDown += remDown;
            }

            double elapsedSec = Math.max(0.5, (nowMs - lastSampleTs) / 1000.0);
            this.activeConns = nextActive;
            this.lastGlobalUp = globalUp;
            this.lastGlobalDown = globalDown;
            this.lastSampleTs = nowMs;
            this.connected = true;
            this.lastError = "";
            this.liveConnections = connCount;
            this.liveUpBps = totalUp / elapsedSec;
            this.liveDownBps = totalDown / elapsedSec;
            this.lastSeenTs = nowMs;

            if (totalUp > 0 || totalDown > 0) {
                SQLiteDatabase db = getWritableDatabase();
                db.beginTransaction();
                try {
                    db.execSQL("INSERT OR IGNORE INTO daily_totals(day, upload, download, proxy_upload, proxy_download, direct_upload, direct_download) " +
                                    "VALUES (?, 0, 0, 0, 0, 0, 0)",
                            new Object[]{day});
                    db.execSQL("UPDATE daily_totals SET " +
                                    "upload = upload + ?, download = download + ?, " +
                                    "proxy_upload = proxy_upload + ?, proxy_download = proxy_download + ?, " +
                                    "direct_upload = direct_upload + ?, direct_download = direct_download + ? " +
                                    "WHERE day = ?",
                            new Object[]{totalUp, totalDown, proxyUp, proxyDown, directUp, directDown, day});

                    for (Map.Entry<String, long[]> e : chainDeltas.entrySet()) {
                        long[] v = e.getValue();
                        db.execSQL("INSERT OR IGNORE INTO daily_chains(day, chain, upload, download) VALUES (?, ?, 0, 0)",
                                new Object[]{day, e.getKey()});
                        db.execSQL("UPDATE daily_chains SET upload = upload + ?, download = download + ? " +
                                        "WHERE day = ? AND chain = ?",
                                new Object[]{v[0], v[1], day, e.getKey()});
                    }
                    for (Map.Entry<String, long[]> e : hostDeltas.entrySet()) {
                        long[] v = e.getValue();
                        db.execSQL("INSERT OR IGNORE INTO daily_hosts(day, host, upload, download) VALUES (?, ?, 0, 0)",
                                new Object[]{day, e.getKey()});
                        db.execSQL("UPDATE daily_hosts SET upload = upload + ?, download = download + ? " +
                                        "WHERE day = ? AND host = ?",
                                new Object[]{v[0], v[1], day, e.getKey()});
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
        }
    }

    private static void addDelta(Map<String, long[]> map, String key, long up, long down) {
        long[] cur = map.get(key);
        if (cur == null) {
            map.put(key, new long[]{up, down});
        } else {
            cur[0] += up;
            cur[1] += down;
        }
    }

    public static final class RankItem {
        public final String label;
        public final long upload;
        public final long download;
        public final long total;

        public RankItem(String label, long upload, long download) {
            this.label = label;
            this.upload = upload;
            this.download = download;
            this.total = upload + download;
        }
    }

    public static final class DailyPoint {
        public final String day;
        public final long proxyTotal;
        public final long directTotal;

        public DailyPoint(String day, long proxyTotal, long directTotal) {
            this.day = day;
            this.proxyTotal = proxyTotal;
            this.directTotal = directTotal;
        }
    }

    public static final class Summary {
        public final boolean running;
        public final boolean connected;
        public final String lastError;
        public final int liveConnections;
        public final double liveUpBps;
        public final double liveDownBps;
        public final long lastSeenTs;

        public final long upload;
        public final long download;
        public final long proxyUpload;
        public final long proxyDownload;
        public final long directUpload;
        public final long directDownload;

        public final long monthProxyTotal;
        public final long todayProxyTotal;

        public final List<RankItem> chains;
        public final List<RankItem> hosts;
        public final List<DailyPoint> daily;

        public Summary(boolean running, boolean connected, String lastError,
                       int liveConnections, double liveUpBps, double liveDownBps, long lastSeenTs,
                       long upload, long download, long proxyUpload, long proxyDownload,
                       long directUpload, long directDownload, long monthProxyTotal, long todayProxyTotal,
                       List<RankItem> chains, List<RankItem> hosts, List<DailyPoint> daily) {
            this.running = running;
            this.connected = connected;
            this.lastError = lastError;
            this.liveConnections = liveConnections;
            this.liveUpBps = liveUpBps;
            this.liveDownBps = liveDownBps;
            this.lastSeenTs = lastSeenTs;
            this.upload = upload;
            this.download = download;
            this.proxyUpload = proxyUpload;
            this.proxyDownload = proxyDownload;
            this.directUpload = directUpload;
            this.directDownload = directDownload;
            this.monthProxyTotal = monthProxyTotal;
            this.todayProxyTotal = todayProxyTotal;
            this.chains = chains;
            this.hosts = hosts;
            this.daily = daily;
        }

        public long getTotal() {
            return upload + download;
        }

        public long getProxyTotal() {
            return proxyUpload + proxyDownload;
        }

        public long getDirectTotal() {
            return directUpload + directDownload;
        }
    }

    public Summary querySummary(String rangeKey) {
        String startDay;
        if ("1d".equals(rangeKey)) {
            startDay = todayString();
        } else if ("7d".equals(rangeKey)) {
            startDay = dateOffsetString(-6);
        } else if ("all".equals(rangeKey)) {
            startDay = "0000-01-01";
        } else {
            startDay = dateOffsetString(-29);
        }

        String chartStart = dateOffsetString(-29);
        String monthStart = todayString().substring(0, 8) + "01";
        String today = todayString();

        synchronized (lock) {
            SQLiteDatabase db = getReadableDatabase();

            long up = 0, down = 0, pUp = 0, pDown = 0, dUp = 0, dDown = 0;
            try (Cursor c = db.rawQuery(
                    "SELECT COALESCE(SUM(upload),0), COALESCE(SUM(download),0), " +
                            "COALESCE(SUM(proxy_upload),0), COALESCE(SUM(proxy_download),0), " +
                            "COALESCE(SUM(direct_upload),0), COALESCE(SUM(direct_download),0) " +
                            "FROM daily_totals WHERE day >= ?",
                    new String[]{startDay})) {
                if (c.moveToFirst()) {
                    up = c.getLong(0);
                    down = c.getLong(1);
                    pUp = c.getLong(2);
                    pDown = c.getLong(3);
                    dUp = c.getLong(4);
                    dDown = c.getLong(5);
                }
            }

            long monthProxy = 0;
            try (Cursor c = db.rawQuery(
                    "SELECT COALESCE(SUM(proxy_upload + proxy_download), 0) FROM daily_totals WHERE day >= ?",
                    new String[]{monthStart})) {
                if (c.moveToFirst()) monthProxy = c.getLong(0);
            }

            long todayProxy = 0;
            try (Cursor c = db.rawQuery(
                    "SELECT COALESCE(SUM(proxy_upload + proxy_download), 0) FROM daily_totals WHERE day = ?",
                    new String[]{today})) {
                if (c.moveToFirst()) todayProxy = c.getLong(0);
            }

            List<RankItem> chains = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT chain, SUM(upload) AS u, SUM(download) AS d FROM daily_chains " +
                            "WHERE day >= ? GROUP BY chain ORDER BY (SUM(upload) + SUM(download)) DESC LIMIT 20",
                    new String[]{startDay})) {
                while (c.moveToNext()) {
                    chains.add(new RankItem(c.getString(0), c.getLong(1), c.getLong(2)));
                }
            }

            List<RankItem> hosts = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT host, SUM(upload) AS u, SUM(download) AS d FROM daily_hosts " +
                            "WHERE day >= ? GROUP BY host ORDER BY (SUM(upload) + SUM(download)) DESC LIMIT 20",
                    new String[]{startDay})) {
                while (c.moveToNext()) {
                    hosts.add(new RankItem(c.getString(0), c.getLong(1), c.getLong(2)));
                }
            }

            Map<String, long[]> dailyMap = new HashMap<>();
            try (Cursor c = db.rawQuery(
                    "SELECT day, proxy_upload + proxy_download, direct_upload + direct_download " +
                            "FROM daily_totals WHERE day >= ?",
                    new String[]{chartStart})) {
                while (c.moveToNext()) {
                    dailyMap.put(c.getString(0), new long[]{c.getLong(1), c.getLong(2)});
                }
            }

            List<DailyPoint> daily = new ArrayList<>(30);
            for (int i = -29; i <= 0; i++) {
                String d = dateOffsetString(i);
                long[] vals = dailyMap.get(d);
                daily.add(new DailyPoint(d, vals == null ? 0L : vals[0], vals == null ? 0L : vals[1]));
            }

            return new Summary(
                    running, connected, lastError,
                    liveConnections, liveUpBps, liveDownBps, lastSeenTs,
                    up, down, pUp, pDown, dUp, dDown,
                    monthProxy, todayProxy,
                    chains, hosts, daily
            );
        }
    }

    public void resetAll() {
        synchronized (lock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete("daily_totals", null, null);
                db.delete("daily_chains", null, null);
                db.delete("daily_hosts", null, null);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            hasBaseline = false;
            lastGlobalUp = 0;
            lastGlobalDown = 0;
            activeConns.clear();
        }
    }
}
