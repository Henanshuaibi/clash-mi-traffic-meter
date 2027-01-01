package com.clashmi.trafficmeter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONObject;

public final class TrafficMonitorService extends Service {
    public static final String CHANNEL_ID = "clash_mi_traffic_monitor";
    public static final int NOTIF_ID = 1001;
    public static final String ACTION_START = "com.clashmi.trafficmeter.ACTION_START";
    public static final String ACTION_STOP = "com.clashmi.trafficmeter.ACTION_STOP";

    private volatile boolean workerActive = false;
    private Thread workerThread;
    private AppConfig config;
    private TrafficDbHelper db;
    private NotificationManager notifManager;
    private long lastNotifUpdateMs = 0;

    public static void startService(Context context) {
        Intent intent = new Intent(context, TrafficMonitorService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopService(Context context) {
        Intent intent = new Intent(context, TrafficMonitorService.class);
        intent.setAction(ACTION_STOP);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        config = new AppConfig(this);
        db = TrafficDbHelper.getInstance(this);
        notifManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            config.setShouldRun(false);
            stopWorker();
            db.setRunningState(false);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        config.setShouldRun(true);
        db.setRunningState(true);
        Notification initial = buildNotification("正在连接 Clash Mi...", "等待首次采样");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, initial);
        }
        startWorker();
        return START_STICKY;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notifManager != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription(getString(R.string.notif_channel_desc));
            ch.setShowBadge(false);
            ch.setSound(null, null);
            notifManager.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String title, String content) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, TrafficMonitorService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        return b.setSmallIcon(R.drawable.ic_stat_traffic)
                .setContentTitle(title)
                .setContentText(content)
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "停止监控", stopPi).build())
                .build();
    }

    private synchronized void startWorker() {
        if (workerActive && workerThread != null && workerThread.isAlive()) {
            return;
        }
        workerActive = true;
        workerThread = new Thread(this::pollLoop, "ClashMiPollThread");
        workerThread.start();
    }

    private synchronized void stopWorker() {
        workerActive = false;
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
    }

    private void pollLoop() {
        while (workerActive) {
            try {
                String apiUrl = config.getApiUrl();
                String secret = config.getSecret();
                JSONObject snapshot = ClashApiClient.fetchConnections(apiUrl, secret, 3000);
                db.ingestSnapshot(snapshot);
                maybeUpdateNotification(true, null);
            } catch (Exception e) {
                String msg = e.getMessage();
                if (msg == null || msg.trim().isEmpty()) {
                    msg = e.getClass().getSimpleName();
                }
                db.setError(msg);
                maybeUpdateNotification(false, msg);
            }

            long sleepMs = config.getIntervalSeconds() * 1000L;
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException ignored) {
                if (!workerActive) break;
            }
        }
    }

    private void maybeUpdateNotification(boolean ok, String errMsg) {
        long now = System.currentTimeMillis();
        if (now - lastNotifUpdateMs < 2000 && ok) {
            return;
        }
        lastNotifUpdateMs = now;
        if (notifManager == null) return;

        if (ok) {
            TrafficDbHelper.Summary s = db.querySummary("1d");
            String title = "今日代理 " + AppConfig.formatBytes(s.todayProxyTotal)
                    + "  |  本月 " + AppConfig.formatBytes(s.monthProxyTotal);
            String body = "↓ " + AppConfig.formatRate(s.liveDownBps)
                    + "  ↑ " + AppConfig.formatRate(s.liveUpBps)
                    + "  ·  " + s.liveConnections + " 连接";
            notifManager.notify(NOTIF_ID, buildNotification(title, body));
        } else {
            notifManager.notify(NOTIF_ID, buildNotification("等待 Clash Mi 连接", errMsg == null ? "请确认 Clash Mi 已启动" : errMsg));
        }
    }

    @Override
    public void onDestroy() {
        stopWorker();
        db.setRunningState(false);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
