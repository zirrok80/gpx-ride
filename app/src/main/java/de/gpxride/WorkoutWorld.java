package de.gpxride;

import android.content.res.AssetManager;

import java.io.DataInputStream;
import java.io.IOException;

final class WorkoutWorld {
    static final String NAME = "Silbersee";
    private static final String FOLDER = "workout-silbersee/";

    static RoadView.Model load(AssetManager assets) throws IOException {
        try (var model = assets.openFd(FOLDER + "model.glb");
             var input = new DataInputStream(assets.open(FOLDER + "track.bin"))) {
            double length = input.readDouble();
            int samples = input.readInt();
            if (model.getLength() < 28 || !Double.isFinite(length) || length < 100 || samples < 3 || samples > 5_000) {
                throw new IOException("Invalid workout circuit.");
            }
            int stride = RoadView.Model.TRACK_STRIDE;
            double[] track = new double[samples * stride];
            for (int i = 0; i < samples; i++) {
                int offset = i * stride;
                track[offset] = input.readFloat();
                track[offset + 2] = input.readFloat();
                track[offset + 3] = 6.4;
                if (!Double.isFinite(track[offset]) || !Double.isFinite(track[offset + 2])) {
                    throw new IOException("Invalid workout waypoint.");
                }
            }
            if (track[0] != track[track.length - stride] || track[2] != track[track.length - stride + 2]) {
                throw new IOException("Workout circuit must be closed.");
            }
            return new RoadView.Model(FOLDER + "model.glb", null, 0, 0, 0, length, track, 2_500, true);
        }
    }

    private WorkoutWorld() {}
}
