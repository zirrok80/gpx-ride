package de.gpxride;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

public final class RideChecks {
    public static void main(String[] args) throws Exception {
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

        RoadProfile road = new RoadProfile();
        road.sample(rollingHills, 0);
        require(road.rise[18] > 3 && road.rise[48] > road.rise[road.count - 1],
            "road preview shows a rise and the descent after a crest");
        road.sample(rollingHills, 150);
        require(road.rise[20] < -3, "road preview follows the rider onto the descent");
        road.sample(gap, 100);
        require(road.offset[road.count - 1] < 12 && Arrays.stream(road.rise, 0, road.count).allMatch(rise -> rise == 0),
            "road preview skips elevation jumps between GPX segments");
        road.sample(flat, 20);
        require(Arrays.stream(road.rise, 0, road.count).allMatch(rise -> rise == 0), "road preview works without elevation");
        Route bend = route("""
            <gpx><rte>
            <rtept lat="0" lon="0"/><rtept lat="0" lon=".0005"/><rtept lat=".001" lon=".0005"/>
            </rte></gpx>
            """);
        road.sample(bend, 5);
        require(Math.abs(road.lateral[50] + 49.4) < 0.1 && Math.abs(road.depth[50] - 50.6) < 0.1
            && Math.abs(road.depth[60] - road.depth[50]) < 0.1 && road.normalZ[50] > 0.99,
            "road preview projects the true path and road width through a right-angle bend");

        var junctionNode = new RoadJunctions.Node(1, 0, .0005);
        var west = new RoadJunctions.Node(2, 0, 0);
        var north = new RoadJunctions.Node(3, .001, .0005);
        var east = new RoadJunctions.Node(4, 0, .001);
        var south = new RoadJunctions.Node(5, -.001, .0005);
        var mainRoad = new RoadJunctions.Way(List.of(west, junctionNode, east), 2.5);
        var crossing = new RoadJunctions.Way(List.of(south, junctionNode, north), 1.65);
        var junctions = RoadJunctions.match(bend, 0, bend.length, List.of(mainRoad, crossing));
        require(junctions.size() == 1 && Math.abs(junctions.get(0).meters() - 55.6) < 0.1
            && junctions.get(0).arms().size() == 2, "turning at a shared map node leaves two visible branches");
        require(junctions.get(0).arms().stream().anyMatch(arm -> arm.points().get(1).east() > 31)
            && junctions.get(0).arms().stream().anyMatch(arm -> arm.points().get(1).north() < -31),
            "side roads retain their mapped directions");
        var overpass = new RoadJunctions.Way(List.of(south, new RoadJunctions.Node(6, 0, .0005), north), 2.5);
        require(RoadJunctions.match(bend, 0, bend.length, List.of(mainRoad, overpass)).isEmpty(),
            "crossing ways without a shared node are not intersections");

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
        System.out.println("GPX, Anstiege, Fahrphysik, Fahrtvergleich, Pulsbereiche, Leistungszonen und BLE-Pakete geprüft.");
    }

    private static Route route(String xml) throws Exception {
        return Route.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "Fallback");
    }

    private static byte[] hex(String value) { return HexFormat.of().parseHex(value); }

    private static void require(boolean result, String check) {
        if (!result) throw new AssertionError(check);
    }
}
