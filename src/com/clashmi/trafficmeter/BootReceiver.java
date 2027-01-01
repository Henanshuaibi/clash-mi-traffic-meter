package com.clashmi.trafficmeter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            AppConfig config = new AppConfig(context);
            if (config.isAutoStart() && config.shouldRun()) {
                try {
                    TrafficMonitorService.startService(context);
                } catch (Exception ignored) {
                    // Android 12+ may restrict background FGS start in rare OEM states; user can launch manually
                }
            }
        }
    }
}
