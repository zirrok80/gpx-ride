package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Random;

import static de.gpxride.RideColors.*;
import static de.gpxride.SegmentRanking.Award;

/** Non-interactive overlay. The ride controls remain accessible throughout. */
final class SegmentCelebration extends View {
    private static final int GOLD = 0xffffce58, MUTED = 0xffc2cad5;
    private static final int[] MEDALS = {GOLD, 0xffd7dfef, 0xffffac79};
    private static final int[] PARTY = {ACCENT, GOLD, 0xff76caff, GHOST, 0xffff708e};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yy", Locale.GERMANY);
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path cup = new Path();
    private final View surface;
    private final int[] position = new int[2];
    private final float density;
    private final Random random = new Random();
    private SegmentRanking.Result result;
    private String title, time, headline, place;
    private String[] dates, clocks;
    private long started;
    private int accent;
    private boolean record;

    SegmentCelebration(Context context, View surface) {
        super(context);
        this.surface = surface;
        density = getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        cup.moveTo(-14,-14);
        cup.lineTo(14,-14);
        cup.cubicTo(13,13,-13,13,-14,-14);
        cup.close();
    }

    void show(Segments.Section s, long duration, SegmentRanking.Result ranking, long now) {
        result = ranking;
        title = s.title();
        time = Segments.clock(duration);
        place = "Platz " + result.rank() + " von " + result.total();
        headline = switch (ranking.award()) {
            case FIRST -> "Erste Wertung geschafft!";
            case PERSONAL -> "Neue Bestzeit!";
            case SEASON -> "90-Tage-Bestzeit!";
            case PODIUM -> "Platz " + result.rank() + " auf dem Podium";
            case FINISH -> place;
        };
        record = ranking.award() == Award.PERSONAL || ranking.award() == Award.SEASON;
        accent = ranking.award() == Award.PERSONAL ? GOLD : ranking.award() == Award.SEASON ? GHOST
            : ranking.award() == Award.PODIUM ? MEDALS[result.rank() - 1] : s.type().color;
        dates = new String[result.rows().size()];
        clocks = new String[dates.length];
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        for (int i = 0; i < dates.length; i++) {
            var row = result.rows().get(i);
            LocalDate day = Instant.ofEpochMilli(row.time().date()).atZone(zone).toLocalDate();
            long age = ChronoUnit.DAYS.between(day, today);
            dates[i] = row.current() ? "Jetzt" : age == 0 ? "Heute" : age == 1 ? "Gestern"
                : age > 1 && age < 7 ? "Vor " + age + " Tagen" : DATE.format(day);
            clocks[i] = Segments.clock(row.time().millis());
        }
        started = SystemClock.uptimeMillis();
        setContentDescription(title + ", " + headline + ", " + time + ", " + place + ", " + result.hint());
        setVisibility(VISIBLE);
        invalidate();
    }

    void dismiss() {
        result = null;
        setVisibility(GONE);
    }

    @Override protected void onDraw(Canvas c) {
        if (result == null) return;
        long age = SystemClock.uptimeMillis() - started;
        if (age >= 12000) { dismiss(); return; }
        float x = getWidth() / 2f, y = getHeight() / 2f;
        int w = getWidth(), h = getHeight();
        if (surface.isShown()) {
            surface.getLocationInWindow(position);
            int left = position[0], top = position[1];
            getLocationInWindow(position);
            w = surface.getWidth();
            h = surface.getHeight();
            x = left - position[0] + w / 2f;
            y = top - position[1] + h / 2f;
        }
        boolean board = age >= 4000;
        float height = board ? 111 + 28 * dates.length : 164;
        float scale = Math.min(density, Math.min(w / 350f, h / (height + 16)));
        if (surface.isShown()) y -= Math.min(24 * density, (h - height * scale) / 3);
        float fade = Math.min(1, board ? Math.min((age - 4000) / 250f, (12000 - age) / 450f)
            : Math.min(age / 220f, (4000 - age) / 220f));
        c.save();
        c.translate(x, y + 9 * (1 - fade) * scale);
        c.scale(scale, scale);
        c.translate(-162, -height / 2);
        if (fade < 1) c.saveLayerAlpha(-3, -3, 327, height + 3, (int) (255 * fade));
        round(c, 0, 0, 324, height, 18, 0xf010151c);
        if (board) table(c, age - 4000);
        else summary(c, age);
        if (fade < 1) c.restore();
        c.restore();
        if (record && age < 3800) confetti(c, age / 1000f);
        if (age < 4800 || age > 11500) postInvalidateOnAnimation();
        else postInvalidateDelayed(11501 - age);
    }

