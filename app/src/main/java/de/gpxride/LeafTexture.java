package de.gpxride;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.io.ByteArrayOutputStream;
import java.util.Random;

/** A single cutout of overlapping leaf sprays, tinted by the tree vertices. */
final class LeafTexture {
    static final byte[] PNG = create();

    private static byte[] create() {
        Bitmap bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            Random random = new Random(486);
            Path leaf = new Path();
            leaf.moveTo(-7, 0);
            leaf.quadTo(-1, -7, 7, 0);
            leaf.quadTo(1, 7, -7, 0);
            for (int i = 0; i < 96; i++) {
                double angle = random.nextDouble() * 2 * Math.PI;
                double radius = Math.sqrt(random.nextDouble()) * 89;
                float x = 128 + (float) (radius * Math.cos(angle));
                float y = 128 + (float) (radius * Math.sin(angle));
                int light = 125 + random.nextInt(76) + (int) ((222 - y) * .19);
                for (int j = 0; j < 32; j++) {
                    int tone = Math.min(255, light + random.nextInt(37));
                    ink.setARGB(255, tone, tone, tone);
                    canvas.save();
                    canvas.translate(x + random.nextFloat() * 38 - 19, y + random.nextFloat() * 38 - 19);
                    canvas.rotate(random.nextFloat() * 180);
                    canvas.drawPath(leaf, ink);
                    canvas.restore();
                }
            }
            var output = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IllegalStateException("Could not encode leaf texture");
            }
            return output.toByteArray();
        } finally {
            bitmap.recycle();
        }
    }
}
