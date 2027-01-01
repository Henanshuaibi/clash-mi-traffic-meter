package com.clashmi.trafficmeter;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int REQ_NOTIF = 2001;

    private AppConfig config;
    private TrafficDbHelper db;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean autoRefreshActive = false;

    private String selectedRange = "30d";
    private int selectedTab = 0; // 0 = chains, 1 = hosts

    // UI references
    private View statusDot;
    private TextView statusText;
    private Button toggleBtn;
    private TextView bannerText;

    private TextView[] rangeButtons = new TextView[4];
    private final String[] rangeKeys = {"1d", "7d", "30d", "all"};
    private final String[] rangeLabels = {"今日", "近 7 天", "近 30 天", "全部"};

    private TextView heroValue;
    private TextView heroSplit;
    private LinearLayout quotaBox;
    private ProgressBar quotaBar;
    private TextView quotaText;

    private TextView directValue;
    private TextView directSplit;
    private TextView totalValue;
    private TextView totalSplit;
    private TextView speedValue;
    private TextView speedSplit;

    private TextView chartHint;
    private BarChartView barChart;

    private TextView tabChains;
    private TextView tabHosts;
    private LinearLayout rankContainer;

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            if (!autoRefreshActive) return;
            refreshUi();
            uiHandler.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = new AppConfig(this);
        db = TrafficDbHelper.getInstance(this);
        selectedRange = config.getSelectedRange();

        buildUi();
        requestNotifPermissionIfNeeded();

        if (config.shouldRun()) {
            try {
                TrafficMonitorService.startService(this);
            } catch (Exception ignored) {
                // User can tap start button manually
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoRefreshActive = true;
        refreshUi();
        uiHandler.removeCallbacks(refreshTask);
        uiHandler.postDelayed(refreshTask, 1200);
    }

    @Override
    protected void onPause() {
        autoRefreshActive = false;
        uiHandler.removeCallbacks(refreshTask);
        super.onPause();
    }

    private void requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            }
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable roundBg(int fillColor, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            d.setStroke(dp(strokeDp), strokeColor);
        }
        return d;
    }

    private GradientDrawable gradientCard(int startColor, int endColor, float radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{startColor, endColor}
        );
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), strokeColor);
        return d;
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B1220"));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(24));

        // Handle edge-to-edge / system bar insets cleanly on Android 15+
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            root.setPadding(dp(16), top + dp(12), dp(16), bottom + dp(24));
            return insets;
        });

        // ---- Header ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(makeText("Clash Mi 流量统计", 20, Color.parseColor("#F1F5F9"), true));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(4);
        statusRow.setLayoutParams(srLp);

        statusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.rightMargin = dp(6);
        statusDot.setLayoutParams(dotLp);
        statusDot.setBackground(roundBg(Color.parseColor("#F59E0B"), 4, 0, 0));

        statusText = makeText("正在初始化...", 12, Color.parseColor("#94A3B8"), false);
        statusRow.addView(statusDot);
        statusRow.addView(statusText);
        titleCol.addView(statusRow);

        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView settingsBtn = makeText("设置", 13, Color.parseColor("#E2E8F0"), true);
        settingsBtn.setBackground(roundBg(Color.parseColor("#1E293B"), 10, Color.parseColor("#334155"), 1));
        settingsBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        settingsBtn.setOnClickListener(v -> showSettingsDialog());
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.rightMargin = dp(8);
        header.addView(settingsBtn, sbLp);

        toggleBtn = new Button(this);
        toggleBtn.setAllCaps(false);
        toggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        toggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
        toggleBtn.setTextColor(Color.parseColor("#0B1220"));
        toggleBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        toggleBtn.setMinHeight(0);
        toggleBtn.setMinimumHeight(0);
        toggleBtn.setMinWidth(0);
        toggleBtn.setMinimumWidth(0);
        toggleBtn.setOnClickListener(v -> onToggleService());
        header.addView(toggleBtn);
        root.addView(header);

        // ---- Warning / Error Banner ----
        bannerText = makeText("", 12.5f, Color.parseColor("#FCA5A5"), false);
        bannerText.setBackground(roundBg(Color.parseColor("#450A0A"), 12, Color.parseColor("#7F1D1D"), 1));
        bannerText.setPadding(dp(12), dp(10), dp(12), dp(10));
        bannerText.setVisibility(View.GONE);
        LinearLayout.LayoutParams banLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        banLp.topMargin = dp(12);
        root.addView(bannerText, banLp);

        // ---- Range pills ----
        LinearLayout rangeRow = new LinearLayout(this);
        rangeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rrLp.topMargin = dp(14);
        rangeRow.setLayoutParams(rrLp);

        for (int i = 0; i < rangeKeys.length; i++) {
            final int idx = i;
            TextView pill = makeText(rangeLabels[i], 13, Color.parseColor("#94A3B8"), true);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(8), dp(8), dp(8), dp(8));
            pill.setOnClickListener(v -> {
                selectedRange = rangeKeys[idx];
                config.setSelectedRange(selectedRange);
                updateRangeStyle();
                refreshUi();
            });
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) pLp.leftMargin = dp(8);
            rangeButtons[i] = pill;
            rangeRow.addView(pill, pLp);
        }
        root.addView(rangeRow);
        updateRangeStyle();

        // ---- Hero Card (Proxy Traffic) ----
        LinearLayout heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setBackground(gradientCard(
                Color.parseColor("#132645"), Color.parseColor("#0F1D33"), 16, Color.parseColor("#254A7C")));
        heroCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams hcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hcLp.topMargin = dp(14);
        root.addView(heroCard, hcLp);

        heroCard.addView(makeText("代理总流量（不含 DIRECT）", 12.5f, Color.parseColor("#93C5FD"), false));
        heroValue = makeText("0 B", 32, Color.parseColor("#F8FAFC"), true);
        LinearLayout.LayoutParams hvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hvLp.topMargin = dp(4);
        heroCard.addView(heroValue, hvLp);

        heroSplit = makeText("↑ 0 B  ·  ↓ 0 B", 13, Color.parseColor("#CBD5E1"), false);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.topMargin = dp(4);
        heroCard.addView(heroSplit, hsLp);

        quotaBox = new LinearLayout(this);
        quotaBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qbLp.topMargin = dp(12);
        quotaBox.setLayoutParams(qbLp);
        quotaBox.setVisibility(View.GONE);

        quotaBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        quotaBar.setMax(1000);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        quotaBox.addView(quotaBar, barLp);

        quotaText = makeText("", 11.5f, Color.parseColor("#93C5FD"), false);
        LinearLayout.LayoutParams qtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtLp.topMargin = dp(5);
        quotaBox.addView(quotaText, qtLp);
        heroCard.addView(quotaBox);

        // ---- Secondary Metrics Row ----
        LinearLayout metricRow = new LinearLayout(this);
        metricRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = dp(12);
        root.addView(metricRow, mrLp);

        TextView[] directRefs = addSmallMetricCard(metricRow, "直连流量 (DIRECT)", 0);
        directValue = directRefs[0];
        directSplit = directRefs[1];

        TextView[] totalRefs = addSmallMetricCard(metricRow, "全部总计", dp(10));
        totalValue = totalRefs[0];
        totalSplit = totalRefs[1];

        // ---- Live Speed Card ----
        LinearLayout speedCard = new LinearLayout(this);
        speedCard.setOrientation(LinearLayout.HORIZONTAL);
        speedCard.setGravity(Gravity.CENTER_VERTICAL);
        speedCard.setBackground(roundBg(Color.parseColor("#131E32"), 14, Color.parseColor("#243248"), 1));
        speedCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = dp(10);
        root.addView(speedCard, scLp);

        LinearLayout spLeft = new LinearLayout(this);
        spLeft.setOrientation(LinearLayout.VERTICAL);
        spLeft.addView(makeText("实时速率", 12, Color.parseColor("#94A3B8"), false));
        speedValue = makeText("0 B/s", 19, Color.parseColor("#4ADE80"), true);
        spLeft.addView(speedValue);
        speedCard.addView(spLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        speedSplit = makeText("↓ 0 B/s  ↑ 0 B/s\n0 活跃连接", 12, Color.parseColor("#94A3B8"), false);
        speedSplit.setGravity(Gravity.END);
        speedCard.addView(speedSplit);

        // ---- 30-day Chart Card ----
        LinearLayout chartCard = new LinearLayout(this);
        chartCard.setOrientation(LinearLayout.VERTICAL);
        chartCard.setBackground(roundBg(Color.parseColor("#131E32"), 14, Color.parseColor("#243248"), 1));
        chartCard.setPadding(dp(14), dp(14), dp(14), dp(12));
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.topMargin = dp(12);
        root.addView(chartCard, ccLp);

        LinearLayout chartTop = new LinearLayout(this);
        chartTop.setOrientation(LinearLayout.HORIZONTAL);
        chartTop.addView(makeText("最近 30 天每日代理流量", 13.5f, Color.parseColor("#E2E8F0"), true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chartHint = makeText("点击柱子看明细", 11.5f, Color.parseColor("#64748B"), false);
        chartTop.addView(chartHint);
        chartCard.addView(chartTop);

        barChart = new BarChartView(this);
        barChart.setOnDaySelectedListener(pt -> chartHint.setText(
                pt.day + "  代理 " + AppConfig.formatBytes(pt.proxyTotal)
                        + " / 直连 " + AppConfig.formatBytes(pt.directTotal)));
        LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(155));
        bcLp.topMargin = dp(8);
        chartCard.addView(barChart, bcLp);

        // ---- Rankings Card (Proxy Chains vs Hosts) ----
        LinearLayout rankCard = new LinearLayout(this);
        rankCard.setOrientation(LinearLayout.VERTICAL);
        rankCard.setBackground(roundBg(Color.parseColor("#131E32"), 14, Color.parseColor("#243248"), 1));
        rankCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams rkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rkLp.topMargin = dp(12);
        root.addView(rankCard, rkLp);

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setBackground(roundBg(Color.parseColor("#0B1220"), 10, Color.parseColor("#243248"), 1));
        tabRow.setPadding(dp(4), dp(4), dp(4), dp(4));

        tabChains = makeText("代理链 / 节点排行", 13, Color.WHITE, true);
        tabChains.setGravity(Gravity.CENTER);
        tabChains.setPadding(dp(8), dp(8), dp(8), dp(8));
        tabChains.setOnClickListener(v -> {
            selectedTab = 0;
            updateTabStyle();
            refreshUi();
        });

        tabHosts = makeText("域名 Top 20", 13, Color.WHITE, true);
        tabHosts.setGravity(Gravity.CENTER);
        tabHosts.setPadding(dp(8), dp(8), dp(8), dp(8));
        tabHosts.setOnClickListener(v -> {
            selectedTab = 1;
            updateTabStyle();
            refreshUi();
        });

        tabRow.addView(tabChains, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabRow.addView(tabHosts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rankCard.addView(tabRow);
        updateTabStyle();

        rankContainer = new LinearLayout(this);
        rankContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rcLp.topMargin = dp(10);
        rankCard.addView(rankContainer, rcLp);

        // ---- Footer Tip ----
        TextView tip = makeText(
                "提示：链式代理会显示完整链路（如 落地节点 → 前置VPS → PROXY）。为防止安卓后台回收导致漏记，请在“设置”中将本应用加入电池优化白名单。",
                11.5f, Color.parseColor("#64748B"), false);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(14);
        root.addView(tip, tipLp);

        scroll.addView(root);
        setContentView(scroll);
    }

    private TextView[] addSmallMetricCard(LinearLayout parent, String title, int leftMarginPx) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundBg(Color.parseColor("#131E32"), 14, Color.parseColor("#243248"), 1));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = leftMarginPx;

        card.addView(makeText(title, 11.5f, Color.parseColor("#94A3B8"), false));
        TextView val = makeText("0 B", 19, Color.parseColor("#F1F5F9"), true);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = dp(3);
        card.addView(val, vLp);

        TextView sub = makeText("↑ 0 B / ↓ 0 B", 11, Color.parseColor("#64748B"), false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(2);
        card.addView(sub, sLp);

        parent.addView(card, lp);
        return new TextView[]{val, sub};
    }

    private void updateRangeStyle() {
        for (int i = 0; i < rangeKeys.length; i++) {
            boolean active = rangeKeys[i].equals(selectedRange);
            rangeButtons[i].setBackground(roundBg(
                    active ? Color.parseColor("#38BDF8") : Color.parseColor("#131E32"),
                    10,
                    active ? Color.parseColor("#38BDF8") : Color.parseColor("#243248"),
                    1));
            rangeButtons[i].setTextColor(active ? Color.parseColor("#0B1220") : Color.parseColor("#94A3B8"));
        }
    }

    private void updateTabStyle() {
        boolean isChain = selectedTab == 0;
        tabChains.setBackground(isChain ? roundBg(Color.parseColor("#1E3A5F"), 8, 0, 0) : null);
        tabChains.setTextColor(isChain ? Color.parseColor("#38BDF8") : Color.parseColor("#94A3B8"));
        tabHosts.setBackground(!isChain ? roundBg(Color.parseColor("#1E3A5F"), 8, 0, 0) : null);
        tabHosts.setTextColor(!isChain ? Color.parseColor("#38BDF8") : Color.parseColor("#94A3B8"));
    }

    private void onToggleService() {
        TrafficDbHelper.Summary s = db.querySummary("1d");
        if (s.running) {
            TrafficMonitorService.stopService(this);
            Toast.makeText(this, "已停止后台流量监控", Toast.LENGTH_SHORT).show();
        } else {
            TrafficMonitorService.startService(this);
            Toast.makeText(this, "已启动后台流量监控", Toast.LENGTH_SHORT).show();
        }
        uiHandler.postDelayed(this::refreshUi, 300);
    }

    private void refreshUi() {
        TrafficDbHelper.Summary s = db.querySummary(selectedRange);

        if (!s.running) {
            statusDot.setBackground(roundBg(Color.parseColor("#64748B"), 4, 0, 0));
            statusText.setText("已停止监控");
            toggleBtn.setText("启动");
            toggleBtn.setBackground(roundBg(Color.parseColor("#22C55E"), 10, 0, 0));
            bannerText.setVisibility(View.GONE);
        } else if (s.connected) {
            statusDot.setBackground(roundBg(Color.parseColor("#22C55E"), 4, 0, 0));
            statusText.setText("已连接 Clash Mi · " + config.getApiUrl().replace("http://", ""));
            toggleBtn.setText("停止");
            toggleBtn.setBackground(roundBg(Color.parseColor("#F59E0B"), 10, 0, 0));
            bannerText.setVisibility(View.GONE);
        } else {
            statusDot.setBackground(roundBg(Color.parseColor("#EF4444"), 4, 0, 0));
            statusText.setText("等待 Clash Mi 连接");
            toggleBtn.setText("停止");
            toggleBtn.setBackground(roundBg(Color.parseColor("#F59E0B"), 10, 0, 0));
            bannerText.setVisibility(View.VISIBLE);
            String err = TextUtils.isEmpty(s.lastError) ? "无法连接 " + config.getApiUrl() : s.lastError;
            bannerText.setText("暂未连上 Clash Mi：" + err + "\n请确认 Clash Mi 已启动且配置开启了 external-controller: 127.0.0.1:9090");
        }

        heroValue.setText(AppConfig.formatBytes(s.getProxyTotal()));
        heroSplit.setText("↑ " + AppConfig.formatBytes(s.proxyUpload) + "  ·  ↓ " + AppConfig.formatBytes(s.proxyDownload));

        float quotaGb = config.getQuotaGb();
        if (quotaGb > 0f) {
            quotaBox.setVisibility(View.VISIBLE);
            double quotaBytes = quotaGb * 1024.0 * 1024.0 * 1024.0;
            double ratio = Math.min(1.0, s.monthProxyTotal / quotaBytes);
            quotaBar.setProgress((int) Math.round(ratio * 1000.0));
            double pct = (s.monthProxyTotal / quotaBytes) * 100.0;
            long remain = Math.max(0L, (long) quotaBytes - s.monthProxyTotal);
            quotaText.setText(String.format(Locale.US, "本月已用 %s / %.0f GB (%.1f%%) · 剩余 %s",
                    AppConfig.formatBytes(s.monthProxyTotal), quotaGb, pct, AppConfig.formatBytes(remain)));
            quotaText.setTextColor(pct >= 90 ? Color.parseColor("#F87171")
                    : pct >= 70 ? Color.parseColor("#FBBF24") : Color.parseColor("#93C5FD"));
        } else {
            quotaBox.setVisibility(View.GONE);
        }

        directValue.setText(AppConfig.formatBytes(s.getDirectTotal()));
        directSplit.setText("↑ " + AppConfig.formatBytes(s.directUpload) + " / ↓ " + AppConfig.formatBytes(s.directDownload));
        totalValue.setText(AppConfig.formatBytes(s.getTotal()));
        totalSplit.setText("↑ " + AppConfig.formatBytes(s.upload) + " / ↓ " + AppConfig.formatBytes(s.download));

        speedValue.setText(AppConfig.formatRate(s.liveUpBps + s.liveDownBps));
        speedSplit.setText("↓ " + AppConfig.formatRate(s.liveDownBps)
                + "  ↑ " + AppConfig.formatRate(s.liveUpBps)
                + "\n" + s.liveConnections + " 活跃连接");

        barChart.setData(s.daily);

        renderRankings(selectedTab == 0 ? s.chains : s.hosts, selectedTab == 0);
    }

    private void renderRankings(List<TrafficDbHelper.RankItem> items, boolean isChainTab) {
        rankContainer.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = makeText("暂无流量记录，启动 Clash Mi 并浏览网页后将自动显示", 12.5f,
                    Color.parseColor("#64748B"), false);
            empty.setPadding(dp(4), dp(14), dp(4), dp(14));
            empty.setGravity(Gravity.CENTER);
            rankContainer.addView(empty);
            return;
        }

        long maxTotal = Math.max(1L, items.get(0).total);
        for (int i = 0; i < items.size(); i++) {
            TrafficDbHelper.RankItem item = items.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView label = makeText(item.label, 12.5f, Color.parseColor("#E2E8F0"), true);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            top.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView total = makeText(AppConfig.formatBytes(item.total), 12.5f, Color.parseColor("#38BDF8"), true);
            total.setPadding(dp(8), 0, 0, 0);
            top.addView(total);
            row.addView(top);

            TextView split = makeText("↑ " + AppConfig.formatBytes(item.upload) + "  ·  ↓ " + AppConfig.formatBytes(item.download),
                    11, Color.parseColor("#64748B"), false);
            LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            spLp.topMargin = dp(2);
            row.addView(split, spLp);

            // Thin proportion bar
            FrameLayout track = new FrameLayout(this);
            track.setBackground(roundBg(Color.parseColor("#0B1220"), 3, 0, 0));
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
            trLp.topMargin = dp(5);

            View fill = new View(this);
            int barColor = isChainTab
                    ? (item.label.equalsIgnoreCase("DIRECT") ? Color.parseColor("#64748B")
                    : item.label.startsWith("(") ? Color.parseColor("#F59E0B")
                    : Color.parseColor("#38BDF8"))
                    : Color.parseColor("#22C55E");
            fill.setBackground(roundBg(barColor, 3, 0, 0));

            LinearLayout barSplit = new LinearLayout(this);
            barSplit.setOrientation(LinearLayout.HORIZONTAL);
            float weight = Math.max(0.02f, (float) item.total / (float) maxTotal);
            barSplit.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight));
            barSplit.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - weight));
            track.addView(barSplit, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            row.addView(track, trLp);

            rankContainer.addView(row);

            if (i < items.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(Color.parseColor("#1E293B"));
                rankContainer.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
    }

    private void showSettingsDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));

        box.addView(makeText("Clash Mi External Controller 地址", 12, Color.parseColor("#64748B"), true));
        EditText apiInput = new EditText(this);
        apiInput.setSingleLine(true);
        apiInput.setHint("http://127.0.0.1:9090");
        apiInput.setText(config.getApiUrl());
        box.addView(apiInput);

        box.addView(makeText("API Secret（未设置留空）", 12, Color.parseColor("#64748B"), true));
        EditText secretInput = new EditText(this);
        secretInput.setSingleLine(true);
        secretInput.setHint("可选");
        secretInput.setText(config.getSecret());
        box.addView(secretInput);

        box.addView(makeText("采集间隔（秒，建议 1–2）", 12, Color.parseColor("#64748B"), true));
        EditText intervalInput = new EditText(this);
        intervalInput.setSingleLine(true);
        intervalInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        intervalInput.setText(String.valueOf(config.getIntervalSeconds()));
        box.addView(intervalInput);

        box.addView(makeText("本月流量配额提醒（GB，填 0 不显示进度条）", 12, Color.parseColor("#64748B"), true));
        EditText quotaInput = new EditText(this);
        quotaInput.setSingleLine(true);
        quotaInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        quotaInput.setText(config.getQuotaGb() > 0 ? String.valueOf(config.getQuotaGb()) : "0");
        box.addView(quotaInput);

        CheckBox autoStartCb = new CheckBox(this);
        autoStartCb.setText("开机自动恢复后台统计");
        autoStartCb.setChecked(config.isAutoStart());
        box.addView(autoStartCb);

        Button testBtn = new Button(this);
        testBtn.setAllCaps(false);
        testBtn.setText("测试连接 Clash Mi");
        testBtn.setOnClickListener(v -> {
            String url = apiInput.getText().toString().trim();
            String sec = secretInput.getText().toString().trim();
            testBtn.setEnabled(false);
            testBtn.setText("测试中...");
            new Thread(() -> {
                ClashApiClient.TestResult res = ClashApiClient.testConnection(url, sec);
                uiHandler.post(() -> {
                    testBtn.setEnabled(true);
                    testBtn.setText("测试连接 Clash Mi");
                    new AlertDialog.Builder(this)
                            .setTitle(res.ok ? "连接成功" : "连接失败")
                            .setMessage(res.message)
                            .setPositiveButton("知道了", null)
                            .show();
                });
            }).start();
        });
        box.addView(testBtn);

        Button batteryBtn = new Button(this);
        batteryBtn.setAllCaps(false);
        batteryBtn.setText("加入电池优化白名单（防杀后台）");
        batteryBtn.setOnClickListener(v -> requestIgnoreBatteryOptimization());
        box.addView(batteryBtn);

        Button resetBtn = new Button(this);
        resetBtn.setAllCaps(false);
        resetBtn.setText("清零全部历史统计");
        resetBtn.setTextColor(Color.parseColor("#EF4444"));
        resetBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("确认清零？")
                .setMessage("这将永久清空本机 SQLite 中的全部历史流量记录，无法恢复。")
                .setPositiveButton("确定清零", (d, w) -> {
                    db.resetAll();
                    refreshUi();
                    Toast.makeText(this, "历史记录已清零", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show());
        box.addView(resetBtn);

        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("监控设置")
                .setView(sv)
                .setPositiveButton("保存", (dialog, which) -> {
                    config.setApiUrl(apiInput.getText().toString());
                    config.setSecret(secretInput.getText().toString());
                    try {
                        config.setIntervalSeconds(Integer.parseInt(intervalInput.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {
                    }
                    try {
                        config.setQuotaGb(Float.parseFloat(quotaInput.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {
                    }
                    config.setAutoStart(autoStartCb.isChecked());
                    Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
                    refreshUi();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestIgnoreBatteryOptimization() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "已在电池优化白名单中", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "请在系统设置 -> 电池优化中手动允许本应用后台运行", Toast.LENGTH_LONG).show();
            }
        }
    }
}
