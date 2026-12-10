package de.gpxride;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

final class RoadCockpit {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path drop = new Path();
    private final Shader skin = new LinearGradient(116, -130, 194, -15,
        new int[] {0xffedb78f, 0xffcb8b67, 0xffa8674d}, new float[] {0, 0.48f, 1},
        Shader.TileMode.CLAMP);
    private final Shader rubber = new LinearGradient(116, -154, 153, -111,
        0xff515b61, 0xff1d252a, Shader.TileMode.CLAMP);

    RoadCockpit() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        drop.moveTo(0, -66);
        drop.cubicTo(49, -66, 75, -64, 106, -70);
        drop.cubicTo(131, -76, 122, -106, 143, -111);
        drop.cubicTo(169, -117, 178, -92, 163, -67);
        drop.cubicTo(149, -47, 150, -32, 164, -30);
    }

    void draw(Canvas canvas, int width, int height) {
        float scale = Math.min(width / 440f, height / 595f);
        canvas.save();
        canvas.translate(width / 2f, height);
        canvas.scale(scale, scale);
        drawStem(canvas);
        drawSide(canvas);
        canvas.scale(-1, 1);
        drawSide(canvas);
        canvas.restore();
    }

    private void drawStem(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        shape.rewind();
        shape.moveTo(-26, 4);
        shape.lineTo(-15, -73);
        shape.lineTo(15, -73);
        shape.lineTo(26, 4);
        shape.close();
        paint.setColor(0xff171c20);
        canvas.drawPath(shape, paint);
        paint.setColor(0xff46515a);
        canvas.drawRoundRect(-17, -80, 17, -54, 6, 6, paint);
        paint.setColor(0xff242e36);
        canvas.drawRoundRect(-12, -55, 12, -25, 4, 4, paint);
        paint.setColor(0xff859098);
        canvas.drawCircle(-8, -50, 1.8f, paint);
        canvas.drawCircle(8, -50, 1.8f, paint);
    }

    private void drawSide(Canvas canvas) {
        stroke(canvas, drop, 20, 0xff151a1d);
        stroke(canvas, drop, 13, 0xff303a40);
        paint.setColor(0xff414c52);
        paint.setStrokeWidth(1.6f);
        for (int x = 56; x <= 98; x += 7) canvas.drawLine(x, -70, x + 3, -63, paint);
        drawHood(canvas);
        drawHand(canvas);
    }

    private void drawHood(Canvas canvas) {
        shape.rewind();
        shape.moveTo(150, -145);
        shape.cubicTo(163, -134, 180, -111, 172, -86);
        stroke(canvas, shape, 7, 0xff222a2e);
        stroke(canvas, shape, 3.5f, 0xff879293);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff1a2126);
        shape.rewind();
        shape.moveTo(113, -113);
        shape.cubicTo(109, -124, 109, -144, 118, -151);
        shape.cubicTo(126, -158, 143, -156, 151, -148);
        shape.cubicTo(157, -141, 160, -128, 158, -116);
        shape.lineTo(151, -96);
        shape.lineTo(122, -98);
        shape.close();
        canvas.drawPath(shape, paint);

        paint.setShader(rubber);
        canvas.drawRoundRect(115, -152, 151, -117, 12, 12, paint);
        paint.setShader(null);
        paint.setColor(0xff616a6f);
        paint.setStrokeWidth(1.3f);
        canvas.drawLine(124, -146, 139, -146, paint);
    }

    private void drawHand(Canvas canvas) {
        shape.rewind();
        shape.moveTo(160, 5);
        shape.cubicTo(149, -23, 138, -47, 130, -70);
        shape.cubicTo(127, -80, 122, -88, 117, -92);
        shape.cubicTo(108, -98, 107, -107, 112, -113);
        shape.quadTo(114, -116, 120, -115);
        shape.cubicTo(122, -125, 128, -132, 139, -133);
        shape.cubicTo(147, -134, 152, -130, 157, -126);
        shape.cubicTo(162, -123, 165, -117, 167, -111);
        shape.cubicTo(169, -107, 169, -102, 166, -100);
        shape.cubicTo(168, -95, 165, -90, 161, -89);
        shape.cubicTo(168, -63, 188, -36, 206, 5);
        shape.close();
        stroke(canvas, shape, 1.25f, 0x944c2d20);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setShader(skin);
        canvas.drawPath(shape, paint);
        paint.setShader(null);

        // The curved folds separate the thumb and fingers from the back of the hand.
        int crease = 0xffaa6b4e;
        shape.rewind();
        shape.moveTo(120, -115);
        shape.cubicTo(126, -113, 127, -108, 126, -103);
        shape.quadTo(126, -99, 131, -95);
        shape.moveTo(151, -124);
        shape.quadTo(161, -119, 164, -111);
        shape.moveTo(152, -114);
        shape.quadTo(161, -109, 166, -100);
        shape.moveTo(153, -104);
        shape.quadTo(159, -98, 161, -91);
        stroke(canvas, shape, 1.35f, crease);

        shape.rewind();
        shape.moveTo(126, -120);
        shape.quadTo(132, -130, 143, -129);
        shape.moveTo(140, -115);
        shape.quadTo(147, -113, 150, -110);
        stroke(canvas, shape, 2, 0x65ffe0b6);
    }

    private void stroke(Canvas canvas, Path path, float width, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }
}