    private void summary(Canvas c, long age) {
        text(c, title, 162, 24, 13, MUTED, 285, false);
        if (record || result.award() == Award.PODIUM) {
            c.save();
            c.translate(162, 49);
            float k = Math.min(1, age / 330f);
            float zoom = k + (float) Math.sin(k * Math.PI) * .32f;
            c.scale(zoom, zoom);
            paint.setColor(accent);
            if (record) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                c.drawRoundRect(-19, -10, 19, 1, 5, 5, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawPath(cup, paint);
                c.drawRect(-2, 4, 2, 12, paint);
                round(c, -10, 11, 10, 15, 2, accent);
            } else {
                c.drawCircle(0, 0, 15, paint);
                text(c, Integer.toString(result.rank()), 0, 6, 17, BACKGROUND, 24, true);
            }
            c.restore();
        }
        int shift = record || result.award() == Award.PODIUM ? 0 : -14;
        text(c, headline, 162, 88 + shift, 21, accent, 300, true);
        text(c, time, 162, 124 + shift, 34, INK, 288, true);
        text(c, result.hint(), 162, 148 + shift / 2, 14, MUTED, 300, false);
    }

    private void table(Canvas c, long age) {
        text(c, title, 162, 24, 16, INK, 290, true);
        text(c, place, 162, 45, 14, accent, 284, true);
        for (int i = 0; i < dates.length; i++) {
            var row = result.rows().get(i);
            float y = 73 + 28 * i;
            if (row.current()) {
                y += 14 * Math.pow(Math.max(0, 1 - age / 550f), 2);
                round(c, 10, y - 18, 314, y + 8, 7, accent);
            }
            int color = row.current() ? BACKGROUND : INK;
            int rank = row.rank();
            if (rank <= 3 && !row.current()) {
                paint.setColor(MEDALS[rank - 1]);
                c.drawCircle(37, y - 5, 10, paint);
            }
            text(c, String.valueOf(rank), 37, y, 13, rank <= 3 ? BACKGROUND : color, 44, true);
            text(c, clocks[i], 133, y, 16, color, 116, true);
            text(c, dates[i], 257, y, 13, row.current() ? BACKGROUND : MUTED, 106, row.current());
        }
        int bottom = dates.length * 28;
        text(c, result.hint(), 162, bottom + 73, 14, INK, 300, true);
        text(c, "Letzte 90 Tage und Allzeitbestzeit", 162, bottom + 94, 12, MUTED, 296, false);
    }

    private void round(Canvas c, float l, float t, float r, float b, float radius, int color) {
        paint.setColor(color);
        c.drawRoundRect(l, t, r, b, radius, radius, paint);
    }

    private void text(Canvas c, String value, float x, float y, float size, int color, float max, boolean bold) {
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        if (paint.measureText(value) > max) value = TextUtils.ellipsize(value, paint, max, TextUtils.TruncateAt.END).toString();
        c.drawText(value, x, y, paint);
    }

    private void confetti(Canvas c, float seconds) {
        random.setSeed(41);
        for (int i = 0; i < 105; i++) {
            float t = seconds - random.nextFloat() * .52f;
            float dx = (.1f + random.nextFloat() * .4f) * t;
            float dy = (1.25f + random.nextFloat() * .68f) * t - .71f * t * t;
            float phase = random.nextFloat() * 6.28f;
            if (t <= 0 || dy < 0 || dy > 1.1f) continue;
            c.save();
            c.translate((i % 2 == 0 ? dx : 1 - dx) * getWidth(), (1 - dy) * getHeight());
            c.rotate(phase * 57 + 240 * t);
            c.scale(density, density * (float) Math.cos(phase + 10 * t));
            int color = result.award() == Award.SEASON ? PARTY[i % PARTY.length] : i % 4 == 0 ? INK : GOLD;
            round(c, -1.6f, -4, 1.6f, 4, .6f, color);
            c.restore();
        }
    }
}
