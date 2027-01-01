package de.gpxride;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

public final class RideChecks {
    /** Reference data from tilecodec.py in GPX World Studio. */
    private static void checkStudioTiles() throws Exception {
        byte[] tile = HexFormat.of().parseHex("47575431780000000600000002010201060000000000803f000000000000000000000002040600030403030000000000"
            + "003a0000000000000000ff00ffa7f44b00000000ff0014332000000000ffffc0f73f1211010103010203000000000080"
            + "3f0000000000000000fefd06000000fd00020001000a0b0400000001040102030000000000803f0000000000000000fe"
            + "fb0101010000908f000101120b05000000fe00fd01000101030203030000000000803f0000000000000000c0bf02ffff"
            + "00000000bf003bff000000010080bf4600000000000003020400030000000000803efdfffffffeffffff");
        byte[] expected = HexFormat.of().parseHex("000001000200020001000000000028c10000a03f0000964300009840000000c00000484100000000000000000000f0c0"
            + "7f8105000001ff0003020100ff0009ff01c803ff00000000e07f20804000000000002000e0ff00000100020003000000"
            + "0000c03e00009a42000086400000a440000040400000003e");
        require(Arrays.equals(expected, TileCodec.decode(tile, 1 << 20)), "Studio tile");
        for (byte[] damaged : List.of(Arrays.copyOf(tile, tile.length - 1), Arrays.copyOf(tile, 40), new byte[12])) {
            try {
                TileCodec.decode(damaged, 1 << 20);
                throw new AssertionError("damaged tile accepted");
            } catch (java.io.IOException rejected) { }
        }
        try {
            TileCodec.decode(tile, 16);
            throw new AssertionError("oversized tile accepted");
        } catch (java.io.IOException rejected) { }
    }

