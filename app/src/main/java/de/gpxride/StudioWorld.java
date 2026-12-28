package de.gpxride;

import android.content.Context;
import org.json.JSONObject;
import java.io.IOException;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Index of a Studio world. Filament loads only the required geometry sections. */
final class StudioWorld {
    private record Part(double begin, RoadView.Model model) {}
    private final List<Part> parts = new ArrayList<>();

    static StudioWorld read(Context context, RoadView.PreparedScene preview, Route route) throws Exception {
        JSONObject data;
        try (var input = preview.folder == null ? context.getAssets().open(preview.asset("world.json"))
                : new FileInputStream(new File(preview.folder,"manifest.json"))) {
            data = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        return read(context, preview, route, data);
    }

    static StudioWorld read(Context context, RoadView.PreparedScene preview, Route route, JSONObject data) throws Exception {
        var world = new StudioWorld();
        var path = data.getJSONArray("path");
        var origin = data.getJSONObject("origin");
        var sections = data.getJSONArray("sections");
        double length = data.getDouble("length");
        if (data.getInt("version") != 1 || !"east-up-south".equals(data.getString("axis"))
                || path.length() != route.points.size() || path.length() < 2 || sections.length() == 0
                || length <= 0 || length > 100000 || sections.length()>256 || !Double.isFinite(length) || Math.abs(length - route.length) > 0.01 * length
                || Math.abs(origin.getDouble("latitude") - route.points.get(0).lat()) > .000001
                || Math.abs(origin.getDouble("longitude") - route.points.get(0).lon()) > .000001) {
            throw new IOException("Incompatible Studio route");
        }
        double[][] xyz = new double[path.length()][3];
        for (int i = 0; i < path.length(); i++) {
            var point = path.getJSONArray(i);
            for (int k = 0; k < 3; k++) {
                xyz[i][k] = point.getDouble(k);
                if (!Double.isFinite(xyz[i][k])) throw new IOException("Invalid Studio point");
            }
        }
        for (int i = 0; i < sections.length(); i++) {
            var section = sections.getJSONObject(i);
            String name = section.getString("file");
            String prefix = preview.folder == null ? "" : "sections/";
            if (!name.equals(prefix + "part-" + i + ".glb")) throw new IOException("Unknown Studio asset");
            File file = preview.folder == null ? null : new File(preview.folder,name);
            String asset = file == null ? preview.asset(name) : null;
            if (file == null) {
                try (var fd = context.getAssets().openFd(asset)) {
                    if (fd.getLength() < 28) throw new IOException("Missing Studio geometry");
                }
            } else {
                try (var model = new java.io.DataInputStream(new FileInputStream(file))) {
                    if (file.length()<28 || model.readInt()!=0x676c5446 || Integer.reverseBytes(model.readInt())!=2
                            || Integer.reverseBytes(model.readInt())!=file.length()) throw new IOException("Invalid GLB");
                }
            }
            double begin = section.getDouble("begin") / length * route.length;
            double start = section.getDouble("start") / length * route.length;
            double end = Math.min(route.length, section.getDouble("end") / length * route.length);
            if (!(0 <= start && start <= begin && begin < end && end-start <= 1100)
                    || (i == 0 ? begin != 0 : begin <= world.parts.get(i-1).begin()
                        || !world.parts.get(i-1).model().covers(begin))) {
                throw new IOException("Gap in Studio package");
            }
            // Route.read measures spherical horizontal distance. Match each exported
            // point to its GPX counterpart before resampling onto Model's regular grid.
            int steps = (int) Math.ceil((end-start)*2);
            double[] track = new double[(steps+1)*RoadView.Model.TRACK_STRIDE];
            int a = 0;
            for (int j = 0; j <= steps; j++) {
                double d = start + (end-start)*j/steps;
                while (a+2 < path.length() && route.points.get(a+1).meters() < d) a++;
                double left = route.points.get(a).meters();
                double f = (d-left)/(route.points.get(a+1).meters()-left);
                int offset = j*RoadView.Model.TRACK_STRIDE;
                for (int k = 0; k < 3; k++) track[offset+k] = xyz[a][k] + f*(xyz[a+1][k]-xyz[a][k]);
                track[offset+3] = 2; // The GPX line also follows narrow cycle paths.
            }
            world.parts.add(new Part(begin, new RoadView.Model(asset, file, origin.getDouble("latitude"),
                origin.getDouble("longitude"), start, end, track, 105)));
        }
        if (!world.parts.get(world.parts.size()-1).model().covers(route.length)) throw new IOException("Missing end");
        return world;
    }

    private int index(double meters) {
        int i = 0;
        while (i+1 < parts.size() && meters >= parts.get(i+1).begin()) i++;
        return i;
    }

    RoadView.Model current(double meters) { return parts.get(index(meters)).model(); }

    RoadView.Model ahead(double meters) {
        int i = index(meters)+1;
        return i < parts.size() && parts.get(i).begin()-meters <= 75 ? parts.get(i).model() : null;
    }
}
