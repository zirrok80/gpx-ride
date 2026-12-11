package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongFunction;

final class DistributionChart extends FrameLayout {
    private static final String CHART_ORIGIN = "https://appassets.androidplatform.net/charts/";
    private static final String CHART_PAGE = CHART_ORIGIN + "index.html";
    private static final Map<String, String> CHART_ASSETS = Map.of(
        "index.html", "text/html", "distribution.js", "text/javascript", "echarts.common.min.js", "text/javascript");
    private static final int POWER_ACCENT = 0xff67e4d0;
    private static final int HEART_RATE_ACCENT = 0xffff909f;
    private static final int DETAIL_BACKGROUND = 0xff191919;
    private static final int HEIGHT_DP = 224;
    private static final int COMPACT_HEIGHT_DP = 176;

    private record Band(int lower, int color) {}
    private interface Ranges { long timeBetween(int from, int to); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Band> bands;
    private final String unit;
    private final long[] bars;
    private final int start, end, barSize, tickSize, defaultAccent;
    private final long tickTime, maxTime;
    private final LongFunction<String> formatTime;
    private final GestureDetector gestures;
    private final float density;
    private final float labelSize;
    private final LinearLayout details;
    private final TextView rangeLabel, timeAndShare;
    private List<Integer> ticks = List.of();
    private int selected;
    private float left, right, top, bottom;
    private WebView webChart;
    private boolean chartLoaded, chartRendered, webChartUnavailable;
    private int chartRevision;

    static DistributionChart power(Context context, PowerDistribution distribution, PowerZones zones,
                                   LongFunction<String> formatTime) {
        List<Band> bands = new ArrayList<>();
        if (zones != null) {
            for (int i = 0; i < zones.count(); i++) bands.add(new Band(zones.lower(i), PowerZones.zone(zones.count(), i).color()));
        }
        int bin = PowerDistribution.BIN_WATTS;
        return new DistributionChart(context, 0, distribution.bins() * bin, bin, 50, "W", POWER_ACCENT,
            "Leistungsverteilung nach Watt", bands, (from, to) -> distribution.timeInBins(from / bin, to / bin), formatTime);
    }

    static DistributionChart heartRate(Context context, HeartRateDistribution distribution, HeartRateZones zones,
                                       LongFunction<String> formatTime) {
        List<Band> bands = new ArrayList<>();
        if (zones != null) {
            for (int i = 0; i < HeartRateZones.ZONES.size(); i++) {
                bands.add(new Band(zones.lower(i), HeartRateZones.ZONES.get(i).color()));
            }
        }
        int from = distribution.minimum() / 5 * 5;
        return new DistributionChart(context, from, distribution.maximum() + 1, 5, 10, "bpm", HEART_RATE_ACCENT,
            "Herzfrequenzverteilung nach Schlägen pro Minute", bands, distribution::timeBetween, formatTime);
    }

    private DistributionChart(Context context, int start, int upper, int binSize, int tickSize, String unit, int defaultAccent,
                              String description, List<Band> bands, Ranges ranges, LongFunction<String> formatTime) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        labelSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics());
        this.bands = bands;
        this.unit = unit;
        this.tickSize = tickSize;
        this.defaultAccent = defaultAccent;
        this.formatTime = formatTime;
        setWillNotDraw(false);
        setFocusable(true);
        setContentDescription(description);

        int first = start, last = start + (upper - start + binSize - 1) / binSize * binSize;
        while (first + binSize < last && ranges.timeBetween(first, first + binSize) == 0) first += binSize;
        while (last - binSize > first && ranges.timeBetween(last - binSize, last) == 0) last -= binSize;
        int observedBins = (last - first) / binSize;
        first = Math.max(0, first - Math.max(0, (5 - observedBins) / 2) * binSize);
        last = Math.max(last, first + 4 * binSize);
        int group = 1;
        while (last - first > group * binSize * 24) group *= 2;
        barSize = group * binSize;
        this.start = first / barSize * barSize;
        end = (last + barSize - 1) / barSize * barSize;
        bars = new long[(end - this.start) / barSize];
        for (int i = 0; i < bars.length; i++) {
            bars[i] = ranges.timeBetween(lower(i), lower(i) + barSize);
            if (bars[i] > bars[selected]) selected = i;
        }
        tickTime = timeStep(bars[selected]);
        maxTime = Math.max(tickTime, Math.round(bars[selected] * 1.06));