    public static void main(String[] args) throws Exception {
        require(AppRelease.newer("v0.1.10", "0.1.9"), "numeric patch update");
        require(!AppRelease.newer("v0.1.14", "0.1.14"), "same release");
        require(!AppRelease.newer("v0.1.99", "0.2.0"), "no downgrade");
        try {
            AppRelease.newer("v1.0.0-beta", "0.1.14");
            throw new AssertionError("unexpected release tag");
        } catch (IllegalArgumentException expected) { }
        checkStudioTiles();
        checkWorkouts();
        checkWorkoutCircuit("silbersee", 1_065);
        checkWorkoutCircuit("costa-serena", 2_377);
        var coast = new Coastline();
        coast.add(0, -50, 0, 50);
        require(coast.sea(-5, 0) && !coast.sea(5, 0), "directed north-south coastline");
        var island = new Coastline();
        island.add(-10, -10, -10, 10);
        island.add(-10, 10, 10, 10);
        island.add(10, 10, 10, -10);
        island.add(10, -10, -10, -10);
        require(!island.sea(0, 0) && island.sea(-15, 0) && island.sea(15, 0)
            && island.sea(0, 15) && island.sea(0, -15), "land inside an island and sea on all sides");
        var beach = new Coastline();
        beach.add(-50, 0, 50, 0);
        require(beach.sea(0, 5) && !beach.sea(0, -5), "east-west coastline");
        for (String town : List.of("freiburg", "ebringen")) {
            try (var input = java.nio.file.Files.newInputStream(java.nio.file.Path.of(
                    "app/src/dummy/assets", town, "route.gpx"))) {
                var point = Route.read(input, town).at(0);
                require(LandscapeProfile.at(point.lat(), point.lon()).pick(point.elevation(), .5)
                    == LandscapeProfile.CENTRAL, town);
            }
        }
        require(LandscapeProfile.at(43.51, 16.44).first() == LandscapeProfile.MEDITERRANEAN, "Split");
        require(LandscapeProfile.at(39.57, 2.65).first() == LandscapeProfile.MEDITERRANEAN, "Mallorca");
        require(LandscapeProfile.at(40.42, -3.70).first() == LandscapeProfile.DRY_INLAND, "Madrid");
        require(LandscapeProfile.at(53.35, -6.26).first() == LandscapeProfile.ATLANTIC, "Dublin");
        require(LandscapeProfile.at(59.91, 10.75).first() == LandscapeProfile.NORDIC, "Oslo");
        var mountains = LandscapeProfile.at(46.58, 12.30);
        require(mountains.pick(1650, .9) == LandscapeProfile.MOUNTAIN &&
            mountains.mountain(900) > 0 && mountains.mountain(900) < 1, "Dolomites elevation transition");
        Route climb = route("""
            <gpx xmlns="http://www.topografix.com/GPX/1/1">
            <metadata><name>Metadaten</name></metadata>
            <trk><name>Steigungstest</name><trkseg>
            <trkpt lat="0" lon="0"><ele>100</ele></trkpt>
            <trkpt lat=".001" lon="0"/>
            <trkpt lat=".002" lon="0"><ele>114</ele></trkpt>
            </trkseg></trk></gpx>
            """);
        require(climb.name.equals("Steigungstest"), "track name");
        require(climb.hasElevation && Math.abs(climb.climb - 14) < 0.01, "ascent");
        require(Math.abs(climb.climbTo(climb.length / 4) - 3.5) < 0.01
            && climb.climbTo(climb.length) == climb.climb, "partial ascent uses only the portion ridden");
        require(Math.abs(climb.at(climb.length / 2).elevation() - 107) < 0.01, "elevation interpolation");
        require(Math.abs(climb.grade(100) - 6.3) < 0.1, "grade depends on distance");
        require(climb.climbs.size() == 1 && climb.nextClimb(50).averageGrade() > 6, "climb forecast");
        require(climb.nextClimb(climb.length) == null, "completed climbs are not forecast");
        Route upcoming = route("""
            <gpx><rte>
            <rtept lat="0" lon="0"><ele>100</ele></rtept>
            <rtept lat=".003" lon="0"><ele>100</ele></rtept>
            <rtept lat=".006" lon="0"><ele>125</ele></rtept>
            <rtept lat=".009" lon="0"><ele>125</ele></rtept>
            </rte></gpx>
            """);
        Route.Climb firstClimb = upcoming.nextClimb(0);
        require(firstClimb != null && firstClimb.start() > 280 && firstClimb.start() < 370,
            "approach to an upcoming climb");
        require(upcoming.nextClimb(500) == firstClimb && upcoming.nextClimb(800) == null,
            "climb is shown while riding it and cleared afterwards");

        Route flat = route("""
            <gpx><rte><name>Flach</name>
            <rtept lat="0" lon="0"/><rtept lat="0" lon="0.001"/>
            </rte></gpx>
            """);
        require(!flat.hasElevation && flat.grade(50) == 0, "missing elevation");
        require(flat.climbs.isEmpty(), "no climbs without elevation");
        try {
            route("<!DOCTYPE gpx [<!ENTITY x 'test'>]><gpx>&x;</gpx>");
            throw new AssertionError("DOCTYPE accepted");
        } catch (org.xml.sax.SAXException expected) {
            // Expected for untrusted XML.
        }

        Route gap = route("""
            <gpx><trk><trkseg>
            <trkpt lat="0" lon="0"><ele>100</ele></trkpt><trkpt lat="0" lon=".001"><ele>100</ele></trkpt>
            </trkseg><trkseg>
            <trkpt lat="1" lon="1"><ele>500</ele></trkpt><trkpt lat="1" lon="1.001"><ele>500</ele></trkpt>
            </trkseg></trk></gpx>
            """);
        require(gap.length < 230 && gap.climb == 0 && gap.grade(gap.length / 2) == 0, "track segment gap");
        require(gap.climbs.isEmpty(), "track segment gap is not a climb");
        require(Segments.suggest(upcoming).stream().anyMatch(s -> s.type() == Segments.Type.KOM),
            "sustained climb becomes a KOM");
        var plains = route("""
            <gpx><rte>
            <rtept lat="0" lon="0"><ele>100</ele></rtept>
            <rtept lat=".1" lon="0"><ele>100</ele></rtept>
            </rte></gpx>
            """);
        var sprints = Segments.suggest(plains);
        var shortFlat = route("<gpx><rte><rtept lat='0' lon='0'><ele>100</ele></rtept>"
            + "<rtept lat='.02' lon='0'><ele>100</ele></rtept></rte></gpx>");
        require(Segments.suggest(shortFlat).isEmpty(), "no automatic sprint on a warm-up only route");
        var manual = new Segments.Section(Segments.Type.SPRINT, "Sprint", 250, 500);
        require(manual.error(plains, List.of()) == null, "manual sprint allowed during warm-up");
        var gates = Segments.markers(plains, List.of(manual), 0, 520);
        require(gates.stream().filter(Segments.Marker::gate).count() == 2 &&
            gates.get(0).meters() == 50 && !gates.get(0).finish() && gates.get(0).remaining() == 200,
            "3D approach signs stay on the loaded road");
        require(gates.stream().allMatch(m -> m.meters() + m.remaining() ==
            (m.finish() ? m.section().end() : m.section().start())) &&
            gates.stream().noneMatch(m -> m.finish() && m.meters() <= 250),
            "finish signs respect the timing line and segment length");
        var shared = new Segments.Section(Segments.Type.KOM, "Pass", 500, 2200);
        var consecutive = Segments.markers(plains, List.of(manual, shared), 400, 1400);
        require(consecutive.stream().filter(m -> m.meters() == 500).count() == 1 &&
            consecutive.stream().noneMatch(m -> !m.finish()) &&
            consecutive.stream().anyMatch(m -> m.meters() == 1200 && m.remaining() == 1000),
            "shared gate, no conflicting approach signs, kilometre board on long climb");
        require(Segments.markers(plains, sprints, 2751, 6800).isEmpty(), "empty scenery between efforts");
        var routeFinish = Segments.markers(flat, List.of(), 0, flat.length);
        require(routeFinish.size() == 1 && routeFinish.get(0).routeFinish() &&
            routeFinish.get(0).gate() && routeFinish.get(0).meters() == flat.length,
            "a route without timed segments has a finish gate at the exact endpoint");
        require(Segments.markers(flat, List.of(), 0, flat.length - 1).isEmpty(),
            "a model before the endpoint has no route finish");
        var finalSprint = new Segments.Section(Segments.Type.SPRINT, "Sprint", 30, (int) flat.length);
        require(Segments.markers(flat, List.of(finalSprint), 0, flat.length).stream()
            .filter(m -> m.gate() && m.finish()).count() == 1, "one gate when the segment and route finish coincide");
        var countdown = new Segments.Approach();
        var upcomingSprint = new Segments.Section(Segments.Type.SPRINT, "Sprint", 1000, 1250);
        require(countdown.secondsToStart(upcomingSprint, 900) < 0, "no ETA at rest");
        countdown.advance(5, 0.2);
        require(countdown.secondsToStart(upcomingSprint, 399) < 0
            && countdown.secondsToStart(upcomingSprint, 400) == 120, "two-minute approach threshold");
        countdown.advance(4, 0.2);
        require(countdown.secondsToStart(upcomingSprint, 401) == 122, "smooth small changes without flicker");
        countdown.advance(3, 10);
        require(countdown.secondsToStart(upcomingSprint, 420) < 0, "hide after sustained slowdown");
        countdown.advance(0, 0);
        countdown.advance(8, 0.2);
        require(countdown.secondsToStart(upcomingSprint, 999) == 1
            && countdown.secondsToStart(upcomingSprint, 1000) < 0
            && countdown.secondsToStart(null, 1300) < 0, "stop countdown at the line and after last segment");
        require(sprints.size() == 2 && sprints.get(0).length() == 250 && sprints.get(0).start() == 2500 &&
            sprints.get(1).start() - sprints.get(0).start() >= 5000, "flat sprints with run-up and spacing");
        require(Segments.suggest(route("<gpx><rte><rtept lat='0' lon='0'/><rtept lat='.1' lon='0'/></rte></gpx>")).isEmpty(),
            "cannot infer flatness without height data");
        var section = new Segments.Section(Segments.Type.TIME, "Test", 50, 150);
        require(section.error(gap, List.of()) != null && section.error(plains, sprints) == null &&
            section.error(plains, List.of(section)) != null, "reject gaps and overlapping sections");
        RideRecording testRide = new RideRecording();
        testRide.update(10000, 200, 100, 160, 110);
        require(testRide.crossing(50, 11000, 110) == 5000 && testRide.crossing(105, 11000, 110) == 10500,
            "live crossing interpolates recorded and pending distances");
        testRide.update(12000, 200, 100, 160, 110);
        var partial = testRide.finish(22000, 200);
        var attempt = section.attempt(partial);
        require(attempt.startTime() == 5000 && attempt.duration() == 12000 && attempt.ghost(5000) == 100
            && attempt.ghost(14000) == 150 && attempt.gap(4000, 100) == -1000,
            "segment clock, stationary samples, relative ghost and finish clamp");
        var shortRide = new RideRecording();
        shortRide.segments(List.of(section));
        shortRide.update(200, 200, 48, 100, 120);
        shortRide.update(400, 200, 52, 100, 120);
        shortRide.update(600, 200, 149, 100, 120);
        shortRide.update(800, 200, 151, 100, 120);
        var shortAttempt = section.attempt(shortRide.finish(900, 155));
        require(shortAttempt.startTime() == 300 && shortAttempt.duration() == 400,
            "sub-second timing around boundaries survives saving");
        var history = new Segments.History();
        var sprintRide = new RideRecording().finish(18000, 200);
        history.add(List.of(section), sprintRide, 1000);
        history.add(List.of(section), partial, 2000);
        history.add(List.of(section), new RideRecording().finish(10000, 149), 3000);
        require(history.best.get(section).ride() == sprintRide && history.last.get(section).ride() == partial,
            "best and latest segment ghosts ignore unfinished attempts");
        long today = java.util.concurrent.TimeUnit.DAYS.toMillis(100);
        var archive = List.of(new SegmentRanking.Time(8000, 0), new SegmentRanking.Time(8500, 1),
            new SegmentRanking.Time(9500, java.util.concurrent.TimeUnit.DAYS.toMillis(10)),
            new SegmentRanking.Time(10000, today - 1000));
        var season = SegmentRanking.compare(archive, 9000, today);
        require(season.total() == 4 && season.rank() == 2 && season.rows().get(0).time().date() == 0
            && season.award() == SegmentRanking.Award.SEASON, "keep old best and inclusive 90-day boundary");
        require(SegmentRanking.compare(archive, 7850, today).award() == SegmentRanking.Award.PERSONAL
            && SegmentRanking.compare(List.of(), 7850, today).award() == SegmentRanking.Award.FIRST,
            "first attempts are not personal records");
        var tiedPlace = SegmentRanking.compare(archive, 9520, today);
        require(tiedPlace.rank() == 2 && tiedPlace.award() == SegmentRanking.Award.PODIUM,
            "times equal to a tenth share a place without a record");
        var athletes = new java.util.ArrayList<SegmentRanking.Time>();
        for (int i = 1; i <= 20; i++) athletes.add(new SegmentRanking.Time(i * 1000, today));
        var middle = SegmentRanking.compare(athletes, 14500, today);
        require(middle.rank() == 15 && middle.rows().size() == 5 && middle.rows().get(0).rank() == 1
            && middle.rows().get(3).current() && middle.rows().get(4).rank() == 16,
            "leader stays pinned and the current attempt remains visible");
        require(history.rank(section, 10000, 4000).total() == 3, "rank only complete segments");
        var cues = new Segments.Cues();
        var events = new StringBuilder();
        var listener = new Segments.Cues.Listener() {
            public void approaching() {}
            public void beep() { events.append('B'); }
            public void start() { events.append('S'); }
            public void finish(Segments.Section s, Segments.Section next) { events.append('F'); }
        };
        for (int meters : new int[]{20, 20, 30, 30, 40, 50, 50, 149, 150, 151}) {
            cues.advance(List.of(section), meters, 10, listener);
        }
        require(events.toString().equals("BBBSF"), "countdown and crossings never repeat at the same distance");
        require(gap.climbTo(gap.length * 0.75) == 0, "partial ascent ignores elevation jumps between segments");

        Route rollingHills = route("""
            <gpx><rte>
            <rtept lat="0" lon="0"><ele>100</ele></rtept><rtept lat="0" lon=".001"><ele>112</ele></rtept>
            <rtept lat="0" lon=".002"><ele>102</ele></rtept><rtept lat="0" lon=".003"><ele>114</ele></rtept>
            </rte></gpx>
            """);
        require(Math.abs(rollingHills.climbTo(rollingHills.length * 0.5) - 12) < 0.01
            && Math.abs(rollingHills.climbTo(rollingHills.length * 5 / 6) - 18) < 0.01,
            "descents do not subtract ascent and later climbs accumulate");

        BikeProtocol.ShiftButtons buttons = new BikeProtocol.ShiftButtons();
        require(buttons.update(hex("2308fffbffff0f12180a04080010000a04080110000a04080210000a0408031000")) == -1, "lower left shifter");
        require(buttons.update(hex("2308fffbffff0f")) == 0, "held lower left shifter");
        require(buttons.update(hex("2308ffffffff0f")) == 0, "release");
        require(buttons.update(hex("2308fffdffff0f")) == -1, "upper left shifter");
        require(buttons.update(hex("2308fff9ffff0f")) == -1, "lower left shifter also works while upper is held");
        require(buttons.update(hex("2308ffffffff0f")) == 0, "release both left shifters");
        require(buttons.update(hex("2308ffbfffff0f")) == 1, "lower right shifter");
        require(buttons.update(hex("2308ffffffff0f")) == 0, "release");
        require(buttons.update(hex("2308ffdfffff0f")) == 1, "upper right shifter");
        require(buttons.update(hex("2308ffdfffff0f")) == 0, "held upper right shifter");
        require(buttons.update(hex("2308fff7ffff0f")) == 0 && buttons.update(hex("2308fffffeff0f")) == 0,
            "drop buttons do not shift");
        require(buttons.update(hex("2308ff80")) == 0, "truncated controller packet");

        BikeProtocol.Metrics ftms = BikeProtocol.ftmsMetrics(hex("4400e803b000ed00"), new BikeProtocol.Metrics(0, 0));
        require(ftms != null && ftms.watts() == 237 && ftms.cadence() == 88, "FTMS instant metrics");
        require(BikeProtocol.ftmsMetrics(hex("4400e803b0"), ftms) == null, "truncated FTMS packet");
        BikeProtocol.Metrics cadenceOnly = BikeProtocol.ftmsMetrics(hex("0400e803b000"), ftms);
        BikeProtocol.Metrics coasting = BikeProtocol.ftmsMetrics(hex("4400e803b0000000"), ftms);
        require(cadenceOnly != null && !cadenceOnly.hasPower() && coasting != null && coasting.hasPower()
            && coasting.watts() == 0, "FTMS distinguishes missing power from measured zero watts");

        LivePowerAverage powerDisplay = new LivePowerAverage();
        require(powerDisplay.at(1_000) == null, "live power starts without a measurement");
        powerDisplay.add(1_000, 100);
        require(powerDisplay.at(1_000) == 100, "live power shows the first sample immediately");
        powerDisplay.add(1_800, 250);
        powerDisplay.add(2_800, 0);
        require(powerDisplay.at(4_000) == 110, "live power weights irregular samples by time and includes zero watts");
        powerDisplay.add(4_200, 300);
        require(powerDisplay.at(4_500) == 123, "live power clips old intervals to the last three seconds");
        powerDisplay.clear();
        powerDisplay.add(7_500, 140);
        require(powerDisplay.at(7_500) == 140, "live power restarts with a fresh sample after clearing its history");

        require(BikeProtocol.heartRate(hex("0095")) == 149, "8-bit heart-rate measurement");
        require(BikeProtocol.heartRate(hex("070201")) == 258, "16-bit heart-rate measurement");
        require(BikeProtocol.heartRate(hex("16952a03")) == 149, "heart rate with skin contact and an RR interval");
        require(BikeProtocol.heartRate(hex("0495")) == 0, "sensor without skin contact");
        require(BikeProtocol.heartRate(hex("0000")) == 0, "sensor reports no pulse");
        require(BikeProtocol.heartRate(hex("0195")) == null, "truncated 16-bit heart-rate packet");
        require(BikeProtocol.heartRate(hex("00")) == null, "heart-rate packet without measurement");
        HeartRateZones zones = HeartRateZones.automatic(170, 50);
        require(zones.lower(1) == 122 && zones.lower(2) == 134 && zones.lower(3) == 146
            && zones.lower(4) == 158, "heart-rate reserve zone defaults");
        require(zones.zoneFor(121).name().equals("Leicht") && zones.zoneFor(134).name().equals("Kardio")
            && zones.zoneFor(180).name().equals("Spitze"), "heart-rate boundaries classify a reading");
        HeartRateZones edited = HeartRateZones.manual(170, 50, new int[] {111, 129, 146, 163});
        HeartRateZones restoredZones = HeartRateZones.restore(edited.serialize());
        require(restoredZones != null && restoredZones.lower(2) == 129 && !restoredZones.matchesAutomatic()
            && restoredZones.zoneFor(129).name().equals("Kardio"), "manual heart-rate boundaries persist");
        require(HeartRateZones.restore(null) == null && HeartRateZones.restore("170,50,111,111,145,163") == null
            && HeartRateZones.restore("50,170,111,129,145,163") == null, "absent or invalid profile is ignored");

        PowerZones powerZones = PowerZones.automatic(268, 6);
        require(powerZones.serialize().equals("268,151,204,244,285,325"), "six-zone FTP limits match the reference");
        require(PowerZones.automatic(268, 5).serialize().equals("268,151,204,244,285")
            && PowerZones.automatic(268, 7).lower(6) == 405, "five zones consolidate the top levels, seven split out sprint");
        PowerZones customPower = PowerZones.manual(268, new int[] {150, 200, 245, 285, 325});
        PowerZones restoredPower = PowerZones.restore(customPower.serialize());
        require(restoredPower != null && restoredPower.ftp == 268 && restoredPower.count() == 6
            && restoredPower.lower(2) == 200 && !restoredPower.matchesAutomatic(), "custom watt limits survive storage");
        require(PowerZones.restore(null) == null && PowerZones.restore("268,150,150,245,285") == null
            && PowerZones.restore("268,150,200") == null, "absent or invalid power-zone profiles are ignored");
        BikeProtocol.Metrics zwift = BikeProtocol.zwiftMetrics(hex("0308be01105018bd06200028e2ba01308beb01"));
        require(zwift != null && zwift.watts() == 190 && zwift.cadence() == 80, "Zwift instant metrics");
        require(Arrays.equals(BikeProtocol.ftmsGrade(-5), hex("1100000cfe2822")), "FTMS signed slope bytes");
        require(Arrays.equals(BikeProtocol.simulation(6), hex("04220b080010b00918ec27209003")), "Zwift positive slope bytes");
        require(Arrays.equals(BikeProtocol.simulation(-6), hex("04220b080010af0918ec27209003")), "Zwift negative slope bytes");
        require(!Arrays.equals(BikeProtocol.physical(11, 85), BikeProtocol.physical(12, 85)), "gear command changes ratio");
        require(RidePhysics.ftmsGrade(6, 9) < 6 && RidePhysics.ftmsGrade(6, 13) > 6, "gear both ways");

        var uphill = new RidePhysics();
        var level = new RidePhysics();
        double up = 0, even = 0;
        for (int i = 0; i < 80; i++) {
            up = uphill.advance(0.2, 200, 6, 85);
            even = level.advance(0.2, 200, 0, 85);
        }
        require(up > 0 && even > up, "different speed for the same power");

        var eastWind = RouteWind.Wind.fromForecast(5, 90);
        double heading = flat.headingRadians(0);
        require(Math.abs(eastWind.headwind(heading) - 5) < 1e-9
            && Math.abs(eastWind.headwind(heading + Math.PI) + 5) < 1e-9
            && Math.abs(eastWind.headwind(heading - Math.PI / 2)) < 1e-9
            && Math.abs(eastWind.towardDegrees() - 270) < 1e-9 && Math.abs(eastWind.kmh() - 18) < 1e-9,
            "wind points where it blows and reverses its effect when the route turns");
        var windProfile = new RouteWind(List.of(
            new RouteWind.Sample(0, RouteWind.Wind.fromForecast(5, 350)),
            new RouteWind.Sample(100, RouteWind.Wind.fromForecast(5, 10))));
        require(Math.abs(windProfile.at(50).towardDegrees() - 180) < 1e-9
            && windProfile.at(50).kmh() > 17, "sample interpolation handles directions across north");

        var against = new RidePhysics();
        var with = new RidePhysics();
        double againstSpeed = 0, withSpeed = 0;
        for (int i = 0; i < 80; i++) {
            againstSpeed = against.advance(0.2, 200, 0, 85, 5);
            withSpeed = with.advance(0.2, 200, 0, 85, -5);
        }
        require(againstSpeed < even && even < withSpeed, "wind changes virtual speed at the same wattage");
        require(RidePhysics.windGrade(8, 85, 5) > 0 && RidePhysics.windGrade(8, 85, -5) < 0
            && RidePhysics.windGrade(8, 85, 0) == 0 && RidePhysics.windGrade(15, 85, 50) <= 3,
            "trainer wind compensation changes grade in the expected direction and stays capped");

        RideRecording recording = new RideRecording();
        require(recording.averageWatts() == null && recording.kilojoules() == 0, "new ride has no power data");
        recording.update(1_000, 1_000, 4, 160, 120);
        recording.update(2_000, 1_000, 10, 0, 0);
        recording.update(3_000, 1_000, 14, null, 130);
        RideRecording.Result result = recording.finish(3_000, 14);
        require(recording.averageWatts() == 80 && Math.abs(recording.kilojoules() - 0.16) < 1e-9,
            "live power includes coasting and integrates watt-milliseconds over measured intervals");
        require(result.watts() == 80 && result.pulse() == 125, "weighted averages skip missing measurements");
        require(result.distanceAt(1_500) == 7 && result.distanceAt(10_000) == 14, "comparison replay interpolation");
        RideRecording.Result restored = RideRecording.Result.fromTrace(3_000, 80, 125, result.trace());
        require(restored != null && result.samples().equals(restored.samples())
            && result.watts().equals(restored.watts()) && result.pulse().equals(restored.pulse()),
            "comparison replay round trip");
        require(restored.heartRate() == null, "legacy replay does not contain a pulse histogram");
        require(RideRecording.Result.fromTrace(3_000, 80, 125, new byte[17]) == null, "invalid replay is ignored");
        require(result.powerZoneTimes() == null, "rides without configured zones have no zone distribution");
        var powerDistribution = result.powerDistribution();
        require(powerDistribution != null && powerDistribution.total == 2_000
            && powerDistribution.timeInBins(0, 1) == 1_000 && powerDistribution.timeInBins(6, 7) == 1_000,
            "power histogram works without zones, keeps measured zero, and skips missing power");
        var savedDistribution = PowerDistribution.restore(powerDistribution.encode(), result.duration());
        require(savedDistribution != null && savedDistribution.bins() == 7 && savedDistribution.timeInBins(0, 7) == 2_000
            && PowerDistribution.restore(powerDistribution.encode(), 1_999) == null,
            "histogram survives storage and rejects time beyond the ride duration");
        long[] binEdges = PowerDistribution.counters();
        PowerDistribution.record(binEdges, 24, 200);
        PowerDistribution.record(binEdges, 25, 300);
        require(PowerDistribution.snapshot(binEdges).timeInBins(1, 2) == 300, "watt bins use inclusive lower bounds");
        require(result.peakPower().equals(PeakPower.Bests.EMPTY), "short ride has no full power interval");

        var pulseZones = HeartRateZones.manual(190, 55, new int[] {120, 140, 155, 175});
        var pulseRide = new RideRecording(null, pulseZones);
        pulseRide.update(600, 600, 3, null, 119);
        pulseRide.update(2_000, 1_400, 6, null, 120);
        pulseRide.update(3_000, 1_000, 8, null, 0);
        var heartRate = pulseRide.finish(3_000, 8).heartRate();
        var pulseDistribution = heartRate.distribution();
        require(heartRate.zones() == pulseZones && pulseDistribution.total == 2_000
            && pulseDistribution.minimum() == 119 && pulseDistribution.maximum() == 120
            && pulseDistribution.timeBetween(0, 120) == 600 && pulseDistribution.timeBetween(120, 140) == 1_400,
            "pulse distribution keeps the ride's zones and excludes gaps");
        var storedPulse = HeartRateDistribution.restore(pulseDistribution.encode(), 3_000);
        require(storedPulse != null && storedPulse.total == 2_000 && storedPulse.timeBetween(120, 125) == 1_400
            && HeartRateDistribution.restore(pulseDistribution.encode(), 1_999) == null,
            "pulse distribution preserves time at each BPM in storage");

        PeakPower rolling = new PeakPower();
        rolling.update(2_000, 2_000, 100);
        rolling.update(3_000, 1_000, 500);
        rolling.update(8_000, 5_000, 200);
        require(rolling.bests().fiveSeconds() == 260, "peak can occur between sample endpoints");

        RideRecording interrupted = new RideRecording();
        interrupted.update(3_000, 3_000, 15, 350, 0);
        interrupted.breakPowerInterval();
        interrupted.update(6_000, 3_000, 25, 350, 0);
        interrupted.update(7_000, 1_000, 25, null, 0);
        interrupted.update(10_000, 3_000, 32, 350, 0);
        interrupted.update(14_000, 3_000, 39, 350, 0);
        require(interrupted.finish(14_000, 39).peakPower().equals(PeakPower.Bests.EMPTY),
            "pauses, missing power, and unsampled portions of ticks split power windows");
        interrupted.update(16_000, 2_000, 44, 0, 0);
        require(interrupted.finish(16_000, 44).peakPower().fiveSeconds() == 210, "zero watts count as measured power");
        interrupted.breakPowerInterval();
        require(interrupted.finish(16_000, 44).peakPower().fiveSeconds() == 210, "pausing keeps recorded bests");

        PeakPower sustained = new PeakPower();
        sustained.update(1_200_000, 1_200_000, 180);
        sustained.update(1_260_000, 60_000, 300);
        require(sustained.bests().equals(new PeakPower.Bests(300, 300, 204, 186)),
            "all four durations return the highest time-weighted average");
        require(PeakPower.isNewBest(200, 199) && PeakPower.isNewBest(200, null)
            && !PeakPower.isNewBest(200, 200) && !PeakPower.isNewBest(199, 200)
            && !PeakPower.isNewBest(null, null), "only a first or strictly better measured value sets a record");

        RideRecording.Result faster = new RideRecording().finish(2_000, 14);
        RideRecording.Result tied = new RideRecording().finish(2_000, 14);
        var previous = RideRecording.PreviousRides.EMPTY.withCompletedRide(faster).withCompletedRide(result);
        require(previous.last() == result && previous.fastest() == faster,
            "a slower finish updates the last ride while preserving the fastest ride");
        previous = previous.withCompletedRide(tied);
        require(previous.last() == tied && previous.fastest() == tied, "ties use the most recent completed ride");
        var newBest = RideRecording.PreviousRides.EMPTY.withCompletedRide(result).withCompletedRide(faster);
        require(newBest.last() == faster && newBest.fastest() == faster, "a faster finish updates both ride references");

        RideRecording zoned = new RideRecording(powerZones);
        zoned.update(1_000, 1_000, 3, 0, 0);
        zoned.update(1_200, 200, 4, 151, 0);
        zoned.update(1_300, 100, 5, 203, 0);
        zoned.update(1_800, 500, 6, null, 0);
        zoned.update(2_100, 300, 8, 325, 0);
        RideRecording.PowerZoneTimes zoneTimes = zoned.finish(2_100, 8).powerZoneTimes();
        require(zoneTimes != null && zoneTimes.milliseconds().equals(List.of(1_000L, 300L, 0L, 0L, 0L, 300L)),
            "zone times include measured zero, use inclusive lower bounds, and skip missing samples");
        RideRecording.PowerZoneTimes restoredTimes = RideRecording.PowerZoneTimes.restore(zoneTimes.serialize(), 2_100);
        require(restoredTimes != null && restoredTimes.serialize().equals(zoneTimes.serialize())
            && RideRecording.PowerZoneTimes.restore(zoneTimes.serialize(), 1_599) == null,
            "zone times keep the original bounds and reject counts longer than the ride");

        RideRecording longRide = new RideRecording();
        for (int i = 1; i <= 20_000; i++) longRide.update(i * 1_000L, 1_000, i * 5, 120, 0);
        RideRecording.Result longResult = longRide.finish(20_000_000L, 100_000);
        require(longResult.samples().size() <= 4_097 && longResult.distanceAt(15_000_000L) == 75_000,
            "long ride stays bounded and can be replayed");
        System.out.println("GPX, Anstiege, Segmente, Fahrphysik, Fahrtvergleich, Pulsbereiche, Leistungszonen, Workouts und BLE-Pakete geprüft.");
    }

