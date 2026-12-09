package de.gpxride;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import java.util.function.IntConsumer;

final class ResultPager extends FrameLayout {
    private final int touchSlop;
    private final IntConsumer movePage;
    private float downX, downY;

    ResultPager(Context context, IntConsumer movePage) {
        super(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.movePage = movePage;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        }
        return event.getActionMasked() == MotionEvent.ACTION_MOVE && horizontal(event, touchSlop);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (horizontal(event, 3 * touchSlop)) movePage.accept(event.getX() < downX ? 1 : -1);
            else performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private boolean horizontal(MotionEvent event, int threshold) {
        float distance = Math.abs(event.getX() - downX);
        return distance > threshold && distance > Math.abs(event.getY() - downY) * 1.4f;
    }
}
