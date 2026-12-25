package de.gpxride;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.Shader;

/** Rider's view from above the stem. Record the vector artwork once, outside the render loop. */
final class RoadCockpit {
    private static final int HEIGHT = 164;
    private final Picture cockpit = new Picture();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();

    RoadCockpit() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Canvas c = cockpit.beginRecording(480, HEIGHT);
        c.translate(240, HEIGHT);
        stem(c);
        side(c);
        c.scale(-1, 1);
        side(c);
        c.scale(-1, 1);
        clamp(c);
        cockpit.endRecording();
    }

    static float visibleHeight(int width, int height) {
        return HEIGHT * Math.min(width / 460f, height / 635f);
    }

    void draw(Canvas canvas, int width, int height) {
        float scale = visibleHeight(width, height) / HEIGHT;
        canvas.save();
        canvas.translate(width / 2f, height);
        canvas.scale(scale, scale);
        canvas.translate(-240, -HEIGHT);
        canvas.drawPicture(cockpit);
        canvas.restore();
    }

    private void stem(Canvas c) {
        start(-21, 3);
        p.lineTo(-14, -67);
        p.lineTo(14, -67);
        p.lineTo(21, 3);
        p.close();
        shade(c, -21, 0, 21, 0, 0xff0a0d11, 0xff394047, 0xff1a1e23, 0xff11151a, 0xff060709);
        start(-12, -46);
        p.lineTo(12, -46);
        p.lineTo(14, -15);
        p.quadTo(0, -11, -14, -15);
        p.close();
        shade(c, 0, -46, 0, -14, 0xff080a0e, 0xff242b32, 0xff171b21);
        circle(c, 0, 2, 15, 0xff080b0f);
        circle(c, 0, 2, 12, 0xff343b42);
        circle(c, 0, 2, 10, 0xff171c23);
        circle(c, 0, 2, 4, 0xff080c10);
    }

    private void clamp(Canvas c) {
        p.rewind();
        p.addRoundRect(-21, -80, 21, -49, 5, 5, Path.Direction.CW);
        shade(c, 0, -80, 0, -49, 0xff0b0e12, 0xff525c63, 0xff242a31, 0xff15191e, 0xff090b0e);
        for (int x : new int[]{-15, 15}) {
            for (int y : new int[]{-74, -55}) {
                circle(c, x, y, 3.4f, 0xff080b0d);
                circle(c, x, y, 2.4f, 0xff90999d);
                circle(c, x, y, 1.4f, 0xff242b2f);
            }
        }
        start(-6, -62);
        p.lineTo(-2, -68);
        p.lineTo(1, -68);
        p.lineTo(-3, -62);
        p.close();
        fill(c, RideColors.ACCENT);
        c.save();
        c.translate(6, 0);
        fill(c, 0xffc7d2d7);
        c.restore();
    }

    private void side(Canvas c) {
        // The lower bend returns towards the rider behind the brake lever.
        start(135, -124);
        p.cubicTo(169, -110, 178, -85, 165, -59);
        p.lineTo(159, -43);
        stroke(c, 19, 0xff090c10);
        stroke(c, 14, 0xff22272e);
        start(136, -146);
        p.cubicTo(153, -141, 189, -104, 180, -69);
        p.quadTo(176, -63, 173, -69);
        p.cubicTo(178, -99, 150, -116, 135, -121);
        p.close();
        shade(c, 148, -111, 174, -120, 0xff080b0e, 0xff6a747d, 0xff12171a, 0xff080b0d);
        stroke(c, 1.6f, 0xff0b0d10);

        // Tapered aero tops with overlapping wraps ending at a narrow lock ring.
        start(-2, -78);
        p.cubicTo(42, -76, 80, -74, 106, -83);
        p.cubicTo(119, -88, 117, -105, 121, -122);
        p.lineTo(149, -115);
        p.cubicTo(144, -88, 135, -68, 113, -61);
        p.cubicTo(88, -51, 41, -54, -2, -52);
        p.close();
        shade(c, 0, -82, 0, -52, 0xff0c1015, 0xff454e56, 0xff282e34, 0xff12161b, 0xff06090d);
        stroke(c, 1.7f, 0xff090c10);
        c.save();
        c.clipPath(p);
        for (int i = 0; i < 10; i++) {
            int x = 56 + i * 8;
            start(x, -88);
            p.quadTo(x - 1, -69, x + 12, -51);
            stroke(c, 3, 0x66000000);
            c.translate(1, 0);
            stroke(c, 0.9f, 0x55cdd5da);
            c.translate(-1, 0);
        }
        start(51, -84);
        p.lineTo(55, -49);
        stroke(c, 9, 0xff0c1015);
        stroke(c, 1.6f, 0xff74c49c);
        c.restore();

        // Only the inside edge of the thumb is visible behind the rubber hood.
        start(126, -90);
        p.cubicTo(108, -98, 102, -115, 111, -123);
        p.quadTo(116, -127, 123, -122);
        p.lineTo(133, -103);
        p.close();
        shade(c, 106, -113, 120, -119, 0xff101419, 0xff39434c, 0xff151b22);
        stroke(c, 1.4f, 0xff0a0e12);

        start(113, -108);
        p.cubicTo(115, -127, 106, -147, 115, -155);
        p.quadTo(127, -163, 139, -151);
        p.cubicTo(147, -142, 149, -122, 148, -110);
        p.lineTo(129, -92);
        p.close();
        shade(c, 109, -134, 147, -141, 0xff080b0f, 0xff3f484e, 0xff252b31, 0xff0b0d10);
        stroke(c, 2, 0xff090b0f);
        start(115, -149);
        p.quadTo(120, -158, 133, -152);
        stroke(c, 1.6f, 0xff70797c);
        for (int y = -145; y < -129; y += 4) {
            start(116, y);
            p.quadTo(123, y - 4, 134, y - 2);
            stroke(c, 1, 0x88000000);
        }
        arm(c);
        glove(c);
    }

    private void arm(Canvas c) {
        start(132, -77);
        p.lineTo(163, -91);
        p.cubicTo(175, -64, 201, -51, 230, 4);
        p.lineTo(164, 4);
        p.cubicTo(150, -30, 149, -47, 132, -77);
        p.close();
        shade(c, 146, -37, 197, -64, 0xff78412e, 0xffb46e4e, 0xffdc9872, 0xffefb38b, 0xffb87352);
        c.save();
        c.clipPath(p);
        shade(c, 153, -74, 167, -48, 0x990e0a0a, 0x442f1612, 0x00000000);
        start(150, -63);
        p.cubicTo(164, -40, 166, -21, 179, 2);
        p.quadTo(165, -16, 150, -63);
        fill(c, 0x18ffddca);
        start(177, -57);
        p.quadTo(183, -37, 214, 3);
        p.quadTo(189, -23, 177, -57);
        fill(c, 0x14753a2a);
        c.restore();
    }

    private void glove(Canvas c) {
        // Thumb hooks around the inner face of the hood. Knuckles follow its outer curve.
        start(136, -65);
        p.quadTo(129, -83, 117, -95);
        p.quadTo(111, -101, 111, -110);
        p.quadTo(116, -107, 121, -110);
        p.cubicTo(122, -130, 131, -141, 142, -139);
        p.quadTo(151, -139, 154, -131);
        p.quadTo(163, -130, 164, -120);
        p.quadTo(172, -116, 170, -106);
        p.quadTo(176, -101, 170, -91);
        p.lineTo(169, -79);
        p.close();
        shade(c, 118, -96, 165, -121, 0xff0a0f15, 0xff232c35, 0xff414c57, 0xff303943, 0xff11151b);
        stroke(c, 1.6f, 0xff0c1015);
        start(115, -105);
        p.quadTo(121, -105, 124, -111);
        p.quadTo(122, -99, 132, -89);
        p.quadTo(123, -100, 115, -105);
        fill(c, 0xff36414b);

        // Separate padded finger panels and a breathable back.
        int[] knuckles = {154, -131, 164, -120, 170, -106};
        for (int i = 0; i < knuckles.length; i += 2) {
            int x = knuckles[i], y = knuckles[i + 1];
            start(x, y);
            p.quadTo(x - 9, y - 1, x - 15, y + 7);
            stroke(c, 2.8f, 0xff11161b);
            c.translate(0, 1.7f);
            stroke(c, 1, 0x80788691);
            c.translate(0, -1.7f);
        }
        start(126, -113);
        p.quadTo(131, -125, 143, -120);
        p.lineTo(163, -98);
        p.lineTo(159, -87);
        p.lineTo(136, -79);
        p.quadTo(124, -91, 126, -113);
        p.close();
        shade(c, 123, -95, 159, -114, 0xff11171e, 0xff35414a, 0xff1a2129);
        stroke(c, 1, 0xff52606b);
        c.save();
        c.clipPath(p);
        for (int y = -120; y < -81; y += 4) {
            for (int x = 127 + (y & 4) / 2; x < 163; x += 4) circle(c, x, y, 0.9f, 0x99080e13);
        }
        c.restore();
        start(131, -109);
        p.quadTo(132, -100, 140, -89);
        stroke(c, 2.6f, RideColors.ACCENT);

        start(130, -78);
        p.quadTo(151, -82, 168, -96);
        p.lineTo(176, -81);
        p.quadTo(162, -65, 138, -62);
        p.close();
        shade(c, 135, -72, 173, -90, 0xff080c11, 0xff303942, 0xff141820);
        stroke(c, 1.5f, 0xff0c1015);
        start(138, -67);
        p.quadTo(155, -69, 172, -83);
        stroke(c, 1.6f, 0xff65cd91);
    }

    private void start(float x, float y) {
        p.rewind();
        p.moveTo(x, y);
    }

    private void shade(Canvas c, float x, float y, float endX, float endY, int... colors) {
        paint.setShader(new LinearGradient(x, y, endX, endY, colors, null, Shader.TileMode.CLAMP));
        fill(c, 0xffffffff);
        paint.setShader(null);
    }

    private void fill(Canvas c, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(p, paint);
    }

    private void stroke(Canvas c, float width, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        c.drawPath(p, paint);
    }

    private void circle(Canvas c, float x, float y, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawCircle(x, y, radius, paint);
    }
}