        details = new LinearLayout(context);
        details.setOrientation(LinearLayout.HORIZONTAL);
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setPadding(dp(10), dp(7), dp(10), dp(7));
        details.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        details.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        var detailBackground = new GradientDrawable();
        detailBackground.setColor(DETAIL_BACKGROUND);
        detailBackground.setCornerRadius(dp(9));
        details.setBackground(detailBackground);
        rangeLabel = detailLine(16, Gravity.START);
        timeAndShare = detailLine(13, Gravity.END);
        timeAndShare.setTextColor(RideColors.INK);
        timeAndShare.setPaddingRelative(dp(8), 0, 0, 0);
        addView(details, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP));
        updateDetails();

        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent event) {
                if (right <= left || event.getX() < left || event.getX() >= right
                    || event.getY() < top || event.getY() > bottom) return false;
                select((int) ((event.getX() - left) * bars.length / (right - left)));
                performClick();
                return true;
            }
        });
    }

    private int lower(int bar) { return start + bar * barSize; }

    private TextView detailLine(int sp, int gravity) {
        var line = new TextView(getContext());
        line.setTextSize(sp);
        line.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        line.setGravity(gravity);
        line.setFontFeatureSettings("tnum");
        line.setIncludeFontPadding(false);
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        details.addView(line, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        return line;
    }

    private int accent(int bar) {
        int color = defaultAccent;
        double center = lower(bar) + barSize / 2.0;
        for (Band band : bands) {
            if (band.lower() > center) break;
            color = band.color();
        }
        return color;
    }

    private void updateDetails() {
        String label = lower(selected) + "–" + (lower(selected) + barSize - 1) + " " + unit;
        String summary = formatTime.apply(bars[selected]);
        rangeLabel.setText(label);
        rangeLabel.setTextColor(accent(selected));
        timeAndShare.setText(summary);
        details.setContentDescription(label + ", " + summary);
    }

    private int dp(int value) { return Math.round(value * density); }

    private static int withAlpha(int color, int alpha) { return color & 0x00ffffff | alpha << 24; }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        // Keep taps, keyboard navigation and the result pager with the Android view.
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int step = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            select(Math.max(0, Math.min(bars.length - 1, selected + step)));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setScrollable(bars.length > 1);
        if (selected > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (selected + 1 < bars.length) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && selected + 1 < bars.length) {
            select(selected + 1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && selected > 0) {
            select(selected - 1);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    private void select(int bar) {
        if (selected == bar) return;
        selected = bar;
        updateDetails();
        if (chartLoaded) webChart.evaluateJavascript("window.selectDistributionBar?.(" + selected + ")", null);
        invalidate();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible && webChart == null && !webChartUnavailable) openWebChart();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        closeWebChart();
    }

    private void openWebChart() {
        try {
            var view = new WebView(getContext());
            webChart = view;
            view.setBackgroundColor(Color.TRANSPARENT);
            view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            view.setFocusable(false);
            view.setHorizontalScrollBarEnabled(false);
            view.setVerticalScrollBarEnabled(false);
            var settings = view.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setBlockNetworkLoads(true);
            view.setWebViewClient(new ChartClient());
            addView(view, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            view.loadUrl(CHART_PAGE);
        } catch (RuntimeException e) {
            Log.w("GPXRide", "ECharts view unavailable", e);
            webChartUnavailable = true;
            closeWebChart();
        }
    }

    private void closeWebChart() {
        WebView view = webChart;
        webChart = null;
        chartLoaded = false;
        chartRendered = false;
        if (view == null) return;
        removeView(view);
        view.destroy();
        invalidate();
    }

    private final class ChartClient extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            String file = url.startsWith(CHART_ORIGIN) ? url.substring(CHART_ORIGIN.length()) : "";
            String type = CHART_ASSETS.get(file);
            if (type != null && "GET".equals(request.getMethod())) {
                try {
                    return new WebResourceResponse(type, "UTF-8", getContext().getAssets().open("charts/" + file));
                } catch (IOException e) {
                    Log.w("GPXRide", "Missing chart asset " + file, e);
                }
            }
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", Map.of(), new ByteArrayInputStream(new byte[0]));
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (view != webChart || !CHART_PAGE.equals(url)) return;
            chartLoaded = true;
            renderWebChart();
        }

        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (view == webChart) {
                webChartUnavailable = true;
                closeWebChart();
            }
            return true;
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int screenHeight = getResources().getConfiguration().screenHeightDp;
        int height = screenHeight > 0 && screenHeight < 500 ? COMPACT_HEIGHT_DP : HEIGHT_DP;
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(resolveSize(dp(height), heightSpec), MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        float plotTop = details.getBottom() + dp(11);
        if (!changed && top == plotTop) return;
        paint.setTextSize(labelSize);
        left = (float) Math.ceil(paint.measureText(timeLabel(maxTime))) + dp(7);
        right = getWidth() - dp(3);
        top = plotTop;
        bottom = getHeight() - labelSize - dp(13);
        ticks = horizontalTicks();
        renderWebChart();
    }

    private List<Integer> horizontalTicks() {
        float minSpace = paint.measureText(String.valueOf(end)) + dp(18);
        int step = tickSize;
        while ((end - start) / (float) step > Math.max(1, (right - left) / minSpace)) step *= 2;

        List<Integer> values = new ArrayList<>();
        values.add(start);
        float firstLabelEnd = left + paint.measureText(String.valueOf(start)) + dp(9);
        float lastLabelStart = right - paint.measureText(end + " " + unit) - dp(9);
        for (int value = (start / step + 1) * step; value < end; value += step) {
            float center = x(value);
            float halfLabel = paint.measureText(String.valueOf(value)) / 2;
            if (center - halfLabel >= firstLabelEnd && center + halfLabel <= lastLabelStart) values.add(value);
        }
        values.add(end);
        return values;
    }

    private void renderWebChart() {
        if (!chartLoaded || right <= left || bottom <= top) return;
        WebView view = webChart;
        int revision = ++chartRevision;
        try {
            var colors = new JSONArray();
            for (Band band : bands) colors.put(new JSONArray().put(band.lower()).put(hex(band.color())));
            var accents = new JSONArray();
            for (int i = 0; i < bars.length; i++) accents.put(hex(accent(i)));
            var data = new JSONObject()
                .put("width", getWidth() / density).put("height", getHeight() / density)
                .put("left", left / density).put("right", (getWidth() - right) / density)
                .put("top", top / density).put("bottom", (getHeight() - bottom) / density)
                .put("start", start).put("end", end).put("barSize", barSize).put("ticks", new JSONArray(ticks))
                .put("tickTime", tickTime).put("maxTime", maxTime).put("times", new JSONArray(bars))
                .put("unit", unit).put("fontSize", labelSize / density).put("bands", colors).put("selected", selected)
                .put("axisColor", hex(RideColors.DIM)).put("gridColor", hex(RideColors.OUTLINE))
                .put("barWidth", barWidth() / density).put("accents", accents);
            view.evaluateJavascript("window.renderDistribution?.(" + data + ")", result -> {
                if (view != webChart || revision != chartRevision || !"true".equals(result)) return;
                view.postVisualStateCallback(revision, new WebView.VisualStateCallback() {
                    @Override public void onComplete(long requestId) {
                        if (view != webChart || requestId != chartRevision) return;
                        chartRendered = true;
                        invalidate();
                    }
                });
            });
        } catch (JSONException e) {
            Log.w("GPXRide", "Could not prepare ECharts data", e);
        }
    }

    private static String hex(int color) { return String.format(Locale.ROOT, "#%06x", color & 0x00ffffff); }

    @Override protected void onDraw(Canvas canvas) {
        if (chartRendered || right <= left || bottom <= top) return;
        paint.setTextSize(labelSize);
        for (int i = 0; i < bands.size(); i++) {
            Band band = bands.get(i);
            if (band.lower() >= end) break;
            int upper = i + 1 == bands.size() ? end : Math.min(bands.get(i + 1).lower(), end);
            if (upper <= start) continue;
            paint.setColor(withAlpha(band.color(), 0xb8));
            canvas.drawRect(x(Math.max(start, band.lower())), bottom + dp(2), x(upper), bottom + dp(5), paint);
        }
        paint.setTextAlign(Paint.Align.RIGHT);
        for (long time = 0; time <= maxTime; time += tickTime) {
            float y = bottom - (bottom - top) * (time / (float) maxTime);
            paint.setColor(RideColors.OUTLINE);
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(RideColors.DIM);
            canvas.drawText(timeLabel(time), left - 5 * density, y + paint.getTextSize() / 3, paint);
        }
        float halfBar = barWidth() / 2;
        for (int i = 0; i < bars.length; i++) {
            if (bars[i] == 0) continue;
            float y = bottom - (bottom - top) * (bars[i] / (float) maxTime);
            float radius = Math.min(dp(3), Math.min(halfBar, (bottom - y) / 2));
            float barCenter = x(lower(i) + barSize / 2f);
            int color = accent(i);
            paint.setShader(new LinearGradient(0, y, 0, bottom, withAlpha(color, i == selected ? 0xff : 0xd9),
                withAlpha(color, i == selected ? 0xa6 : 0x55), Shader.TileMode.CLAMP));
            canvas.drawRoundRect(barCenter - halfBar, y, barCenter + halfBar, bottom, radius, radius, paint);
            canvas.drawRect(barCenter - halfBar, bottom - radius, barCenter + halfBar, bottom, paint);
        }
        paint.setShader(null);
        paint.setColor(RideColors.DIM);
        for (int value : ticks) {
            paint.setTextAlign(value == start ? Paint.Align.LEFT : value == end ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(value == end ? end + " " + unit : String.valueOf(value),
                x(value), bottom + dp(9) - paint.ascent(), paint);
        }
    }

    private float x(float value) {
        return left + (right - left) * (value - start) / (end - start);
    }

    private float barWidth() {
        return Math.min(dp(30), (right - left) / bars.length * 0.46f);
    }

    private static long timeStep(long max) {
        double target = max / 4_000.0;
        long base = 1;
        while (target > 10 * base) base *= 10;
        double normalized = target / base;
        return 1_000 * base * (normalized < 1.5 ? 1 : normalized < 3 ? 2 : normalized < 7.5 ? 5 : 10);
    }

    private static String timeLabel(long milliseconds) {
        long seconds = milliseconds / 1_000;
        if (seconds >= 3_600) return String.format(Locale.GERMANY, "%d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60);
        return String.format(Locale.GERMANY, "%d:%02d", seconds / 60, seconds % 60);
    }
}
