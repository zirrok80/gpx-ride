package de.gpxride;

import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;

enum RideIcon {
    SETTINGS, ROUTE, HISTORY, STATS, RIDER, DISPLAY, TRAINER, CONTROL, HEART,
    POWER, CLIMB, CUP, ADD, NEXT, SWAP, DELETE, TARGET, LUNGS, INFO;

    ShapeDrawable draw(int pixels, int color) {
        Path p = new Path();
        switch (this) {
            case SETTINGS -> {
                line(p, 10,2, 14,2, 15,5, 18,5, 21,8, 19,12, 21,16, 18,19, 15,19,
                    14,22, 10,22, 9,19, 6,19, 3,16, 5,12, 3,8, 6,5, 9,5);
                p.close();
                p.addCircle(12, 12, 3.2f, Path.Direction.CW);
            }
            case ROUTE -> {
                p.addCircle(5, 18, 2.5f, Path.Direction.CW);
                p.addCircle(19, 6, 2.5f, Path.Direction.CW);
                line(p, 8,18, 17,18);
                p.cubicTo(21, 18, 21, 12, 17, 12);
                p.lineTo(7, 12);
                p.cubicTo(3, 12, 3, 6, 7, 6);
                p.lineTo(16.5f, 6);
            }
            case HISTORY -> {
                p.addCircle(12, 12, 9, Path.Direction.CW);
                line(p, 12,6, 12,12, 16,14);
            }
            case STATS -> {
                line(p, 5,19, 5,12);
                line(p, 12,19, 12,5);
                line(p, 19,19, 19,9);
            }
            case RIDER -> {
                p.addCircle(12, 7, 4, Path.Direction.CW);
                p.moveTo(4, 21);
                p.cubicTo(4, 12, 20, 12, 20, 21);
            }
            case INFO -> {
                p.addCircle(12, 12, 9, Path.Direction.CW);
                line(p, 12,7, 12,8);
                line(p, 12,11, 12,17);
            }
            case DISPLAY -> {
                p.addRoundRect(2, 4, 22, 17, 3, 3, Path.Direction.CW);
                line(p, 12,17, 12,21);
                line(p, 8,21, 16,21);
            }
            case TRAINER -> {
                p.addCircle(6, 16, 4, Path.Direction.CW);
                p.addCircle(18, 16, 4, Path.Direction.CW);
                line(p, 6,16, 10,8, 15,8, 18,16);
                line(p, 10,8, 13,16, 6,16);
                line(p, 15,8, 14,4, 18,4);
                line(p, 7,5, 10,5);
            }
            case CONTROL -> {
                line(p, 3,6, 6,6, 8,11, 16,11, 18,6, 21,6);
                line(p, 12,11, 12,19);
            }
            case HEART -> {
                p.moveTo(12, 21);
                p.cubicTo(-8, 8, 7, -1, 12, 7);
                p.cubicTo(17, -1, 32, 8, 12, 21);
                p.close();
            }
            case TARGET -> {
                p.addCircle(12, 12, 9, Path.Direction.CW);
                p.addCircle(12, 12, 4, Path.Direction.CW);
            }
            case LUNGS -> {
                line(p, 12,3, 12,9, 8,12);
                line(p, 12,9, 16,12);
                p.moveTo(9, 8);
                p.cubicTo(7, 5, 3, 10, 2.5f, 15);
                p.cubicTo(2, 20, 3, 21, 7, 20);
                p.cubicTo(10, 19, 10, 16, 10, 14);
                p.moveTo(15, 8);
                p.cubicTo(17, 5, 21, 10, 21.5f, 15);
                p.cubicTo(22, 20, 21, 21, 17, 20);
                p.cubicTo(14, 19, 14, 16, 14, 14);
            }
            case POWER -> { line(p, 14,2, 4,14, 11,14, 10,22, 20,10, 13,10); p.close(); }
            case CLIMB -> { line(p, 2,19, 10,5, 14,12, 17,8, 22,19); p.close(); }
            case CUP -> {
                line(p, 7,4, 17,4, 17,10);
                p.cubicTo(17, 17, 7, 17, 7, 10);
                p.close();
                line(p, 7,6, 3,6, 4,10, 7,12);
                line(p, 17,6, 21,6, 20,10, 17,12);
                line(p, 12,15, 12,21);
                line(p, 8,21, 16,21);
            }
            case DELETE -> {
                line(p, 3,6, 21,6);
                line(p, 9,6, 9,3, 15,3, 15,6);
                line(p, 5,6, 6,21, 18,21, 19,6);
                line(p, 10,10, 10,17);
                line(p, 14,10, 14,17);
            }
            case ADD -> { line(p, 4,12, 20,12); line(p, 12,4, 12,20); }
            case NEXT -> line(p, 9,6, 15,12, 9,18);
            case SWAP -> {
                line(p, 3,7, 19,7);
                line(p, 15,3, 19,7, 15,11);
                line(p, 21,17, 5,17);
                line(p, 9,13, 5,17, 9,21);
            }
        }
        ShapeDrawable icon = new ShapeDrawable(new PathShape(p, 24, 24));
        icon.setIntrinsicWidth(pixels);
        icon.setIntrinsicHeight(pixels);
        Paint paint = icon.getPaint();
        paint.setAntiAlias(true);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(this == STATS ? 3 : 1.9f);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        return icon;
    }

    private static void line(Path p, int... xy) {
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
    }
}