    private static void checkWorkoutCircuit(String folder, double expectedLength) throws Exception {
        var path = java.nio.file.Path.of("app/src/main/assets/workout-" + folder + "/track.bin");
        try (var input = new java.io.DataInputStream(java.nio.file.Files.newInputStream(path))) {
            double length = input.readDouble();
            int samples = input.readInt();
            require(Math.abs(length - expectedLength) < 1 && samples > 400, folder + " lap length");
            double[] x = new double[samples], z = new double[samples];
            double measuredLength = 0;
            for (int i = 0; i < samples; i++) {
                x[i] = input.readFloat();
                z[i] = input.readFloat();
                if (i > 0) {
                    double step = Math.hypot(x[i] - x[i-1], z[i] - z[i-1]);
                    require(step > 1 && step < 2, folder + " uniform camera path");
                    measuredLength += step;
                }
            }
            require(x[0] == x[samples-1] && z[0] == z[samples-1], folder + " closed geometry");
            require(Math.abs(length - measuredLength) < 1, folder + " geometry matches the riding distance");
            double incoming = Math.atan2(x[0] - x[samples-2], z[0] - z[samples-2]);
            double outgoing = Math.atan2(x[1] - x[0], z[1] - z[0]);
            require(Math.cos(incoming - outgoing) > .999, folder + " seam heading is continuous");
            require(Workout.lapPosition(length, length) == 0
                && Math.abs(Workout.lapPosition(3 * length + 8, length) - 8) < .001
                && Workout.lapPosition(-2, length) == length - 2, folder + " wraps both camera look directions");
        }
    }

