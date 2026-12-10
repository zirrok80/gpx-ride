package de.gpxride;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.ext.DefaultHandler2;

final class Route {
    record Point(double lat, double lon, double elevation, double meters, int segment) {}
    record Location(double lat, double lon, double elevation, int segment) {}
    record Climb(double start, double end, double averageGrade) {}

    final String name;
    final List<Point> points;
    final double length;
    final double climb;
    final boolean hasElevation;
    final List<Climb> climbs;

    private Route(String name, List<Point> points, boolean hasElevation) {
        this.name = name;
        this.points = Collections.unmodifiableList(points);
        this.length = points.get(points.size() - 1).meters();
        this.hasElevation = hasElevation;

        climb = ascentThrough(length);
        climbs = hasElevation ? findClimbs() : List.of();
    }

    double climbTo(double meters) {
        if (meters <= 0 || !hasElevation) return 0;
        return meters >= length ? climb : ascentThrough(meters);
    }

    private double ascentThrough(double meters) {
        double ascent = 0;
        double reference = points.get(0).elevation();
        for (int i = 1; i < points.size(); i++) {
            Point point = points.get(i);
            Point previous = points.get(i - 1);
            if (point.meters() > meters) {
                double fraction = (meters - previous.meters()) / (point.meters() - previous.meters());
                double end = previous.elevation() + fraction * (point.elevation() - previous.elevation());
                return ascent + Math.max(0, end - reference);
            }
            if (point.segment() != previous.segment()) {
                reference = point.elevation();
            } else if (Math.abs(point.elevation() - reference) >= 3 || i == points.size() - 1) {
                ascent += Math.max(0, point.elevation() - reference);
                reference = point.elevation();
            }
        }
        return ascent;
    }

    Climb nextClimb(double meters) {
        int first = 0, last = climbs.size();
        while (first < last) {
            int middle = (first + last) >>> 1;
            if (climbs.get(middle).end() <= meters) first = middle + 1;
            else last = middle;
        }
        return first == climbs.size() ? null : climbs.get(first);
    }

    private List<Climb> findClimbs() {
        List<Climb> result = new ArrayList<>();
        double start = -1;
        double end = 0;
        int segment = -1;
        double step = Math.max(25, length / 80_000);
        for (double from = 0; from < length; from += step) {
            double to = Math.min(length, from + step);
            double middle = (from + to) / 2;
            int currentSegment = at(middle).segment();
            if (start >= 0 && (currentSegment != segment || from - end > 60)) {
                addClimb(result, start, end);
                start = -1;
            }
            if (grade(middle) >= 3) {
                if (start < 0) start = from;
                end = to;
                segment = currentSegment;
            }
        }
        if (start >= 0) addClimb(result, start, end);
        return List.copyOf(result);
    }

    private void addClimb(List<Climb> result, double start, double end) {
        if (end - start < 150) return;
        Location foot = at(start);
        Location top = at(Math.nextDown(end));
        if (foot.segment() != top.segment()) return;
        double rise = top.elevation() - foot.elevation();
        double grade = 100 * rise / (end - start);
        if (rise >= 10 && grade >= 3) result.add(new Climb(start, end, grade));
    }

    static Route read(InputStream input, String fallbackName) throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        Reader reader = new Reader();
        var parser = factory.newSAXParser().getXMLReader();
        parser.setFeature("http://xml.org/sax/features/external-general-entities", false);
        parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        parser.setProperty("http://xml.org/sax/properties/lexical-handler", reader);
        parser.setContentHandler(reader);
        parser.setErrorHandler(reader);
        parser.parse(new org.xml.sax.InputSource(input));
        if (!reader.gpx) throw new SAXException("Die Datei enthält keine GPX-Strecke.");

