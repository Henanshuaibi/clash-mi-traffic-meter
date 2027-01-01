package com.clashmi.trafficmeter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.Collections;
import java.util.List;

public final class BarChartView extends View {
    public interface OnDaySelectedListener {
        void onDaySelected(TrafficDbHelper.DailyPoint point);
    }

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private List<TrafficDbHelper.DailyPoint> data = Collections.emptyList();
    private int selectedIndex = -1;
    private OnDaySelectedListener listener;

    public BarChartView(Context context) {
        super(context);
        gridPaint.setColor(Color.parseColor("#1E293B"));
        gridPaint.setStrokeWidth(dp(1));

        labelPaint.setColor(Color.parseColor("#64748B"));
        labelPaint.setTextSize(dp(10));
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setOnDaySelectedListener(OnDaySelectedListener listener) {
        this.listener = listener;
    }

    public void setData(List<TrafficDbHelper.DailyPoint> points) {
        this.data = points == null ? Collections.emptyList() : points;
        if (selectedIndex >= this.data.size()) {
            selectedIndex = -1;
        }
        invalidate();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (data.isEmpty()) return;

        float w = getWidth();
        float h = getHeight();
        float padTop = dp(10);
        float padBottom = dp(22);
        float padX = dp(4);
        float chartH = h - padTop - padBottom;
        if (chartH <= 0) return;

        long maxVal = 1L;
        for (TrafficDbHelper.DailyPoint p : data) {
            if (p.proxyTotal > maxVal) maxVal = p.proxyTotal;
        }

        // Subtle horizontal guide lines
        canvas.drawLine(padX, padTop, w - padX, padTop, gridPaint);
        canvas.drawLine(padX, padTop + chartH * 0.5f, w - padX, padTop + chartH * 0.5f, gridPaint);
        canvas.drawLine(padX, padTop + chartH, w - padX, padTop + chartH, gridPaint);

        int count = data.size();
        float slotW = (w - padX * 2f) / count;
        float gap = Math.max(dp(2), slotW * 0.25f);
        float barW = Math.max(dp(2), slotW - gap);
        float radius = dp(3);

        for (int i = 0; i < count; i++) {
            TrafficDbHelper.DailyPoint p = data.get(i);
            float ratio = (float) p.proxyTotal / (float) maxVal;
            float barH = Math.max(dp(2.5f), ratio * chartH);
            float left = padX + i * slotW + gap * 0.5f;
            float right = left + barW;
            float bottom = padTop + chartH;
            float top = bottom - barH;

            if (i == selectedIndex) {
                barPaint.setColor(Color.parseColor("#F59E0B"));
            } else if (i == count - 1) {
                barPaint.setColor(Color.parseColor("#22C55E"));
            } else if (p.proxyTotal == 0) {
                barPaint.setColor(Color.parseColor("#1E293B"));
            } else {
                barPaint.setColor(Color.parseColor("#38BDF8"));
            }

            rect.set(left, top, right, bottom);
            canvas.drawRoundRect(rect, radius, radius, barPaint);

            if (i == 0 || i == count - 1 || i % 7 == 0) {
                String lbl = p.day.length() >= 10 ? p.day.substring(5) : p.day;
                canvas.drawText(lbl, (left + right) * 0.5f, h - dp(5), labelPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && !data.isEmpty()) {
            float padX = dp(4);
            float usableW = getWidth() - padX * 2f;
            if (usableW > 0) {
                int idx = (int) (((event.getX() - padX) / usableW) * data.size());
                if (idx >= 0 && idx < data.size()) {
                    selectedIndex = idx;
                    invalidate();
                    if (listener != null) {
                        listener.onDaySelected(data.get(idx));
                    }
                    return true;
                }
            }
        }
        return true;
    }
}