    private static void checkWorkouts() {
        require(Workout.PLANS.stream().limit(14).map(plan -> plan.duration() / 60_000).toList()
            .equals(List.of(30L, 45L, 82L, 85L, 90L, 55L, 33L, 37L, 60L, 60L, 85L, 120L, 31L, 30L)),
            "workout durations");
        require(Workout.PLANS.stream().map(Workout.Plan::id).distinct().count() == Workout.PLANS.size(),
            "workout ids are unique");
        int catalogSize = 0;
        for (Workout.Category category : Workout.Category.values()) {
            var plans = Workout.plansIn(category);
            require(!plans.isEmpty(), "workout category has plans: " + category.title);
            catalogSize += plans.size();
            long previousDuration = 0;
            for (var listed : plans) {
                require(listed.category() == category && listed.duration() >= previousDuration
                    && listed.blocks().stream().allMatch(block -> block.millis() > 0 && block.percentFtp() > 0),
                    "valid workout blocks, category and order: " + listed.id());
                previousDuration = listed.duration();
            }
        }
        require(catalogSize == Workout.PLANS.size(), "category pages list every plan");

        checkWorkoutDuration("active-recovery", Workout.Category.RECOVERY, 115 * 60);
        checkWorkoutDuration("recovery-ride-with-activations", Workout.Category.RECOVERY, 50 * 60);
        checkWorkoutDuration("6x2-vo2-max", Workout.Category.VO2_MAX, 62 * 60);
        checkWorkoutDuration("lox", Workout.Category.VO2_MAX, 60 * 60);
        checkWorkoutDuration("vo2-max-4x4-4020", Workout.Category.VO2_MAX, 48 * 60);
        checkWorkoutDuration("the-ganna", Workout.Category.VO2_MAX, 50 * 60);
        checkWorkoutDuration("4020s-1", Workout.Category.VO2_MAX, 50 * 60 + 50);
        checkWorkoutDuration("high-cadence-recovery", Workout.Category.RECOVERY, 45 * 60);
        checkWorkoutDuration("endurance-double-shift", Workout.Category.ENDURANCE, 90 * 60);
        checkWorkoutDuration("varied-tempo-2", Workout.Category.TEMPO, 60 * 60);
        checkWorkoutDuration("sweet-spot-anchor", Workout.Category.TEMPO, 70 * 60);
        checkWorkoutDuration("2x20-ftp-intervals", Workout.Category.THRESHOLD, 80 * 60);
        checkWorkoutDuration("vo2-max-3x3", Workout.Category.VO2_MAX, 38 * 60);
        checkWorkoutDuration("fun-sprints-and-fast-legs", Workout.Category.SPRINT, 24 * 60 + 30);
        checkWorkoutDuration("sprint", Workout.Category.SPRINT, 60 * 60);
        checkWorkoutDuration("renewal", Workout.Category.RECOVERY, 30 * 60);
        checkWorkoutDuration("30-second-leg-activators", Workout.Category.RECOVERY, 47 * 60);
        checkWorkoutDuration("aerobic-triple-rhythm", Workout.Category.ENDURANCE, 30 * 60);
        checkWorkoutDuration("endurance-marathon-builder", Workout.Category.ENDURANCE, 93 * 60);
        checkWorkoutDuration("resilience-ride", Workout.Category.TEMPO, 27 * 60);
        checkWorkoutDuration("double-sweet-anchor", Workout.Category.TEMPO, 70 * 60);
        checkWorkoutDuration("over-unders-4x4", Workout.Category.THRESHOLD, 39 * 60 + 30);
        checkWorkoutDuration("threshold-power-forge", Workout.Category.THRESHOLD, 72 * 60);
        checkWorkoutDuration("vo2-blast", Workout.Category.VO2_MAX, 45 * 60);
        checkWorkoutDuration("vo2-max-3min-2min", Workout.Category.VO2_MAX, 74 * 60);
        checkWorkoutDuration("anaerobic-blasts", Workout.Category.SPRINT, 26 * 60);
        checkWorkoutDuration("microbursts-10-20-30", Workout.Category.SPRINT, 47 * 60);
        checkWorkoutDuration("control-the-burn", Workout.Category.THRESHOLD, 15 * 60 + 20);
        checkWorkoutDuration("make-it-sting", Workout.Category.SPRINT, 15 * 60 + 30);
        checkWorkoutDuration("brisk-burn", Workout.Category.TEMPO, 16 * 60);
        checkWorkoutDuration("atovers", Workout.Category.THRESHOLD, 20 * 60);
        checkWorkoutDuration("speed-surge", Workout.Category.VO2_MAX, 25 * 60);
        checkWorkoutDuration("terrain-toner", Workout.Category.ENDURANCE, 26 * 60);
        checkWorkoutDuration("emilys-short-mix", Workout.Category.VO2_MAX, 30 * 60);
        checkWorkoutDuration("on-the-count-of-three-30", Workout.Category.VO2_MAX, 30 * 60 + 40);

        var shortPlans = Workout.shortPlans();
        require(shortPlans.stream().map(Workout.Plan::duration).toList().equals(
            shortPlans.stream().map(Workout.Plan::duration).sorted().toList()), "short workouts sorted by duration");
        require(shortPlans.stream().allMatch(entry -> entry.duration() <= 1_800_000)
            && shortPlans.size() == Workout.PLANS.stream().filter(entry -> entry.duration() <= 1_800_000).count()
            && shortPlans.stream().anyMatch(entry -> entry.id().equals("workout:emilys-short-mix"))
            && shortPlans.stream().noneMatch(entry -> entry.id().equals("workout:on-the-count-of-three-30")),
            "short workouts include the 30-minute boundary and exclude longer plans");

        var plan = new Workout.Plan("test", "Test", Workout.Category.ENDURANCE, List.of(
            new Workout.Block("Arbeit", 30_000, 100), new Workout.Block("Erholung", 30_000, 50)));
        var session = new Workout.Session(plan, 200);
        require(session.remaining() == 30_000 && session.totalRemaining() == 60_000,
            "workout starts with separate block and total clocks");
        session.advance(8_000, 500, 140, 140);
        require(session.remaining() == 22_000 && session.totalRemaining() == 52_000,
            "both countdowns follow the same elapsed workout time");
        session.advance(13_999, 500, 140, 140);
        require(session.hint() == Workout.Hint.NONE, "workout waits for a sustained deviation");
        session.advance(14_000, 1, 140, 140);
        require(session.hint() == Workout.Hint.MORE, "workout low power hint");
        session.advance(14_001, 1, 260, 260);
        require(session.hint() == Workout.Hint.NONE, "workout clears an opposite hint");
        session.advance(20_001, 500, 260, 260);
        require(session.hint() == Workout.Hint.LESS, "workout high power hint");
        session.advance(20_500, 499, 220, 220);
        session.advance(22_500, 500, 200, 200);
        require(session.hint() == Workout.Hint.NONE, "workout clears the hint after returning to target");
        require(session.advance(30_200, 500, 100, 100), "workout recognizes a block transition");
        require(session.index() == 1 && session.remaining() == 29_800, "workout block clock ignores power");
        session.advance(31_000, 0, null, null);
        var summary = session.summary();
        require(summary.blocks().get(1).target() == 100
            && summary.blocks().get(1).measured() == 200
            && summary.blocks().get(1).inRange() == 200, "workout splits measurements across the block boundary");
        require(summary.equals(Workout.Summary.decode(summary.encode(), plan)), "workout result survives storage");
        var paused = new Workout.Session(plan, 200);
        paused.advance(20_000, 500, 140, 140);
        paused.advance(27_000, 500, 140, 140);
        paused.resetHint();
        require(paused.totalRemaining() == 33_000, "workout pause keeps the total countdown");
        paused.advance(27_100, 100, 140, 140);
        require(paused.hint() == Workout.Hint.NONE && paused.remaining() == 2_900, "workout resume keeps elapsed time");
        paused.advance(60_500, 500, 0, 0);
        require(paused.remaining() == 0 && paused.totalRemaining() == 0,
            "both countdowns reach zero at the end of the workout");
    }

    private static void checkWorkoutDuration(String id, Workout.Category category, int seconds) {
        var plan = Workout.plansIn(category).stream().filter(entry -> entry.id().equals("workout:" + id))
            .findFirst().orElseThrow(() -> new AssertionError("Missing workout: " + id));
        require(plan.duration() == seconds * 1_000L, "workout duration: " + id);
    }

    private static Route route(String xml) throws Exception {
        return Route.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "Fallback");
    }

    private static byte[] hex(String value) { return HexFormat.of().parseHex(value); }

    private static void require(boolean result, String check) {
        if (!result) throw new AssertionError(check);
    }
}
