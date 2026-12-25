package de.gpxride;

/** Art direction for generated scenery. Anchor points approximate landscapes, not national borders. */
enum LandscapeProfile {
    CENTRAL(0x829459, 0x536844, 0xa6a16c, 0x385839, 0x778c46, .33, .48),
    ATLANTIC(0x779950, 0x45633d, 0x99a957, 0x345738, 0x749544, .13, .32),
    NORDIC(0x849568, 0x385746, 0xa3a66e, 0x305744, 0x75925c, .73, .42),
    MOUNTAIN(0x80995b, 0x405e47, 0x9ca563, 0x294e3e, 0x658553, .79, .35),
    MEDITERRANEAN(0xb4a469, 0x696e43, 0xc8ae73, 0x445c39, 0x8b975f, .29, .29),
    DRY_INLAND(0xb79a62, 0x827946, 0xc49b61, 0x646b3d, 0x959653, .09, .16);

    final int grass, woods, field, darkLeaf, lightLeaf;
    final double coniferShare, roadsideDensity;

    LandscapeProfile(int grass, int woods, int field, int darkLeaf, int lightLeaf,
                     double coniferShare, double roadsideDensity) {
        this.grass = grass;
        this.woods = woods;
        this.field = field;
        this.darkLeaf = darkLeaf;
        this.lightLeaf = lightLeaf;
        this.coniferShare = coniferShare;
        this.roadsideDensity = roadsideDensity;
    }

    boolean southern() {
        return this == MEDITERRANEAN || this == DRY_INLAND;
    }

    private record Region(LandscapeProfile style, double[][] anchors) {
        double distance(double lat, double lon, double scale) {
            double nearest = Double.POSITIVE_INFINITY;
            for (double[] anchor : anchors) {
                double x = (lon - anchor[1]) * scale, y = lat - anchor[0];
                nearest = Math.min(nearest, x * x + y * y);
            }
            return Math.sqrt(nearest);
        }
    }

    private static final Region[] REGIONS = {
        new Region(CENTRAL, new double[][] {
            {48,8}, {50,4}, {49,2}, {47,3}, {46,6}, {45,9}, {45.5,11}, {47,15}, {50,14},
            {52,10}, {56,10}, {52,20}, {48,20}, {45,20}, {46,25}, {44,26}, {43,23}, {49,31}, {54,28}
        }),
        new Region(ATLANTIC, new double[][] {
            {53,-8}, {57,-4}, {53,-2}, {51,0}, {49,-2}, {48,-4}, {46,-1}, {44,-1},
            {43,-3}, {43,-6}, {43,-9}, {41.5,-8.6}
        }),
        new Region(NORDIC, new double[][] {
            {60,5}, {60,11}, {58,15}, {60,24}, {58,25}, {64,16}, {67,25}, {65,30}
        }),
        new Region(MEDITERRANEAN, new double[][] {
            {37,-8}, {39,-9}, {36.7,-4}, {37,-2}, {39,0}, {40,4}, {41.5,2}, {43,3},
            {43.5,6}, {44.2,9}, {43,11}, {40,9}, {38,14}, {41,15}, {45.3,13.6},
            {44.5,15}, {43.5,16.5}, {42,19}, {40,20}, {38,23}, {40,26}, {35,25}, {35,33}
        }),
        new Region(DRY_INLAND, new double[][] {
            {38,-6}, {40,-4}, {39,-2}, {41.5,-5}, {41.6,-1}, {38.5,-7.5}
        })
    };

    private double foothills() {
        return southern() ? 950 : this == NORDIC ? 550 : 700;
    }

    record Blend(LandscapeProfile first, LandscapeProfile second, double weight) {
        double mountain(double elevation) {
            double start = first.foothills() * (1 - weight) + second.foothills() * weight;
            return Math.max(0, Math.min(1, (elevation - start) / 550));
        }

        LandscapeProfile pick(double elevation, double sample) {
            double high = mountain(elevation);
            if (sample < high) return MOUNTAIN;
            return sample < high + weight * (1 - high) ? second : first;
        }
    }

    static Blend at(double lat, double lon) {
        if (lat < 34 || lat > 72 || lon < -12 || lon > 36) return new Blend(CENTRAL, CENTRAL, 0);
        double scale = Math.cos(Math.toRadians(lat));
        LandscapeProfile first = CENTRAL, second = CENTRAL;
        double best = Double.POSITIVE_INFINITY, next = Double.POSITIVE_INFINITY;
        for (Region region : REGIONS) {
            double distance = region.distance(lat, lon, scale);
            if (distance < best) {
                next = best;
                second = first;
                best = distance;
                first = region.style;
            } else if (distance < next) {
                next = distance;
                second = region.style;
            }
        }
        return new Blend(first, second, Math.max(0, .5 - (next - best) / 1.6));
    }
}
