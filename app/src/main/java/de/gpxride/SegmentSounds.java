package de.gpxride;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;

final class SegmentSounds {
    private final SoundPool pool = new SoundPool.Builder().setMaxStreams(3)
        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final int count, start, shutter, podium, fanfare;
    private boolean enabled;
    private int celebration;

    SegmentSounds(Context context, boolean enabled) {
        this.enabled = enabled;
        count = load(context, "count");
        start = load(context, "start");
        shutter = load(context, "shutter");
        podium = load(context, "podium");
        fanfare = load(context, "fanfare");
    }

    private int load(Context context, String name) {
        int id = context.getResources().getIdentifier("race_" + name, "raw", context.getPackageName());
        return id == 0 ? 0 : pool.load(context, id, 1);
    }

    void enabled(boolean value) {
        enabled = value;
        if (!value) silence();
    }

    private int play(int sample) {
        return enabled && sample != 0 ? pool.play(sample, 1, 1, 1, 0, 1) : 0;
    }

    void beep() { play(count); }
    void start() { play(start); }
    void finish() { play(shutter); }

    void reward(SegmentRanking.Award award) {
        if (!enabled || award == SegmentRanking.Award.FINISH) return;
        boolean record = award == SegmentRanking.Award.PERSONAL || award == SegmentRanking.Award.SEASON;
        timer.postDelayed(() -> celebration = play(record ? fanfare : podium), 320);
    }

    void stopReward() {
        timer.removeCallbacksAndMessages(null);
        if (celebration != 0) pool.stop(celebration);
        celebration = 0;
    }

    void silence() {
        stopReward();
        pool.autoPause();
    }

    void close() {
        stopReward();
        pool.release();
    }
}
