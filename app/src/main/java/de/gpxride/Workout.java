package de.gpxride;

import java.util.ArrayList;
import java.util.List;

final class Workout {
    static double lapPosition(double meters, double lapLength) {
        double position = meters % lapLength;
        return position < 0 ? position + lapLength : position;
    }

    record Block(String name, long millis, int percentFtp) {
        int watts(int ftp) {
            return Math.max(1, (int) Math.round(ftp * (percentFtp / 100.0)));
        }
    }

    record Plan(String id, String name, List<Block> blocks) {
        Plan {
            blocks = List.copyOf(blocks);
        }

        long duration() {
            return blocks.stream().mapToLong(Block::millis).sum();
        }
    }

    static final List<Plan> PLANS = List.of(
        new Plan("workout:recovery-30", "Recovery", List.of(
            block("Einrollen", 5, 45), block("Locker fahren", 20, 50), block("Ausrollen", 5, 45))),
        new Plan("workout:endurance-45", "Grundlage", List.of(
            block("Einrollen", 5, 50), block("Grundlage", 35, 65), block("Ausrollen", 5, 45))),
        new Plan("workout:vo2max-37", "VO₂max", intervals()));

    private static Block block(String name, int minutes, int percentFtp) {
        return new Block(name, minutes * 60_000L, percentFtp);
    }

    private static List<Block> intervals() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Einrollen", 8, 55));
        for (int i = 1; i <= 4; i++) {
            blocks.add(block("Intervall " + i + " von 4", 3, 115));
            blocks.add(block("Erholung", 3, 55));
        }
        blocks.add(block("Ausrollen", 5, 45));
        return blocks;
    }

    enum Hint { NONE, MORE, LESS }

    record BlockResult(int target, Integer average, long measured, long inRange) {}

    record Summary(int ftp, List<BlockResult> blocks) {
        Summary {
            blocks = List.copyOf(blocks);
        }

        String encode() {
            StringBuilder result = new StringBuilder().append(ftp);
            for (var block : blocks) {
                result.append(';').append(block.target()).append(',')
                    .append(block.average() == null ? "" : block.average()).append(',')
                    .append(block.measured()).append(',').append(block.inRange());
            }
            return result.toString();
        }

        static Summary decode(String encoded, Plan plan) {
            if (encoded == null) return null;
            String[] parts = encoded.split(";");
            if (parts.length != plan.blocks().size() + 1) return null;
            try {
                int ftp = Integer.parseInt(parts[0]);
                if (ftp <= 0) return null;
                List<BlockResult> blocks = new ArrayList<>();
                for (int i = 1; i < parts.length; i++) {
                    String[] values = parts[i].split(",", -1);
                    if (values.length != 4) return null;
                    int target = Integer.parseInt(values[0]);
                    Integer average = values[1].isEmpty() ? null : Integer.valueOf(values[1]);
                    long measured = Long.parseLong(values[2]);
                    long inRange = Long.parseLong(values[3]);
                    if (target <= 0 || measured < 0 || measured > plan.blocks().get(i - 1).millis()
                            || inRange < 0 || inRange > measured || (average == null) != (measured == 0)) return null;
                    blocks.add(new BlockResult(target, average, measured, inRange));
                }
                return new Summary(ftp, blocks);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    static final class Session {
        private static final long SETTLE_MS = 8_000;
        private static final long SHOW_HINT_MS = 6_000;
        private static final long CLEAR_HINT_MS = 2_000;
        final Plan plan;
        final int ftp;
        private final long[] ends, measured, inRange, wattMillis;
        private int index;
        private long elapsed;
        private Hint hint = Hint.NONE;
        private Hint pending = Hint.NONE;
        private long pendingSince;
        private long feedbackAfter = SETTLE_MS;

        Session(Plan plan, int ftp) {
            this.plan = plan;
            this.ftp = ftp;
            int count = plan.blocks().size();
            ends = new long[count];
            measured = new long[count];
            inRange = new long[count];
            wattMillis = new long[count];
            long end = 0;
            for (int i = 0; i < count; i++) ends[i] = end += plan.blocks().get(i).millis();
        }

        int index() { return index; }
        long duration() { return ends[ends.length - 1]; }
        long remaining() { return ends[index] - elapsed; }
        Hint hint() { return hint; }

        void resetHint() {
            hint = Hint.NONE;
            pending = Hint.NONE;
            pendingSince = elapsed;
            feedbackAfter = elapsed + SETTLE_MS;
        }

        boolean advance(long end, long measurementMs, Integer watts, Integer smoothed) {
            end = Math.min(end, duration());
            long lastMeasured = Math.max(elapsed, end - measurementMs);
            int previousIndex = index;
            while (elapsed < end) {
                long blockEnd = Math.min(end, ends[index]);
                long sampleTime = Math.max(0, blockEnd - Math.max(elapsed, lastMeasured));
                if (watts != null && sampleTime > 0) {
                    measured[index] += sampleTime;
                    wattMillis[index] += watts * sampleTime;
                    if (direction(watts, target(index)) == Hint.NONE) inRange[index] += sampleTime;
                }
                elapsed = blockEnd;
                if (elapsed == ends[index] && index + 1 < ends.length) index++;
            }
            if (index != previousIndex || smoothed == null) resetHint();
            else updateHint(smoothed);
            return index != previousIndex;
        }

        private int target(int block) { return plan.blocks().get(block).watts(ftp); }

        private static Hint direction(int watts, int target) {
            double tolerance = Math.max(10, target * 0.1);
            if (watts < target - tolerance) return Hint.MORE;
            if (watts > target + tolerance) return Hint.LESS;
            return Hint.NONE;
        }

        private void updateHint(int watts) {
            if (elapsed < feedbackAfter) return;
            Hint wanted = direction(watts, target(index));
            if (wanted != pending) {
                pending = wanted;
                pendingSince = elapsed;
            }
            if (wanted != Hint.NONE && wanted != hint) hint = Hint.NONE;
            if (wanted != hint && elapsed - pendingSince >= (wanted == Hint.NONE ? CLEAR_HINT_MS : SHOW_HINT_MS)) {
                hint = wanted;
            }
        }

        Summary summary() {
            List<BlockResult> results = new ArrayList<>();
            for (int i = 0; i < ends.length; i++) {
                Integer average = measured[i] == 0 ? null : (int) Math.round(wattMillis[i] / (double) measured[i]);
                results.add(new BlockResult(target(i), average, measured[i], inRange[i]));
            }
            return new Summary(ftp, results);
        }
    }

    private Workout() {}
}