        List<Point> raw = reader.track.isEmpty() ? reader.route : reader.track;
        if (raw.size() < 2 || raw.get(raw.size() - 1).meters() < 1) {
            throw new SAXException("Die GPX-Datei enthält keine fahrbare Strecke.");
        }
        boolean height = interpolateElevations(raw);
        String title = reader.title != null ? reader.title : reader.metadataTitle;
        return new Route(title == null ? fallbackName : title, raw, height);
    }

    private static boolean interpolateElevations(List<Point> points) {
        boolean available = false;
        int start = 0;
        while (start < points.size()) {
            int end = start + 1;
            while (end < points.size() && points.get(end).segment() == points.get(start).segment()) end++;
            available |= interpolateSegment(points, start, end);
            start = end;
        }
        return available;
    }

    private static boolean interpolateSegment(List<Point> points, int start, int end) {
        int samples = 0;
        int previous = -1;
        for (int i = start; i < end; i++) {
            Point p = points.get(i);
            if (!Double.isFinite(p.elevation())) continue;
            samples++;
            if (previous < 0) {
                for (int j = start; j < i; j++) replaceElevation(points, j, p.elevation());
            } else {
                Point a = points.get(previous);
                double distance = p.meters() - a.meters();
                for (int j = previous + 1; j < i; j++) {
                    double fraction = distance == 0 ? 0 : (points.get(j).meters() - a.meters()) / distance;
                    replaceElevation(points, j, a.elevation() + fraction * (p.elevation() - a.elevation()));
                }
            }
            previous = i;
        }
        double last = previous < 0 ? 0 : points.get(previous).elevation();
        for (int i = Math.max(start, previous + 1); i < end; i++) replaceElevation(points, i, last);
        return samples >= 2;
    }

    private static void replaceElevation(List<Point> points, int index, double height) {
        Point p = points.get(index);
        points.set(index, new Point(p.lat(), p.lon(), height, p.meters(), p.segment()));
    }

    Location at(double meters) {
        double distance = Math.max(0, Math.min(meters, length));
        int low = 0;
        int high = points.size() - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (points.get(middle).meters() <= distance) low = middle;
            else high = middle - 1;
        }
        Point a = points.get(low);
        if (low == points.size() - 1) return new Location(a.lat(), a.lon(), a.elevation(), a.segment());
        Point b = points.get(low + 1);
        double fraction = (distance - a.meters()) / (b.meters() - a.meters());
        return new Location(a.lat() + fraction * (b.lat() - a.lat()),
            wrapLongitude(a.lon() + fraction * wrapLongitude(b.lon() - a.lon())),
            a.elevation() + fraction * (b.elevation() - a.elevation()), a.segment());
    }

    double grade(double meters) {
        return gradeBetween(meters - 15, meters + 20);
    }

    double gradeBetween(double from, double to) {
        double start = Math.max(0, from);
        double end = Math.min(length, to);
        if (end <= start) return 0;
        Location a = at(start);
        Location b = at(end);
        if (a.segment() != b.segment()) return 0;
        return Math.max(-35, Math.min(35, 100 * (b.elevation() - a.elevation()) / (end - start)));
    }

    double headingRadians(double meters) {
        return headingRadians(meters, 15);
    }

    double headingRadians(double meters, double radius) {
        Location from = at(meters - radius);
        Location to = at(meters + radius);
        if (from.segment() != to.segment()) {
            Location here = at(meters);
            if (from.segment() != here.segment()) from = here;
            if (to.segment() != here.segment()) to = here;
        }
        double north = to.lat() - from.lat();
        double east = wrapLongitude(to.lon() - from.lon()) * Math.cos(Math.toRadians((from.lat() + to.lat()) / 2));
        return east == 0 && north == 0 ? Double.NaN : Math.atan2(east, north);
    }

    static double wrapLongitude(double lon) {
        return ((lon + 540) % 360) - 180;
    }

    private static double distance(Point a, double lat, double lon) {
        double latitude = Math.toRadians(lat - a.lat());
        double longitude = Math.toRadians(wrapLongitude(lon - a.lon()));
        double haversine = Math.pow(Math.sin(latitude / 2), 2)
            + Math.cos(Math.toRadians(a.lat())) * Math.cos(Math.toRadians(lat))
            * Math.pow(Math.sin(longitude / 2), 2);
        return 12_742_000 * Math.asin(Math.sqrt(Math.min(1, haversine)));
    }

    private static final class Reader extends DefaultHandler2 {
        final List<Point> track = new ArrayList<>();
        final List<Point> route = new ArrayList<>();
        final StringBuilder content = new StringBuilder();
        boolean gpx;
        int depth;
        int segment;
        int count;
        String capture;
        String title;
        String metadataTitle;
        List<Point> destination;
        double lat;
        double lon;
        double height;
        String container;

        @Override public void startDTD(String name, String publicId, String systemId) throws SAXException {
            throw new SAXException("Dokumenttypen sind in GPX-Dateien nicht zulässig.");
        }

        @Override public void startElement(String uri, String name, String qualified, Attributes attributes)
                throws SAXException {
            depth++;
            if (depth == 1) {
                gpx = name.equals("gpx");
                if (!gpx) throw new SAXException("Die Datei ist kein GPX-Dokument.");
            }
            if (depth == 2) container = name;
            if (name.equals("trkseg") || name.equals("rte") || name.equals("trk")) segment++;
            if (name.equals("trkpt") || name.equals("rtept")) {
                if (++count > 120_000) throw new SAXException("Die GPX-Strecke hat zu viele Punkte.");
                destination = name.equals("trkpt") ? track : route;
                lat = number(attributes.getValue("lat"));
                lon = number(attributes.getValue("lon"));
                height = Double.NaN;
            }
            if ((name.equals("ele") && destination != null) || (name.equals("name") &&
                    (depth == 2 || depth == 3 && ("metadata".equals(container) || "trk".equals(container)
                        || "rte".equals(container))))) {
                capture = name;
                content.setLength(0);
            }
        }

        @Override public void characters(char[] chars, int start, int count) {
            if (capture != null && content.length() < 1024) {
                content.append(chars, start, Math.min(count, 1024 - content.length()));
            }
        }

        @Override public void endElement(String uri, String name, String qualified) {
            if (name.equals(capture)) {
                String value = content.toString().trim();
                if (name.equals("ele")) {
                    double elevation = number(value);
                    if (Math.abs(elevation) <= 12_000) height = elevation;
                } else if (!value.isEmpty()) {
                    if (depth == 2 || "metadata".equals(container)) {
                        if (metadataTitle == null) metadataTitle = value;
                    } else if (title == null) {
                        title = value;
                    }
                }
                capture = null;
            }
            if ((name.equals("trkpt") || name.equals("rtept")) && destination != null) {
                if (Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                    Point previous = destination.isEmpty() ? null : destination.get(destination.size() - 1);
                    double meters = previous == null ? 0 : previous.meters();
                    double delta = previous == null || previous.segment() != segment ? 0 : distance(previous, lat, lon);
                    if (previous == null || previous.segment() != segment || delta >= 0.1) {
                        destination.add(new Point(lat, lon, height, meters + delta, segment));
                    } else if (!Double.isFinite(previous.elevation()) && Double.isFinite(height)) {
                        replaceElevation(destination, destination.size() - 1, height);
                    }
                }
                destination = null;
            }
            depth--;
        }

        private static double number(String value) {
            try { return value == null ? Double.NaN : Double.parseDouble(value); }
            catch (NumberFormatException e) { return Double.NaN; }
        }
    }
}
